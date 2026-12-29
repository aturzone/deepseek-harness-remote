package ir.aturzone.dshremote;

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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;

/**
 * Voice dictation state machine between the Blood contract (op 23 VOICE and events 17..19) and the
 * native engine, model manager and capture. The host creates it for the first voice command, so an app
 * launch loads no library and opens no file of this feature. The microphone opens only for {@code start}.
 *
 * <p>{@link #handle(String)} accepts {@code open} (report the state), {@code start}, {@code stop}, {@code cancel},
 * {@code lang:<code>}, {@code download:<pack>}, {@code import:<pack>}, {@code cancel-model} (the running download or
 * import), {@code delete:<pack>} and {@code consent}; {@code pause}/{@code resume} are optional capture controls.
 * Recorded sound and recognized text stay in memory. State mutations run on one control executor and event callbacks
 * are delivered on the main thread through {@link Listener}. The crash guard {@code voice.guard}
 * is set synchronously before loading models and for the lifetime of a native session, and cleared
 * after the native call returns cleanly; a guard left by an earlier process disables voice for this
 * process and is cleared.
 */
final class VoiceController implements AutoCloseable {
    static final long IDLE_FREE_MS = 3L * 60L * 1000L;
    private static final String PREFERENCES = "voice";
    private static final String KEY_GUARD = "voice.guard";
    private static final String KEY_LANG = "voice.lang";
    /** Shortest time between two level events. */
    private static final long LEVEL_MS = 95L;
    /** A level byte above this one is sound. */
    private static final int QUIET_LEVEL = 3;
    /** What {@link #KEY_GUARD} said when this process first used voice. Later values belong to this process. */
    private static Boolean guardAtLaunch;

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

    }

    private final Context context;
    private final MicrophoneGate microphone;
    private final Listener listener;
    private final SharedPreferences preferences;
    private final VoiceModels models;
    private final Handler main;
    private final ExecutorService control;
    private final Runnable idleFreeTask = () -> postControl(this::idleFreeIfPossible);

    private volatile boolean closed;
    /** The host is gone or going; it gets no more events. */
    private volatile boolean closing;
    /** The activity is visible. Recording never starts without it. */
    private volatile boolean visible = true;
    private volatile RecognitionJob activeJob;
    private TinyAsr engine;
    private VoiceCapture capture;
    private RecognitionJob currentJob;
    private String phase;
    private String notice;
    private int seconds;
    /** Start again when the cancelled recognition has ended. */
    private boolean startNext;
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
        this.guardTripped = guardAtLaunch(this.preferences);
        String savedLang = this.preferences.getString(KEY_LANG, "fa");
        VoiceModels.Pack savedPack = VoiceModels.Pack.forLang(savedLang);
        this.lang = savedPack == null ? VoiceModels.Pack.FA.lang : savedPack.lang;
        this.phase = this.guardTripped ? VoiceEvents.PHASE_DISABLED : VoiceEvents.PHASE_IDLE;
        this.notice = this.guardTripped ? VoiceEvents.NOTICE_GUARD : VoiceEvents.NOTICE_NONE;
    }

    private static synchronized boolean guardAtLaunch(SharedPreferences preferences) {
        if (guardAtLaunch == null) {
            guardAtLaunch = preferences.getBoolean(KEY_GUARD, false);
            if (guardAtLaunch) preferences.edit().putBoolean(KEY_GUARD, false).commit();
        }
        return guardAtLaunch;
    }

    /** Handle one OP_VOICE command from Blood. Safe from the main thread. */
    void handle(String command) {
        if (closing || command == null) return;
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

    /**
     * The activity is visible or not. A hidden one records nothing: a start that still waits for the permission or the
     * model ends. A dictation that {@link #onPause} stopped keeps finishing its text.
     */
    void setVisible(boolean now) {
        visible = now;
        if (now) return;
        postControl(() -> {
            if (closed || visible) return;
            startNext = false;
            if (awaitingPermission || VoiceEvents.PHASE_LISTENING.equals(phase)
                    || VoiceEvents.PHASE_PAUSED.equals(phase)) {
                initiateStop();
            }
        });
    }

    /** Release models on critical memory trim, and after a running dictation, whose text the user still wants. */
    void onTrim(int level) {
        if (level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) return;
        postControl(() -> {
            if (closed) return;
            if (currentJob != null) {
                trimFreePending = true;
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
        if (closing) return;
        closing = true;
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
            case "cancel-model":
                if (op != VoiceEvents.OP_NONE) {
                    models.cancel();
                    notice = VoiceEvents.NOTICE_CANCELLED;
                    emitState();
                }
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
        if (currentJob != null && currentJob.queue.isCancelled()) {
            // The cancelled recognition needs a moment to leave the engine.
            startNext = true;
            phase = VoiceEvents.PHASE_LOADING;
            notice = VoiceEvents.NOTICE_NONE;
            emitState();
            return;
        }
        if (awaitingPermission || currentJob != null) {
            notice = VoiceEvents.NOTICE_BUSY;
            emitState();
            return;
        }
        seconds = 0;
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
        if (!VoiceEvents.PACK_READY.equals(models.packState(pack)) || !models.vadReady()) {
            phase = VoiceEvents.PHASE_ERROR;
            notice = VoiceEvents.NOTICE_MODEL_MISSING;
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
            if (closing) return;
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
        if (!canRecord()) return;
        phase = VoiceEvents.PHASE_LOADING;
        notice = VoiceEvents.NOTICE_NONE;
        emitState();
        // The hash is checked before the native code reads a file, which takes a moment for a pack.
        boolean ready = engine != null && engine.isModelLoaded() && pack.id.equals(loadedPackId);
        String modelError = ready ? null : modelProblem(pack);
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
        // Loading took a while; the user may have left the app.
        if (!canRecord()) {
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
        RecognitionJob job = new RecognitionJob(session, lang);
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
                    : "busy".equals(failed.code) ? VoiceEvents.NOTICE_MIC_BUSY : VoiceEvents.NOTICE_ERROR;
            job.cancel(code);
            return;
        }
        if (microphone != null) microphone.setNativeCaptureActive(true);
        main.removeCallbacks(idleFreeTask);
        phase = VoiceEvents.PHASE_LISTENING;
        notice = VoiceEvents.NOTICE_NONE;
        emitState();
    }

    /** Whether the activity is still there to show that it records. */
    private boolean canRecord() {
        if (visible && !closing) return true;
        phase = VoiceEvents.PHASE_IDLE;
        notice = VoiceEvents.NOTICE_NONE;
        emitState();
        return false;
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
            notice = VoiceEvents.NOTICE_BUSY;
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

    private void initiateStop() {
        if (startNext) {
            initiateCancel("");
            return;
        }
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
        if (!job.queue.isCancelled()) {
            job.queue.finish();
            phase = VoiceEvents.PHASE_FINISHING;
            notice = VoiceEvents.NOTICE_NONE;
            emitState();
        }
    }

    private void initiateCancel(String abortNotice) {
        startNext = false;
        if (awaitingPermission) {
            awaitingPermission = false;
            startToken++;
            phase = guardTripped ? VoiceEvents.PHASE_DISABLED : VoiceEvents.PHASE_IDLE;
            notice = abortNotice == null || abortNotice.isEmpty() ? VoiceEvents.NOTICE_NONE : abortNotice;
            emitState();
            return;
        }
        if (currentJob == null) {
            if (!guardTripped) {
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
            if (startNext) {
                startNext = false;
                startCommand();
                return;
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
        if (job.limited) notice = VoiceEvents.NOTICE_LIMIT;
        if (text == null || text.isEmpty()) {
            notice = VoiceEvents.NOTICE_NO_SPEECH;
            if (trimFreePending) {
                trimFreePending = false;
                freeModelsNow();
            }
            emitState();
            scheduleIdleFree();
            return;
        }
        emitText(true, text);
        if (trimFreePending) {
            trimFreePending = false;
            freeModelsNow();
        }
        emitState();
        scheduleIdleFree();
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
        } else {
            freeModelsNow();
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

    private String noticeForModelError(VoiceModels.Error error, String operation) {
        switch (error) {
            case CONSENT_REQUIRED:
                return VoiceEvents.NOTICE_CONSENT;
            case SPACE:
                return VoiceEvents.NOTICE_NO_SPACE;
            case NETWORK:
                return VoiceEvents.NOTICE_NETWORK;
            case HASH_MISMATCH:
                return VoiceEvents.NOTICE_HASH_MISMATCH;
            case WRONG_PACK:
                return VoiceEvents.NOTICE_WRONG_PACK;
            case CANCELLED:
                return VoiceEvents.NOTICE_CANCELLED;
            case HTTP:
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
        state.seconds = seconds;
        String line = state.format();
        postMain(() -> notifyState(line));
    }

    private void emitText(boolean finalText, String text) {
        postMain(() -> notifyText(finalText, text));
    }

    private void notifyState(String line) {
        if (closing) return;
        try {
            listener.onState(line);
        } catch (RuntimeException ignored) {
            // A host callback failure must not stop voice state processing.
        }
    }

    private void notifyLevel(byte[] levels) {
        if (closing) return;
        try {
            listener.onLevel(levels);
        } catch (RuntimeException ignored) {
            // A host callback failure must not stop voice level processing.
        }
    }

    private void notifyText(boolean finalText, String text) {
        if (closing) return;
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
        // Used on the capture thread only.
        private long samples;
        private long levelAt;
        private boolean silent;

        CaptureCallbacks(RecognitionJob job) {
            this.job = job;
        }

        @Override
        public void onPcm(short[] pcm, int length) {
            if (length <= 0) return;
            short[] chunk = pcm.length == length ? pcm : Arrays.copyOf(pcm, length);
            if (!job.queue.offer(chunk)) {
                // This phone recognizes far too slowly. What was recorded so far still becomes text.
                onLimitReached();
                return;
            }
            int before = (int) (samples / VoiceCapture.SAMPLE_RATE);
            samples += length;
            int now = (int) (samples / VoiceCapture.SAMPLE_RATE);
            if (now == before) return;
            postControl(() -> {
                if (activeJob != job || job.queue.isCancelled() || closed) return;
                seconds = now;
                emitState();
            });
        }

        @Override
        public void onLevel(byte[] levels) {
            if (job.queue.isCancelled() || activeJob != job) return;
            if (silent && levels.length > 0 && (levels[levels.length - 1] & 0xff) > QUIET_LEVEL) {
                silent = false;
                postControl(() -> {
                    if (activeJob != job || !VoiceEvents.NOTICE_NO_SOUND.equals(notice)) return;
                    notice = VoiceEvents.NOTICE_NONE;
                    emitState();
                });
            }
            long now = SystemClock.elapsedRealtime();
            if (now - levelAt < LEVEL_MS) return;
            levelAt = now;
            byte[] copy;
            try {
                copy = VoiceEvents.copyLevels(levels);
            } catch (IllegalArgumentException bad) {
                return;
            }
            postMain(() -> {
                if (activeJob == job && !job.queue.isCancelled()) notifyLevel(copy);
            });
        }

        @Override
        public void onSilence() {
            silent = true;
            postControl(() -> {
                if (activeJob == job && !job.queue.isCancelled() && !closed) {
                    notice = VoiceEvents.NOTICE_NO_SOUND;
                    emitState();
                }
            });
        }

        @Override
        public void onLimitReached() {
            postControl(() -> {
                if (activeJob != job || job.queue.isCancelled() || job.limited || closed) return;
                job.limited = true;
                stopCapture();
                job.queue.finish();
                phase = VoiceEvents.PHASE_FINISHING;
                notice = VoiceEvents.NOTICE_LIMIT;
                emitState();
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
        final TinyAsr.Session liveSession;
        final VoiceQueue queue = new VoiceQueue(VoiceQueue.CAPACITY);
        /** The whole recording, at most five minutes, for {@link #finishRecognition}. */
        final List<short[]> chunks = new ArrayList<>();
        final Thread thread;
        /** The recording ended at its longest length. Control thread only. */
        boolean limited;
        volatile String abortNotice = "";
        long samples;
        private long pushNanos;
        private boolean liveFailed;
        private String lastPartial = "";
        private final VoiceEvents.Transcript transcript = new VoiceEvents.Transcript();

        RecognitionJob(TinyAsr.Session liveSession, String lang) {
            this.liveSession = liveSession;
            this.lang = lang;
            this.thread = new Thread(this, "DshVoiceAsr");
            this.thread.setDaemon(true);
        }

        void cancel(String noticeCode) {
            if (noticeCode != null && !noticeCode.isEmpty()) abortNotice = noticeCode;
            queue.cancel();
        }

        @Override
        public void run() {
            String text = null;
            String failure = null;
            boolean cancelled = false;
            try {
                short[] pcm;
                while ((pcm = queue.take()) != null) {
                    chunks.add(pcm);
                    samples += pcm.length;
                    processLive(pcm);
                }
                cancelled = queue.isCancelled();
                if (!cancelled) {
                    try {
                        text = finishRecognition();
                    } catch (IOException | RuntimeException finishFailed) {
                        failure = VoiceEvents.NOTICE_ERROR;
                    }
                    cancelled = queue.isCancelled();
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
            if (queue.isCancelled()) return;
            final String shown = preview;
            postMain(() -> {
                if (activeJob == this && !queue.isCancelled()) notifyText(false, shown);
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
                    if (queue.isCancelled()) return "";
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
            while (!queue.isCancelled()) {
                String piece = file.next();
                if (piece == null) return;
                if (piece.trim().isEmpty()) continue;
                if (!target.consumeFileWords(piece)) throw new IOException("bad tinyasr file JSON");
            }
        }
    }
}
