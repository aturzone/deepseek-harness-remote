package ir.aturzone.dshremote;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;

/**
 * Voice dictation state machine between the Blood contract (op 23 VOICE and events 17..19) and the
 * native engine, model manager, capture and insertion hooks.
 *
 * <p>{@link #handle(String)} accepts {@code open}, {@code start}, {@code stop}, {@code cancel},
 * {@code lang:<code>}, {@code download:<pack>}, {@code import:<pack>}, {@code delete:<pack>},
 * {@code consent}, {@code reuse:<historyId>} and {@code clear-history}; {@code pause}/{@code resume}
 * are optional capture controls. State mutations run on one control executor and event callbacks
 * are delivered on the main thread through {@link Listener}. The crash guard {@code voice.guard}
 * is set synchronously before loading models and for the lifetime of a native session, and cleared
 * after the native call returns cleanly; a guard found at construction disables voice for the
 * process and clears the flag.
 */
final class VoiceController implements AutoCloseable {
    static final long IDLE_FREE_MS = 3L * 60L * 1000L;
    private static final String PREFERENCES = "voice";
    private static final String KEY_GUARD = "voice.guard";
    private static final String KEY_LANG = "voice.lang";
    private static final String KEY_HISTORY = "voice.history";
    private static final Object STOP_SIGNAL = new Object();
    private static final Object CANCEL_SIGNAL = new Object();

    /** Host callbacks; state, level and text run on the main thread. */
    interface Listener {
        /** ON_VOICE state line, see {@link VoiceEvents.State}. */
        void onState(String line);

        /** ON_VOICE_LEVEL payload, always 32 bytes. */
        void onLevel(byte[] levels);

        /** ON_VOICE_TEXT payload parts; format with {@link VoiceEvents#formatText}. */
        void onText(boolean finalText, String text);

        /** Ask the host to open a document picker, then call {@link #importFile(String, Uri)}. */
        default void onImportRequested(String pack) {}

        /** Encoded history rows (VoiceEvents.History format) when the history changes. */
        default void onHistory(String encoded) {}

        /** Try to insert into the DSH composer; return true only when confirmed inserted. */
        default boolean insertText(String text) {
            return false;
        }

        /**
         * Deliver final text. The default delegates to {@link #insertText(String)}; a host with an
         * asynchronous PageBridge composer.insert overrides this and calls the callback once with
         * whether insertion was confirmed. A false result copies the text to the clipboard.
         */
        default void requestInsert(String text, InsertCallback callback) {
            boolean inserted;
            try {
                inserted = insertText(text);
            } catch (RuntimeException ignored) {
                inserted = false;
            }
            callback.onInserted(inserted);
        }
    }

    /** Completion for one insertion attempt; call exactly once. */
    interface InsertCallback {
        void onInserted(boolean inserted);
    }

    private final Context context;
    private final MicrophoneGate microphone;
    private final Listener listener;
    private final SharedPreferences preferences;
    private final VoiceModels models;
    private final Handler main;
    private final ExecutorService control;
    private final VoiceEvents.History history;
    private final Runnable idleFreeTask = () -> postControl(this::idleFreeIfPossible);

    private volatile boolean closed;
    private volatile RecognitionJob activeJob;
    private TinyAsr engine;
    private VoiceCapture capture;
    private RecognitionJob currentJob;
    private String phase;
    private String notice;
    private String delivered = VoiceEvents.DELIVERED_NONE;
    private String lang;
    private String loadedPackId = "";
    private String op = VoiceEvents.OP_NONE;
    private String opPack = "";
    private int progress = -1;
    private int operationGeneration;
    private int startToken;
    private boolean awaitingPermission;
    private boolean guardTripped;
    private boolean trimFreePending;
    private int lastProgressPercent = -1;

    VoiceController(Context context, MicrophoneGate microphone, Listener listener) {
        this.context = context.getApplicationContext();
        this.microphone = microphone;
        this.listener = listener;
        this.preferences = this.context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        this.models = new VoiceModels(this.context);
        this.main = new Handler(Looper.getMainLooper());
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "DshVoice");
            thread.setDaemon(true);
            return thread;
        };
        this.control = Executors.newSingleThreadExecutor(factory);
        this.guardTripped = this.preferences.getBoolean(KEY_GUARD, false);
        if (this.guardTripped) this.preferences.edit().putBoolean(KEY_GUARD, false).commit();
        String savedLang = this.preferences.getString(KEY_LANG, "fa");
        VoiceModels.Pack savedPack = VoiceModels.Pack.forLang(savedLang);
        this.lang = savedPack == null ? VoiceModels.Pack.FA.lang : savedPack.lang;
        if (savedPack == null) savedLang = this.lang;
        this.history = VoiceEvents.History.decode(this.preferences.getString(KEY_HISTORY, ""));
        this.phase = this.guardTripped ? VoiceEvents.PHASE_DISABLED : VoiceEvents.PHASE_IDLE;
        this.notice = this.guardTripped ? VoiceEvents.NOTICE_GUARD : VoiceEvents.NOTICE_NONE;
        postControl(() -> {
            emitState();
            emitHistory();
        });
    }

    /** Handle one OP_VOICE command from Blood. Safe from the main thread. */
    void handle(String command) {
        if (closed || command == null) return;
        String text = command.trim();
        if (text.isEmpty()) return;
        postControl(() -> process(text));
    }

    /** Stop capture and finish recognition when the activity pauses. */
    void onPause() {
        postControl(() -> {
            if (closed) return;
            if (awaitingPermission) return;
            if (currentJob != null && (VoiceEvents.PHASE_LISTENING.equals(phase)
                    || VoiceEvents.PHASE_PAUSED.equals(phase))) {
                initiateStop();
            }
        });
    }

    /** Release models on critical memory trim; cancel an active capture first. */
    void onTrim(int level) {
        if (level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) return;
        postControl(() -> {
            if (closed) return;
            if (currentJob != null) {
                trimFreePending = true;
                initiateCancel("");
            } else {
                freeModelsNow();
                emitState();
            }
        });
    }

    /** Called by the host after the document picker returns a file for a pack import. */
    void importFile(String packName, Uri uri) {
        if (closed) return;
        VoiceModels.Pack pack = VoiceModels.Pack.parse(packName);
        if (pack == null) {
            postControl(() -> {
                notice = VoiceEvents.NOTICE_ERROR;
                emitState();
            });
            return;
        }
        postControl(() -> startImport(pack, uri));
    }

    @Override
    public void close() {
        destroy();
    }

    /** Stop capture, cancel work, release the model and shut down. Call on the main thread. */
    void destroy() {
        if (closed) return;
        main.removeCallbacks(idleFreeTask);
        if (microphone != null) {
            microphone.cancelVoice();
            microphone.setNativeCaptureActive(false);
        }
        postControl(this::destroyOnControl);
    }

    // Control-thread command processing.

    private void process(String command) {
        if (closed) return;
        int colon = command.indexOf(':');
        String verb = colon < 0 ? command : command.substring(0, colon);
        String arg = colon < 0 ? "" : command.substring(colon + 1);
        switch (verb) {
            case "open":
                if (!guardTripped) notice = VoiceEvents.NOTICE_NONE;
                emitState();
                break;
            case "start":
                startCommand();
                break;
            case "stop":
                initiateStop();
                break;
            case "cancel":
                initiateCancel("");
                break;
            case "pause":
                pauseCommand();
                break;
            case "resume":
                resumeCommand();
                break;
            case "lang":
                langCommand(arg);
                break;
            case "download":
                downloadCommand(arg);
                break;
            case "import":
                importCommand(arg);
                break;
            case "delete":
                deleteCommand(arg);
                break;
            case "consent":
                models.setConsent(true);
                if (!guardTripped) notice = VoiceEvents.NOTICE_NONE;
                emitState();
                break;
            case "reuse":
                reuseCommand(arg);
                break;
            case "clear-history":
                history.clear();
                saveHistory();
                emitState();
                emitHistory();
                break;
            default:
                break;
        }
    }

    private void startCommand() {
        if (guardTripped) {
            phase = VoiceEvents.PHASE_DISABLED;
            notice = VoiceEvents.NOTICE_GUARD;
            emitState();
            return;
        }
        if (awaitingPermission || currentJob != null || VoiceEvents.PHASE_LOADING.equals(phase)
                || VoiceEvents.PHASE_FINISHING.equals(phase)) {
            notice = VoiceEvents.NOTICE_BUSY_RECORDING;
            emitState();
            return;
        }
        if (!models.hasConsent()) {
            notice = VoiceEvents.NOTICE_CONSENT;
            emitState();
            return;
        }
        VoiceModels.Pack pack = VoiceModels.Pack.forLang(lang);
        if (pack == null) {
            notice = VoiceEvents.NOTICE_ERROR;
            emitState();
            return;
        }
        if (!TinyAsr.available()) {
            phase = VoiceEvents.PHASE_ERROR;
            notice = VoiceEvents.NOTICE_ENGINE;
            emitState();
            return;
        }
        if (microphone == null) {
            phase = VoiceEvents.PHASE_ERROR;
            notice = VoiceEvents.NOTICE_ENGINE;
            emitState();
            return;
        }
        String modelError = modelProblem(pack);
        if (modelError != null) {
            phase = VoiceEvents.PHASE_ERROR;
            notice = modelError;
            emitState();
            return;
        }
        if (op != VoiceEvents.OP_NONE) {
            notice = VoiceEvents.NOTICE_BUSY;
            emitState();
            return;
        }
        startToken++;
        int token = startToken;
        awaitingPermission = true;
        phase = VoiceEvents.PHASE_LOADING;
        notice = VoiceEvents.NOTICE_NONE;
        emitState();
        main.post(() -> {
            if (closed) return;
            microphone.requestVoice(granted -> postControl(() -> onPermission(token, pack, granted)));
        });
    }

    private void onPermission(int token, VoiceModels.Pack pack, boolean granted) {
        if (closed || guardTripped) return;
        if (token != startToken || !awaitingPermission) return;
        awaitingPermission = false;
        if (!granted) {
            phase = VoiceEvents.PHASE_IDLE;
            notice = VoiceEvents.NOTICE_PERMISSION;
            emitState();
            return;
        }
        beginRecognition(pack);
    }

    private void beginRecognition(VoiceModels.Pack pack) {
        if (closed || guardTripped || currentJob != null) return;
        phase = VoiceEvents.PHASE_LOADING;
        notice = VoiceEvents.NOTICE_NONE;
        emitState();
        String modelError = modelProblem(pack);
        if (modelError != null) {
            phase = VoiceEvents.PHASE_ERROR;
            notice = modelError;
            emitState();
            return;
        }
        if (engine == null) {
            try {
                engine = new TinyAsr();
            } catch (UnsatisfiedLinkError missing) {
                phase = VoiceEvents.PHASE_ERROR;
                notice = VoiceEvents.NOTICE_ENGINE;
                emitState();
                return;
            }
        }
        try {
            if (engine.isModelLoaded() && !pack.id.equals(loadedPackId)) {
                freeModelsNow();
                if (engine.isModelLoaded()) throw new IOException("model swap failed");
            }
            if (!engine.isModelLoaded()) {
                if (!setGuard(true)) throw new IOException("guard");
                try {
                    engine.loadModels(models.modelFile(pack).getAbsolutePath(),
                            models.vadFile().getAbsolutePath());
                } finally {
                    clearGuard();
                }
                loadedPackId = pack.id;
            }
        } catch (IOException | RuntimeException loadFailed) {
            if (engine != null && engine.isModelLoaded()) {
                // A failed load leaves no usable model; release whatever the engine kept.
                freeModelsNow();
            }
            phase = VoiceEvents.PHASE_ERROR;
            notice = VoiceEvents.NOTICE_ERROR;
            emitState();
            scheduleIdleFree();
            return;
        }
        if (!setGuard(true)) {
            phase = VoiceEvents.PHASE_ERROR;
            notice = VoiceEvents.NOTICE_ERROR;
            emitState();
            scheduleIdleFree();
            return;
        }
        TinyAsr.Session session;
        try {
            session = engine.openSession(lang, 1, true);
        } catch (IOException | RuntimeException openFailed) {
            clearGuard();
            phase = VoiceEvents.PHASE_ERROR;
            notice = VoiceEvents.NOTICE_ERROR;
            emitState();
            scheduleIdleFree();
            return;
        }
        RecognitionJob job = new RecognitionJob(session, lang, pack.modelFile);
        currentJob = job;
        activeJob = job;
        try {
            job.thread.start();
        } catch (RuntimeException startFailed) {
            currentJob = null;
            activeJob = null;
            try {
                session.close();
            } catch (RuntimeException ignored) {
                // The session is already unusable.
            }
            clearGuard();
            phase = VoiceEvents.PHASE_ERROR;
            notice = VoiceEvents.NOTICE_ERROR;
            emitState();
            scheduleIdleFree();
            return;
        }
        VoiceCapture started = new VoiceCapture(context, new CaptureCallbacks(job));
        capture = started;
        if (microphone != null) microphone.setNativeCaptureActive(true);
        try {
            started.start();
        } catch (VoiceCapture.CaptureException failed) {
            capture = null;
            if (microphone != null) microphone.setNativeCaptureActive(false);
            started.release();
            String code = "permission".equals(failed.code) ? VoiceEvents.NOTICE_PERMISSION
                    : "busy".equals(failed.code) ? VoiceEvents.NOTICE_BUSY : VoiceEvents.NOTICE_ERROR;
            job.cancel(code);
            return;
        }
        if (microphone != null) microphone.setNativeCaptureActive(true);
        main.removeCallbacks(idleFreeTask);
        phase = VoiceEvents.PHASE_LISTENING;
        notice = VoiceEvents.NOTICE_NONE;
        delivered = VoiceEvents.DELIVERED_NONE;
        emitState();
    }

    private void pauseCommand() {
        if (currentJob == null || !VoiceEvents.PHASE_LISTENING.equals(phase)) return;
        VoiceCapture current = capture;
        if (current == null) return;
        current.pause();
        phase = VoiceEvents.PHASE_PAUSED;
        emitState();
    }

    private void resumeCommand() {
        if (currentJob == null || !VoiceEvents.PHASE_PAUSED.equals(phase)) return;
        VoiceCapture current = capture;
        if (current == null) return;
        current.resume();
        phase = VoiceEvents.PHASE_LISTENING;
        emitState();
    }

    private void langCommand(String arg) {
        VoiceModels.Pack pack = VoiceModels.Pack.parse(arg);
        if (pack == null) {
            notice = VoiceEvents.NOTICE_ERROR;
            emitState();
            return;
        }
        if (currentJob != null || awaitingPermission) {
            notice = VoiceEvents.NOTICE_BUSY_RECORDING;
            emitState();
            return;
        }
        lang = pack.lang;
        preferences.edit().putString(KEY_LANG, lang).commit();
        if (!guardTripped) notice = VoiceEvents.NOTICE_NONE;
        emitState();
    }

    private void downloadCommand(String arg) {
        VoiceModels.Pack pack = VoiceModels.Pack.parse(arg);
        if (pack == null) {
            notice = VoiceEvents.NOTICE_ERROR;
            emitState();
            return;
        }
        if (currentJob != null || awaitingPermission || op != VoiceEvents.OP_NONE) {
            notice = VoiceEvents.NOTICE_BUSY;
            emitState();
            return;
        }
        if (!models.hasConsent()) {
            notice = VoiceEvents.NOTICE_CONSENT;
            emitState();
            return;
        }
        int generation = ++operationGeneration;
        op = VoiceEvents.OP_DOWNLOAD;
        opPack = pack.id;
        progress = 0;
        lastProgressPercent = -1;
        notice = VoiceEvents.NOTICE_NONE;
        emitState();
        VoiceModels.Progress onProgress = (artifactId, done, total) -> {
            int percent = VoiceModels.percent(done, total);
            postControl(() -> {
                if (generation != operationGeneration || !VoiceEvents.OP_DOWNLOAD.equals(op)) return;
                updateProgress(pack.id, percent);
            });
        };
        models.downloadAsync(pack, onProgress, result ->
                postControl(() -> finishModelOperation(generation, VoiceEvents.OP_DOWNLOAD, pack, result)));
    }

    private void importCommand(String arg) {
        VoiceModels.Pack pack = VoiceModels.Pack.parse(arg);
        if (pack == null) {
            notice = VoiceEvents.NOTICE_ERROR;
            emitState();
            return;
        }
        if (currentJob != null || awaitingPermission || op != VoiceEvents.OP_NONE) {
            notice = VoiceEvents.NOTICE_BUSY;
            emitState();
            return;
        }
        if (!models.hasConsent()) {
            notice = VoiceEvents.NOTICE_CONSENT;
            emitState();
            return;
        }
        notice = VoiceEvents.NOTICE_NONE;
        emitState();
        main.post(() -> {
            if (closed) return;
            try {
                listener.onImportRequested(pack.id);
            } catch (RuntimeException ignored) {
                // A host without a file picker simply cannot import.
            }
        });
    }

    private void startImport(VoiceModels.Pack pack, Uri uri) {
        if (closed || uri == null) {
            if (!closed) emitState();
            return;
        }
        if (currentJob != null || awaitingPermission || op != VoiceEvents.OP_NONE) {
            notice = VoiceEvents.NOTICE_BUSY;
            emitState();
            return;
        }
        if (!models.hasConsent()) {
            notice = VoiceEvents.NOTICE_CONSENT;
            emitState();
            return;
        }
        int generation = ++operationGeneration;
        op = VoiceEvents.OP_IMPORT;
        opPack = pack.id;
        progress = 0;
        lastProgressPercent = -1;
        notice = VoiceEvents.NOTICE_NONE;
        emitState();
        VoiceModels.Progress onProgress = (artifactId, done, total) -> {
            int percent = VoiceModels.percent(done, total);
            postControl(() -> {
                if (generation != operationGeneration || !VoiceEvents.OP_IMPORT.equals(op)) return;
                updateProgress(pack.id, percent);
            });
        };
        models.importAsync(pack, uri, onProgress, result ->
                postControl(() -> finishModelOperation(generation, VoiceEvents.OP_IMPORT, pack, result)));
    }

    private void updateProgress(String packId, int percent) {
        if (percent == lastProgressPercent) return;
        lastProgressPercent = percent;
        progress = percent;
        opPack = packId;
        emitState();
    }

    private void finishModelOperation(int generation, String operation, VoiceModels.Pack pack, VoiceModels.Result result) {
        if (generation != operationGeneration || !operation.equals(op)) return;
        op = VoiceEvents.OP_NONE;
        opPack = "";
        progress = -1;
        lastProgressPercent = -1;
        if (result != null && result.ok) {
            notice = VoiceEvents.OP_DOWNLOAD.equals(operation) ? VoiceEvents.NOTICE_DOWNLOAD_DONE
                    : VoiceEvents.NOTICE_IMPORT_DONE;
        } else {
            VoiceModels.Error error = result == null ? VoiceModels.Error.IO : result.error;
            notice = noticeForModelError(error, operation);
        }
        emitState();
    }

    private void deleteCommand(String arg) {
        VoiceModels.Pack pack = VoiceModels.Pack.parse(arg);
        if (pack == null) {
            notice = VoiceEvents.NOTICE_ERROR;
            emitState();
            return;
        }
        if (currentJob != null || awaitingPermission || op != VoiceEvents.OP_NONE) {
            notice = VoiceEvents.NOTICE_BUSY;
            emitState();
            return;
        }
        if (engine != null && engine.isModelLoaded()) freeModelsNow();
        models.delete(pack);
        notice = VoiceEvents.NOTICE_DELETED;
        emitState();
    }

    private void reuseCommand(String arg) {
        long id;
        try {
            id = Long.parseLong(arg.trim());
        } catch (NumberFormatException bad) {
            notice = VoiceEvents.NOTICE_HISTORY_MISSING;
            emitState();
            return;
        }
        VoiceEvents.HistoryEntry entry = history.find(id);
        if (entry == null) {
            notice = VoiceEvents.NOTICE_HISTORY_MISSING;
            emitState();
            return;
        }
        if (currentJob != null || awaitingPermission || op != VoiceEvents.OP_NONE) {
            notice = VoiceEvents.NOTICE_BUSY;
            emitState();
            return;
        }
        emitText(true, entry.text);
        requestDelivery(0L, entry.text);
    }

    private void initiateStop() {
        if (awaitingPermission) {
            awaitingPermission = false;
            startToken++;
            phase = VoiceEvents.PHASE_IDLE;
            notice = VoiceEvents.NOTICE_NONE;
            emitState();
            return;
        }
        if (currentJob == null) {
            if (VoiceEvents.PHASE_FINISHING.equals(phase)) return;
            if (!guardTripped) phase = VoiceEvents.PHASE_IDLE;
            emitState();
            return;
        }
        RecognitionJob job = currentJob;
        stopCapture();
        if (!job.cancelRequested) {
            job.requestStop();
            phase = VoiceEvents.PHASE_FINISHING;
            notice = VoiceEvents.NOTICE_NONE;
            emitState();
        }
    }

    private void initiateCancel(String abortNotice) {
        if (awaitingPermission) {
            awaitingPermission = false;
            startToken++;
            phase = guardTripped ? VoiceEvents.PHASE_DISABLED : VoiceEvents.PHASE_IDLE;
            notice = abortNotice == null || abortNotice.isEmpty() ? VoiceEvents.NOTICE_NONE : abortNotice;
            emitState();
            return;
        }
        if (currentJob == null) {
            if (op != VoiceEvents.OP_NONE) {
                models.cancel();
                notice = VoiceEvents.NOTICE_CANCELLED;
                emitState();
            } else if (!guardTripped) {
                phase = VoiceEvents.PHASE_IDLE;
                notice = abortNotice == null || abortNotice.isEmpty() ? VoiceEvents.NOTICE_NONE : abortNotice;
                emitState();
            }
            return;
        }
        RecognitionJob job = currentJob;
        stopCapture();
        job.cancel(abortNotice == null ? "" : abortNotice);
        phase = guardTripped ? VoiceEvents.PHASE_DISABLED : VoiceEvents.PHASE_IDLE;
        notice = abortNotice == null || abortNotice.isEmpty() ? VoiceEvents.NOTICE_NONE : abortNotice;
        emitState();
    }

    private void stopCapture() {
        VoiceCapture current = capture;
        capture = null;
        if (microphone != null) microphone.setNativeCaptureActive(false);
        if (current != null) {
            current.stop();
            current.release();
        }
    }

    private void onJobFinished(RecognitionJob job, boolean cancelled, String text, String failure) {
        if (job != currentJob) return;
        currentJob = null;
        activeJob = null;
        capture = null;
        if (microphone != null) microphone.setNativeCaptureActive(false);
        if (cancelled) {
            phase = guardTripped ? VoiceEvents.PHASE_DISABLED : VoiceEvents.PHASE_IDLE;
            notice = job.abortNotice == null || job.abortNotice.isEmpty()
                    ? VoiceEvents.NOTICE_NONE : job.abortNotice;
            if (trimFreePending) {
                trimFreePending = false;
                freeModelsNow();
            }
            emitState();
            scheduleIdleFree();
            return;
        }
        if (failure != null) {
            phase = VoiceEvents.PHASE_IDLE;
            notice = failure;
            if (trimFreePending) {
                trimFreePending = false;
                freeModelsNow();
            }
            emitState();
            scheduleIdleFree();
            return;
        }
        phase = guardTripped ? VoiceEvents.PHASE_DISABLED : VoiceEvents.PHASE_IDLE;
        notice = VoiceEvents.NOTICE_NONE;
        delivered = VoiceEvents.DELIVERED_NONE;
        if (text == null || text.isEmpty()) {
            if (trimFreePending) {
                trimFreePending = false;
                freeModelsNow();
            }
            emitState();
            scheduleIdleFree();
            return;
        }
        long durationMs = Math.max(0L, job.samples * 1000L / VoiceCapture.SAMPLE_RATE);
        VoiceEvents.HistoryEntry entry = history.record(System.currentTimeMillis(), 0L, "", job.lang,
                job.modelFile, durationMs, text, VoiceEvents.DELIVERED_NONE);
        saveHistory();
        emitHistory();
        emitText(true, text);
        if (trimFreePending) {
            trimFreePending = false;
            freeModelsNow();
        }
        emitState();
        scheduleIdleFree();
        requestDelivery(entry.id, text);
    }

    private void onDelivered(long entryId, String deliveredNow) {
        if (entryId > 0L) {
            history.updateDelivered(entryId, deliveredNow);
            saveHistory();
            emitHistory();
        }
        if (currentJob != null || VoiceEvents.PHASE_FINISHING.equals(phase) || closed) return;
        delivered = deliveredNow;
        if (VoiceEvents.DELIVERED_INSERTED.equals(deliveredNow)) notice = VoiceEvents.NOTICE_INSERTED;
        else if (VoiceEvents.DELIVERED_CLIPBOARD.equals(deliveredNow)) notice = VoiceEvents.NOTICE_CLIPBOARD;
        else notice = VoiceEvents.NOTICE_NONE;
        emitState();
    }

    private void requestDelivery(long entryId, String text) {
        postMain(() -> {
            if (closed) return;
            boolean[] finished = {false};
            InsertCallback callback = inserted -> {
                synchronized (finished) {
                    if (finished[0]) return;
                    finished[0] = true;
                }
                if (inserted) {
                    postControl(() -> onDelivered(entryId, VoiceEvents.DELIVERED_INSERTED));
                } else {
                    postMain(() -> {
                        String deliveredNow = copyToClipboard(text);
                        postControl(() -> onDelivered(entryId, deliveredNow));
                    });
                }
            };
            try {
                listener.requestInsert(text, callback);
            } catch (RuntimeException ignored) {
                callback.onInserted(false);
            }
        });
    }

    private String copyToClipboard(String text) {
        try {
            ClipboardManager clipboard = context.getSystemService(ClipboardManager.class);
            if (clipboard != null) {
                String label = context.getString(R.string.voice_clipboard_label);
                clipboard.setPrimaryClip(ClipData.newPlainText(label, text));
                return VoiceEvents.DELIVERED_CLIPBOARD;
            }
        } catch (RuntimeException ignored) {
            // No clipboard service on this device.
        }
        return VoiceEvents.DELIVERED_NONE;
    }

    private String modelProblem(VoiceModels.Pack pack) {
        if (!models.verifyInstalled(pack)) {
            if (!models.modelFile(pack).isFile() || !models.vadFile().isFile()) {
                return VoiceEvents.NOTICE_MODEL_MISSING;
            }
            return VoiceEvents.NOTICE_MODEL_INVALID;
        }
        return null;
    }

    private void idleFreeIfPossible() {
        if (closed || currentJob != null || awaitingPermission) return;
        if (engine == null || !engine.isModelLoaded()) return;
        freeModelsNow();
        emitState();
    }

    private void scheduleIdleFree() {
        main.removeCallbacks(idleFreeTask);
        main.postDelayed(idleFreeTask, IDLE_FREE_MS);
    }

    private void freeModelsNow() {
        main.removeCallbacks(idleFreeTask);
        if (engine == null || !engine.isModelLoaded()) {
            loadedPackId = "";
            return;
        }
        if (!setGuard(true)) return;
        try {
            engine.freeModels();
        } catch (IOException | RuntimeException ignored) {
            // The model is gone even when releasing a native handle reports an error.
        } finally {
            clearGuard();
        }
        loadedPackId = "";
    }

    private void destroyOnControl() {
        if (closed) return;
        main.removeCallbacks(idleFreeTask);
        if (awaitingPermission) {
            awaitingPermission = false;
            startToken++;
        }
        RecognitionJob job = currentJob;
        if (job != null) {
            stopCapture();
            job.cancel("");
            if (job.thread != Thread.currentThread()) {
                try {
                    job.thread.join(1500L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            boolean alive = job.thread.isAlive();
            currentJob = null;
            activeJob = null;
            if (!alive) freeModelsNow();
            if (microphone != null) microphone.setNativeCaptureActive(false);
        }
        if (engine != null) {
            try {
                engine.close();
            } catch (RuntimeException ignored) {
                // Shutdown is best effort during activity destruction.
            }
            engine = null;
        }
        try {
            models.close();
        } catch (RuntimeException ignored) {
            // Shutdown is best effort during activity destruction.
        }
        closed = true;
        control.shutdown();
    }

    private boolean setGuard(boolean value) {
        return preferences.edit().putBoolean(KEY_GUARD, value).commit();
    }

    private void clearGuard() {
        preferences.edit().putBoolean(KEY_GUARD, false).commit();
    }

    private void saveHistory() {
        preferences.edit().putString(KEY_HISTORY, history.encode()).commit();
    }

    private String noticeForModelError(VoiceModels.Error error, String operation) {
        switch (error) {
            case CONSENT_REQUIRED:
                return VoiceEvents.NOTICE_CONSENT;
            case SPACE:
                return VoiceEvents.NOTICE_NO_SPACE;
            case NETWORK:
            case HTTP:
                return VoiceEvents.NOTICE_NETWORK;
            case HASH_MISMATCH:
                return VoiceEvents.NOTICE_HASH_MISMATCH;
            case WRONG_PACK:
                return VoiceEvents.NOTICE_WRONG_PACK;
            case CANCELLED:
                return VoiceEvents.NOTICE_CANCELLED;
            case IO:
            case BUSY:
            case INVALID_PACK:
            case NONE:
            default:
                return VoiceEvents.OP_DOWNLOAD.equals(operation)
                        ? VoiceEvents.NOTICE_DOWNLOAD_FAILED : VoiceEvents.NOTICE_IMPORT_FAILED;
        }
    }

    private void emitState() {
        if (closed) return;
        VoiceEvents.State state = new VoiceEvents.State();
        state.phase = phase;
        state.lang = lang;
        state.loaded = engine != null && engine.isModelLoaded();
        state.consent = models.hasConsent();
        state.library = TinyAsr.available();
        state.packFa = models.packState(VoiceModels.Pack.FA);
        state.packEn = models.packState(VoiceModels.Pack.EN);
        state.vad = models.vadReady();
        state.guard = guardTripped;
        state.op = op;
        state.pack = opPack;
        state.progress = progress;
        state.notice = notice;
        state.delivered = delivered == null ? VoiceEvents.DELIVERED_NONE : delivered;
        state.history = history.size();
        String line = state.format();
        postMain(() -> notifyState(line));
    }

    private void emitLevel(byte[] levels) {
        postMain(() -> notifyLevel(levels));
    }

    private void emitText(boolean finalText, String text) {
        postMain(() -> notifyText(finalText, text));
    }

    private void emitHistory() {
        if (closed) return;
        String encoded = history.encode();
        postMain(() -> {
            if (closed) return;
            try {
                listener.onHistory(encoded);
            } catch (RuntimeException ignored) {
                // A host callback failure must not stop voice history updates.
            }
        });
    }

    private void notifyState(String line) {
        if (closed) return;
        try {
            listener.onState(line);
        } catch (RuntimeException ignored) {
            // A host callback failure must not stop voice state processing.
        }
    }

    private void notifyLevel(byte[] levels) {
        if (closed) return;
        try {
            listener.onLevel(levels);
        } catch (RuntimeException ignored) {
            // A host callback failure must not stop voice level processing.
        }
    }

    private void notifyText(boolean finalText, String text) {
        if (closed) return;
        try {
            listener.onText(finalText, text);
        } catch (RuntimeException ignored) {
            // A host callback failure must not stop voice text processing.
        }
    }

    private void postMain(Runnable task) {
        try {
            main.post(() -> {
                try {
                    task.run();
                } catch (RuntimeException ignored) {
                    // Keep the main looper alive when a listener throws.
                }
            });
        } catch (RuntimeException ignored) {
            // The process is tearing down.
        }
    }

    private void postControl(Runnable task) {
        try {
            control.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException ignored) {
                    // A failed control task leaves the controller idle; the next command can retry.
                }
            });
        } catch (RejectedExecutionException ignored) {
            // The controller is closing.
        }
    }

    private final class CaptureCallbacks implements VoiceCapture.Listener {
        private final RecognitionJob job;

        CaptureCallbacks(RecognitionJob job) {
            this.job = job;
        }

        @Override
        public void onPcm(short[] pcm, int length) {
            if (length <= 0) return;
            short[] chunk = pcm.length == length ? pcm : Arrays.copyOf(pcm, length);
            job.enqueuePcm(chunk);
        }

        @Override
        public void onLevel(byte[] levels) {
            if (job.cancelRequested || activeJob != job) return;
            byte[] copy;
            try {
                copy = VoiceEvents.copyLevels(levels);
            } catch (IllegalArgumentException bad) {
                return;
            }
            postMain(() -> {
                if (activeJob == job && !job.cancelRequested && !closed) notifyLevel(copy);
            });
        }

        @Override
        public void onSilence() {
            postControl(() -> {
                if (activeJob == job && !job.cancelRequested && !closed) {
                    notice = VoiceEvents.NOTICE_NO_SOUND;
                    emitState();
                }
            });
        }

        @Override
        public void onLimitReached() {
            postControl(() -> {
                if (activeJob != job || job.cancelRequested || closed) return;
                stopCapture();
                if (!job.cancelRequested) {
                    job.requestStop();
                    phase = VoiceEvents.PHASE_FINISHING;
                    notice = VoiceEvents.NOTICE_LIMIT;
                    emitState();
                }
            });
        }

        @Override
        public void onError(String code) {
            postControl(() -> {
                if (activeJob != job || closed) return;
                stopCapture();
                job.cancel(VoiceEvents.NOTICE_ERROR);
                phase = guardTripped ? VoiceEvents.PHASE_DISABLED : VoiceEvents.PHASE_IDLE;
                notice = VoiceEvents.NOTICE_ERROR;
                emitState();
            });
        }
    }

    private final class RecognitionJob implements Runnable {
        final String lang;
        final String modelFile;
        final TinyAsr.Session liveSession;
        final BlockingQueue<Object> queue = new LinkedBlockingQueue<>();
        final List<short[]> chunks = new ArrayList<>();
        final Thread thread;
        volatile boolean cancelRequested;
        volatile String abortNotice = "";
        long samples;
        private long pushNanos;
        private boolean liveFailed;
        private String lastPartial = "";
        private final VoiceEvents.Transcript transcript = new VoiceEvents.Transcript();

        RecognitionJob(TinyAsr.Session liveSession, String lang, String modelFile) {
            this.liveSession = liveSession;
            this.lang = lang;
            this.modelFile = modelFile;
            this.thread = new Thread(this, "DshVoiceAsr");
            this.thread.setDaemon(true);
        }

        void enqueuePcm(short[] pcm) {
            if (cancelRequested) return;
            queue.offer(pcm);
        }

        void requestStop() {
            queue.offer(STOP_SIGNAL);
        }

        void cancel(String noticeCode) {
            cancelRequested = true;
            if (noticeCode != null && !noticeCode.isEmpty()) abortNotice = noticeCode;
            queue.clear();
            queue.offer(CANCEL_SIGNAL);
        }

        @Override
        public void run() {
            String text = null;
            String failure = null;
            boolean cancelled = false;
            try {
                while (true) {
                    Object item = queue.take();
                    if (cancelRequested || item == CANCEL_SIGNAL) {
                        cancelled = true;
                        break;
                    }
                    if (item == STOP_SIGNAL) break;
                    short[] pcm = (short[]) item;
                    chunks.add(pcm);
                    samples += pcm.length;
                    processLive(pcm);
                }
                if (cancelRequested) cancelled = true;
                if (!cancelled) {
                    try {
                        text = finishRecognition();
                    } catch (IOException | RuntimeException finishFailed) {
                        failure = VoiceEvents.NOTICE_ERROR;
                    }
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                cancelled = true;
            } finally {
                try {
                    liveSession.close();
                } catch (RuntimeException ignored) {
                    // Closing the native session is best effort on the way out.
                }
                clearGuard();
                final String resultText = text;
                final String resultFailure = failure;
                final boolean wasCancelled = cancelled;
                postControl(() -> onJobFinished(this, wasCancelled, resultText, resultFailure));
            }
        }

        private void processLive(short[] pcm) {
            if (liveFailed) return;
            long started = SystemClock.elapsedRealtimeNanos();
            try {
                String json = liveSession.feed(pcm, 0, pcm.length);
                pushNanos += SystemClock.elapsedRealtimeNanos() - started;
                if (json != null && !transcript.consume(json)) liveFailed = true;
            } catch (IOException | RuntimeException pushFailed) {
                liveFailed = true;
            }
            if (liveFailed) return;
            String preview = transcript.preview();
            if (preview.equals(lastPartial)) return;
            lastPartial = preview;
            if (cancelRequested) return;
            final String shown = preview;
            postMain(() -> {
                if (activeJob == this && !cancelRequested && !closed) notifyText(false, shown);
            });
        }

        private String finishRecognition() throws IOException {
            long audioNanos = samples * 1_000_000_000L / VoiceCapture.SAMPLE_RATE;
            if (audioNanos > 0L && pushNanos > audioNanos * 7L / 10L) liveFailed = true;
            if (!liveFailed) {
                try {
                    String finishJson = liveSession.finish();
                    if (finishJson == null) return transcript.finishText();
                    if (transcript.consume(finishJson)) return transcript.finishText();
                } catch (IOException | RuntimeException finishLiveFailed) {
                    liveFailed = true;
                }
            }
            try {
                liveSession.close();
            } catch (RuntimeException ignored) {
                // The live session is discarded before the file fallback.
            }
            if (chunks.isEmpty()) return "";
            TinyAsr.FileSession file = engine.openFile(lang, 1);
            try {
                VoiceEvents.Transcript fileText = new VoiceEvents.Transcript();
                short[] batch = new short[80_000];
                int fill = 0;
                for (short[] chunk : chunks) {
                    int offset = 0;
                    while (offset < chunk.length) {
                        int copy = Math.min(chunk.length - offset, batch.length - fill);
                        System.arraycopy(chunk, offset, batch, fill, copy);
                        fill += copy;
                        offset += copy;
                        if (fill == batch.length) {
                            file.push(batch, 0, fill);
                            drainFile(file, fileText);
                            fill = 0;
                        }
                    }
                }
                if (fill > 0) file.push(batch, 0, fill);
                file.finish();
                drainFile(file, fileText);
                return fileText.finishText();
            } finally {
                file.close();
            }
        }

        private void drainFile(TinyAsr.FileSession file, VoiceEvents.Transcript target) throws IOException {
            while (true) {
                String piece = file.next();
                if (piece == null) return;
                if (piece.trim().isEmpty()) continue;
                if (!target.consumeFileWords(piece)) throw new IOException("bad tinyasr file JSON");
            }
        }
    }
}
