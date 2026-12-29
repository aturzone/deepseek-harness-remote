package ir.aturzone.dshremote;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.StatFs;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.zip.GZIPInputStream;

/**
 * Two on-demand TinyASR model packs and the shared Silero VAD model.
 *
 * <p>Files live under {@code noBackupFilesDir/tinyasr}. Downloads use {@code HttpURLConnection}
 * (HTTPS only, also after a redirect) with Range resume into a {@code .part} file, then unpack the gzip stream
 * while hashing to a temporary file and atomically rename it after the pinned unpacked SHA-256 and
 * byte length match. Imports through {@link android.content.ContentResolver} accept either
 * {@code .tzf} or {@code .tzf.gz} (and {@code silero_vad.onnx} or its {@code .gz}) and verify the
 * same pinned digest. Network and disk work runs on a single background executor.
 */
final class VoiceModels implements AutoCloseable {
    static final String GITHUB_COMMIT = "39021c5372df3d311c9968583c60331e03ab097b";
    static final String HF_REVISION = "7a22af6ecb5b28aab96afb92be6b528b079a4d7d";
    static final String GITHUB_MODELS = "https://raw.githubusercontent.com/dkaraush/tinyasr/"
            + GITHUB_COMMIT + "/models/";
    static final String HF_MODELS = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/"
            + HF_REVISION + "/models/";

    static final String VAD_ID = "vad";
    static final String VAD_FILE = "silero_vad.onnx";
    static final String VAD_GZIP_FILE = "silero_vad.onnx.gz";
    static final String VAD_SHA256 = "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31";
    static final long VAD_UNPACKED_BYTES = 2_204_103L;
    static final long VAD_DOWNLOAD_BYTES = 1_936_861L;
    static final long REQUIRED_FREE_BYTES = 80L * 1024 * 1024;
    /** Room for the unpacked copy of an imported file. */
    static final long IMPORT_FREE_BYTES = 48L * 1024 * 1024;
    static final long MAX_UNPACKED_BYTES = 64L * 1024 * 1024;
    static final int MAX_REDIRECTS = 5;
    private static final int BUFFER_BYTES = 64 * 1024;
    private static final String PREFERENCES = "voice";
    private static final String KEY_CONSENT = "consent";

    /** Model pack offered in the voice panel. */
    enum Pack {
        FA("fa", "fa", "fa.tzf", "fa.tzf.gz", "فارسی",
                40_114_515L, 35_815_700L,
                "a80a02ad9ebf8d07b44ab748f7117a76406dab060b4db24d919095e4aab18d8e"),
        EN("en", "en", "en-ru-uk.tzf", "en-ru-uk.tzf.gz", "English",
                38_257_705L, 33_400_935L,
                "78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69");

        final String id;
        final String lang;
        final String modelFile;
        final String gzFile;
        final String displayName;
        final long unpackedBytes;
        final long downloadBytes;
        final String sha256;

        Pack(String id, String lang, String modelFile, String gzFile, String displayName,
                long unpackedBytes, long downloadBytes, String sha256) {
            this.id = id;
            this.lang = lang;
            this.modelFile = modelFile;
            this.gzFile = gzFile;
            this.displayName = displayName;
            this.unpackedBytes = unpackedBytes;
            this.downloadBytes = downloadBytes;
            this.sha256 = sha256;
        }

        Artifact artifact() {
            return new Artifact(id, modelFile, gzFile, sha256, unpackedBytes, downloadBytes);
        }

        /** Parse {@code fa}, {@code en}, {@code en-ru-uk} or the pack display names. */
        static Pack parse(String value) {
            if (value == null) return null;
            String normalized = value.trim().toLowerCase(Locale.ROOT);
            if (normalized.equals("fa") || normalized.equals("persian") || normalized.equals("farsi")
                    || normalized.equals("فارسی")) {
                return FA;
            }
            if (normalized.equals("en") || normalized.equals("english") || normalized.equals("en-ru-uk")) {
                return EN;
            }
            return null;
        }

        static Pack forLang(String lang) {
            if (lang == null) return null;
            String normalized = lang.trim().toLowerCase(Locale.ROOT);
            if (normalized.equals("fa") || normalized.equals("fa-ir")) return FA;
            if (normalized.equals("en") || normalized.equals("en-us") || normalized.equals("en-gb")) return EN;
            return null;
        }

        static Pack fromModelFile(String file) {
            if (file == null) return null;
            for (Pack pack : values()) {
                if (pack.modelFile.equals(file)) return pack;
            }
            return null;
        }
    }

    /** One downloadable file with its pinned unpacked size and SHA-256. */
    static final class Artifact {
        final String id;
        final String targetFile;
        final String gzFile;
        final String sha256;
        final long unpackedBytes;
        final long downloadBytes;

        Artifact(String id, String targetFile, String gzFile, String sha256, long unpackedBytes,
                long downloadBytes) {
            this.id = id;
            this.targetFile = targetFile;
            this.gzFile = gzFile;
            this.sha256 = sha256;
            this.unpackedBytes = unpackedBytes;
            this.downloadBytes = downloadBytes;
        }

        String[] sources() {
            return new String[] {GITHUB_MODELS + gzFile, HF_MODELS + gzFile};
        }
    }

    static final Artifact VAD = new Artifact(VAD_ID, VAD_FILE, VAD_GZIP_FILE, VAD_SHA256,
            VAD_UNPACKED_BYTES, VAD_DOWNLOAD_BYTES);

    /** Error codes reported to {@link VoiceController}; no localized text or secrets. */
    enum Error {
        NONE,
        CONSENT_REQUIRED,
        INVALID_PACK,
        SPACE,
        NETWORK,
        HTTP,
        IO,
        HASH_MISMATCH,
        WRONG_PACK,
        CANCELLED,
        BUSY
    }

    /** Result of one download, import or delete operation. */
    static final class Result {
        final boolean ok;
        final Error error;
        final Pack pack;
        final String installedId;
        final boolean modelInstalled;
        final boolean vadInstalled;

        private Result(boolean ok, Error error, Pack pack, String installedId, boolean modelInstalled,
                boolean vadInstalled) {
            this.ok = ok;
            this.error = error;
            this.pack = pack;
            this.installedId = installedId == null ? "" : installedId;
            this.modelInstalled = modelInstalled;
            this.vadInstalled = vadInstalled;
        }

        static Result ok(Pack pack, String installedId, boolean modelInstalled, boolean vadInstalled) {
            return new Result(true, Error.NONE, pack, installedId, modelInstalled, vadInstalled);
        }

        static Result failed(Pack pack, Error error) {
            return new Result(false, error, pack, "", false, false);
        }

        static Result deleted(Pack pack) {
            return new Result(true, Error.NONE, pack, pack == null ? "" : pack.id, false, false);
        }
    }

    /** Progress callback; called on the model executor, never with URLs or text. */
    interface Progress {
        void onProgress(String artifactId, long done, long total);
    }

    /** Completion callback; called on the model executor. */
    interface Completion {
        void onComplete(Result result);
    }

    /** Immutable snapshot of one artifact's state. */
    static final class Status {
        final String id;
        final String state;
        final long bytes;

        Status(String id, String state, long bytes) {
            this.id = id;
            this.state = state;
            this.bytes = bytes;
        }
    }

    private final Context context;
    private final File dir;
    private final SharedPreferences preferences;
    private final ExecutorService io;
    private volatile boolean cancelled;
    private volatile HttpURLConnection activeConnection;

    VoiceModels(Context context) {
        this.context = context.getApplicationContext();
        this.dir = modelsDir(this.context);
        this.preferences = this.context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "DshVoiceModels");
            thread.setDaemon(true);
            return thread;
        };
        this.io = Executors.newSingleThreadExecutor(factory);
    }

    static File modelsDir(Context context) {
        return new File(context.getNoBackupFilesDir(), "tinyasr");
    }

    File dir() {
        return dir;
    }

    File modelFile(Pack pack) {
        return new File(dir, pack.modelFile);
    }

    File vadFile() {
        return new File(dir, VAD_FILE);
    }

    static File modelFile(File dir, Artifact artifact) {
        return new File(dir, artifact.targetFile);
    }

    static File partFile(File dir, String name) {
        return new File(dir, name + ".part");
    }

    static File compressedPartFile(File dir, Artifact artifact) {
        return new File(dir, artifact.gzFile + ".part");
    }

    boolean hasConsent() {
        return preferences.getBoolean(KEY_CONSENT, false);
    }

    void setConsent(boolean granted) {
        preferences.edit().putBoolean(KEY_CONSENT, granted).commit();
    }

    /** Current state of a pack from its files: absent, partial or ready. */
    String packState(Pack pack) {
        return stateOf(dir, pack.modelFile, pack.gzFile, pack.unpackedBytes);
    }

    String vadState() {
        return stateOf(dir, VAD_FILE, VAD_GZIP_FILE, VAD_UNPACKED_BYTES);
    }

    boolean vadReady() {
        return "ready".equals(vadState());
    }

    List<Status> list() {
        List<Status> out = new ArrayList<>();
        for (Pack pack : Pack.values()) {
            out.add(new Status(pack.id, packState(pack), fileLength(new File(dir, pack.modelFile))));
        }
        out.add(new Status(VAD_ID, vadState(), fileLength(vadFile())));
        return out;
    }

    /** Delete a pack's model file and its partial downloads, and with the last pack also the VAD model. */
    boolean delete(Pack pack) {
        if (pack == null) return false;
        Artifact artifact = pack.artifact();
        boolean removed = deleteIfExists(new File(dir, artifact.targetFile));
        removed |= deleteIfExists(partFile(dir, artifact.targetFile));
        removed |= deleteIfExists(compressedPartFile(dir, artifact));
        boolean last = true;
        for (Pack other : Pack.values()) last &= VoiceEvents.PACK_ABSENT.equals(packState(other));
        if (last) deleteVad();
        return removed || !modelFile(pack).exists();
    }

    /** Delete the shared Silero VAD model and its partial files. */
    boolean deleteVad() {
        boolean removed = deleteIfExists(new File(dir, VAD_FILE));
        removed |= deleteIfExists(partFile(dir, VAD_FILE));
        removed |= deleteIfExists(compressedPartFile(dir, VAD));
        return removed || !vadFile().exists();
    }

    /** Remove both model packs and the shared VAD model. */
    void clearAll() {
        for (Pack pack : Pack.values()) delete(pack);
        deleteVad();
    }

    /** Verify the installed files against the pinned hashes before loading them. */
    boolean verifyInstalled(Pack pack) {
        if (pack == null) return false;
        return verifyFile(new File(dir, pack.modelFile), pack.unpackedBytes, pack.sha256)
                && verifyFile(vadFile(), VAD_UNPACKED_BYTES, VAD_SHA256);
    }

    /** Verify only the VAD file hash. */
    boolean verifyVad() {
        return verifyFile(vadFile(), VAD_UNPACKED_BYTES, VAD_SHA256);
    }

    /** Download the pack plus the shared VAD model on the background executor. */
    void downloadAsync(Pack pack, Progress progress, Completion completion) {
        if (pack == null) {
            if (completion != null) completion.onComplete(Result.failed(null, Error.INVALID_PACK));
            return;
        }
        cancelled = false;
        submit(completion, () -> downloadSync(pack, progress));
    }

    /** Import a chosen {@code .tzf}, {@code .tzf.gz}, {@code .onnx} or {@code .onnx.gz} file. */
    void importAsync(Pack expected, Uri uri, Progress progress, Completion completion) {
        cancelled = false;
        submit(completion, () -> importSync(expected, uri, progress));
    }

    /** Cancel the active or waiting download or import; the partial download file stays for Range resume. */
    void cancel() {
        cancelled = true;
        HttpURLConnection connection = activeConnection;
        if (connection != null) {
            try {
                connection.disconnect();
            } catch (RuntimeException ignored) {
                // Disconnecting is best effort; the read loop also checks the cancelled flag.
            }
        }
    }

    private void submit(Completion completion, Callable<Result> task) {
        try {
            io.execute(() -> {
                Result result;
                try {
                    result = task.call();
                } catch (SizeLimitExceededException oversized) {
                    result = Result.failed(null, Error.HASH_MISMATCH);
                } catch (IOException ioError) {
                    result = Result.failed(null, Error.IO);
                } catch (Exception runtime) {
                    result = Result.failed(null, Error.IO);
                }
                if (completion != null) completion.onComplete(result);
            });
        } catch (RejectedExecutionException closed) {
            if (completion != null) completion.onComplete(Result.failed(null, Error.IO));
        }
    }

    private Result downloadSync(Pack pack, Progress progress) {
        if (!hasConsent()) return Result.failed(pack, Error.CONSENT_REQUIRED);
        if (!ensureDir()) return Result.failed(pack, Error.IO);
        Artifact packArtifact = pack.artifact();
        boolean modelValid = verifyFile(new File(dir, packArtifact.targetFile), packArtifact.unpackedBytes,
                packArtifact.sha256);
        boolean vadValid = verifyFile(vadFile(), VAD.unpackedBytes, VAD.sha256);
        if (modelValid && vadValid) {
            notifyProgress(progress, pack.id, packArtifact.downloadBytes, packArtifact.downloadBytes);
            return Result.ok(pack, pack.id, true, true);
        }
        if (!hasFreeSpace(dir, REQUIRED_FREE_BYTES)) return Result.failed(pack, Error.SPACE);
        long vadBytes = vadValid ? 0L : VAD.downloadBytes;
        long all = vadBytes + (modelValid ? 0L : packArtifact.downloadBytes);
        if (!vadValid) {
            if (vadFile().exists()) deleteIfExists(vadFile());
            Error vadError = ensureArtifact(VAD, partOf(progress, 0L, VAD.downloadBytes, all));
            if (vadError != Error.NONE) return Result.failed(pack, vadError);
        }
        if (!modelValid) {
            if (new File(dir, packArtifact.targetFile).exists()) deleteIfExists(new File(dir, packArtifact.targetFile));
            Error packError = ensureArtifact(packArtifact,
                    partOf(progress, vadBytes, packArtifact.downloadBytes, all));
            if (packError != Error.NONE) return Result.failed(pack, packError);
        }
        notifyProgress(progress, pack.id, packArtifact.downloadBytes, packArtifact.downloadBytes);
        return Result.ok(pack, pack.id, true, true);
    }

    private Error ensureArtifact(Artifact artifact, Progress progress) {
        File target = new File(dir, artifact.targetFile);
        if (verifyFile(target, artifact.unpackedBytes, artifact.sha256)) return Error.NONE;
        File gzPart = compressedPartFile(dir, artifact);
        Error lastError = Error.NETWORK;
        for (int round = 0; round < 2; round++) {
            String[] sources = artifact.sources();
            for (String source : sources) {
                if (cancelled) return Error.CANCELLED;
                if (!isAllowedUrl(source)) {
                    lastError = Error.HTTP;
                    continue;
                }
                Error fetched = fetchToPart(source, artifact, gzPart, progress);
                if (fetched == Error.CANCELLED) return Error.CANCELLED;
                if (fetched != Error.NONE) {
                    lastError = fetched;
                    continue;
                }
                Error unpacked = unpackAndInstall(artifact, gzPart, target, progress);
                if (unpacked == Error.NONE) return Error.NONE;
                if (unpacked == Error.CANCELLED) return Error.CANCELLED;
                deleteIfExists(gzPart);
                deleteIfExists(partFile(dir, artifact.targetFile));
                lastError = unpacked;
            }
        }
        return lastError;
    }

    private Error fetchToPart(String source, Artifact artifact, File gzPart, Progress progress) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(source);
            long existing = gzPart.isFile() ? gzPart.length() : 0L;
            if (existing > artifact.downloadBytes) {
                deleteIfExists(gzPart);
                existing = 0L;
            }
            int response = -1;
            for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
                if (!isAllowedUrl(url.toString())) return Error.HTTP;
                HttpURLConnection current = (HttpURLConnection) url.openConnection();
                current.setInstanceFollowRedirects(false);
                current.setConnectTimeout(15_000);
                current.setReadTimeout(30_000);
                current.setRequestProperty("Accept-Encoding", "identity");
                current.setRequestProperty("User-Agent", "DSHRemote");
                if (existing > 0L) current.setRequestProperty("Range", "bytes=" + existing + "-");
                activeConnection = current;
                if (cancelled) return Error.CANCELLED;
                int code = current.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = current.getHeaderField("Location");
                    current.disconnect();
                    if (location == null || location.isEmpty()) return Error.HTTP;
                    url = new URL(url, location);
                    continue;
                }
                connection = current;
                response = code;
                break;
            }
            if (connection == null) return Error.HTTP;
            if (response == 416) {
                if (existing > 0L) return Error.NONE;
                return Error.HTTP;
            }
            long rangeStart = parseContentRangeStart(connection.getHeaderField("Content-Range"));
            String action = resumeAction(response, rangeStart, existing);
            if (action.equals("complete")) return Error.NONE;
            if (action.equals("invalid")) return Error.HTTP;
            boolean append = action.equals("append");
            long contentLength = connection.getContentLengthLong();
            long total = contentLength > 0L ? (append ? existing + contentLength : contentLength)
                    : artifact.downloadBytes;
            if (total <= 0L) total = artifact.downloadBytes;
            long written = append ? existing : 0L;
            long readThisResponse = 0L;
            boolean oversized = false;
            InputStream input = connection.getInputStream();
            try (InputStream in = new BufferedInputStream(input);
                    FileOutputStream out = new FileOutputStream(gzPart, append)) {
                byte[] buffer = new byte[BUFFER_BYTES];
                long lastReported = written;
                while (true) {
                    if (cancelled) return Error.CANCELLED;
                    int count = in.read(buffer);
                    if (count < 0) break;
                    if (count == 0) continue;
                    if (written + count > artifact.downloadBytes) {
                        oversized = true;
                        break;
                    }
                    out.write(buffer, 0, count);
                    written += count;
                    readThisResponse += count;
                    if (written - lastReported >= 256L * 1024L) {
                        notifyProgress(progress, artifact.id, written, total);
                        lastReported = written;
                    }
                }
                out.flush();
                out.getFD().sync();
            }
            if (oversized) {
                // The pinned file is smaller, so this is another file.
                deleteIfExists(gzPart);
                return Error.HASH_MISMATCH;
            }
            if (contentLength >= 0L && readThisResponse < contentLength) return Error.NETWORK;
            notifyProgress(progress, artifact.id, written, total);
            return Error.NONE;
        } catch (IOException io) {
            return cancelled ? Error.CANCELLED : Error.NETWORK;
        } catch (RuntimeException runtime) {
            return cancelled ? Error.CANCELLED : Error.NETWORK;
        } finally {
            activeConnection = null;
            if (connection != null) connection.disconnect();
        }
    }

    private Error unpackAndInstall(Artifact artifact, File gzPart, File target, Progress progress) {
        if (cancelled) return Error.CANCELLED;
        File temp = partFile(dir, artifact.targetFile);
        deleteIfExists(temp);
        DigestResult digest;
        try (InputStream raw = new BufferedInputStream(new FileInputStream(gzPart));
                GZIPInputStream gzipped = new GZIPInputStream(raw);
                FileOutputStream out = new FileOutputStream(temp)) {
            digest = copyAndHash(gzipped, out, artifact.unpackedBytes);
            out.flush();
            out.getFD().sync();
        } catch (SizeLimitExceededException oversized) {
            deleteIfExists(temp);
            return Error.HASH_MISMATCH;
        } catch (IOException badStream) {
            deleteIfExists(temp);
            return Error.HASH_MISMATCH;
        }
        if (digest.bytes != artifact.unpackedBytes || !artifact.sha256.equals(digest.sha256)) {
            deleteIfExists(temp);
            return Error.HASH_MISMATCH;
        }
        if (cancelled) {
            deleteIfExists(temp);
            return Error.CANCELLED;
        }
        if (!atomicRename(temp, target)) {
            deleteIfExists(temp);
            return Error.IO;
        }
        deleteIfExists(gzPart);
        notifyProgress(progress, artifact.id, artifact.unpackedBytes, artifact.unpackedBytes);
        return Error.NONE;
    }

    private Result importSync(Pack expected, Uri uri, Progress progress) {
        if (!hasConsent()) return Result.failed(expected, Error.CONSENT_REQUIRED);
        if (uri == null) return Result.failed(expected, Error.IO);
        if (!ensureDir()) return Result.failed(expected, Error.IO);
        deleteIfExists(partFile(dir, "import"));
        if (!hasFreeSpace(dir, IMPORT_FREE_BYTES)) return Result.failed(expected, Error.SPACE);
        Result result;
        try {
            InputStream raw = context.getContentResolver().openInputStream(uri);
            if (raw == null) return Result.failed(expected, Error.IO);
            result = importFrom(dir, expected, new CancellableInput(raw));
        } catch (IOException | RuntimeException unreadable) {
            result = Result.failed(expected, Error.IO);
        }
        return cancelled && !result.ok ? Result.failed(expected, Error.CANCELLED) : result;
    }

    /** Installs the pinned file that {@code input} holds, packed or not, and closes it. Any other content leaves nothing. */
    static Result importFrom(File dir, Pack expected, InputStream input) {
        File temp = partFile(dir, "import");
        DigestResult digest;
        try (InputStream buffered = new BufferedInputStream(input);
                FileOutputStream out = new FileOutputStream(temp)) {
            buffered.mark(2);
            boolean gzip = isGzipHeader(buffered.read(), buffered.read());
            buffered.reset();
            digest = gzip ? gunzipAndHash(buffered, out, MAX_UNPACKED_BYTES)
                    : copyAndHash(buffered, out, MAX_UNPACKED_BYTES);
            out.flush();
            out.getFD().sync();
        } catch (SizeLimitExceededException oversized) {
            deleteIfExists(temp);
            return Result.failed(expected, Error.HASH_MISMATCH);
        } catch (IOException | RuntimeException unreadable) {
            deleteIfExists(temp);
            return Result.failed(expected, Error.IO);
        }
        Artifact found = identify(digest);
        if (found == null) {
            deleteIfExists(temp);
            return Result.failed(expected, Error.HASH_MISMATCH);
        }
        Artifact expectedArtifact = expected == null ? null : expected.artifact();
        boolean isVad = VAD_ID.equals(found.id);
        if (expectedArtifact != null && !isVad && !expectedArtifact.id.equals(found.id)) {
            deleteIfExists(temp);
            return Result.failed(expected, Error.WRONG_PACK);
        }
        File target = new File(dir, found.targetFile);
        if (!atomicRename(temp, target)) {
            deleteIfExists(temp);
            return Result.failed(expected, Error.IO);
        }
        Pack installedPack = isVad ? expected : Pack.fromModelFile(found.targetFile);
        if (isVad) {
            return Result.ok(expected, VAD_ID, false, true);
        }
        return Result.ok(installedPack, found.id, installedPack != null, false);
    }

    /** Ends an import between two reads after {@link #cancel()}. */
    private final class CancellableInput extends FilterInputStream {
        CancellableInput(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            if (cancelled) throw new InterruptedIOException();
            return super.read();
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (cancelled) throw new InterruptedIOException();
            return super.read(buffer, offset, length);
        }
    }

    /** Progress of one file as a part of {@code all} bytes, after the {@code before} bytes of other files. */
    static Progress partOf(Progress progress, long before, long size, long all) {
        if (progress == null) return null;
        return (artifactId, done, total) -> {
            long part = total <= 0L ? 0L : (long) ((double) Math.min(done, total) / total * size);
            progress.onProgress(artifactId, before + part, all);
        };
    }

    private void notifyProgress(Progress progress, String artifactId, long done, long total) {
        if (progress == null) return;
        try {
            progress.onProgress(artifactId, done, total);
        } catch (RuntimeException ignored) {
            // A listener failure must not abort a download or unpack.
        }
    }

    private boolean ensureDir() {
        return dir.isDirectory() || dir.mkdirs();
    }

    private static boolean hasFreeSpace(File dir, long need) {
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) return false;
            StatFs stat = new StatFs(dir.getAbsolutePath());
            return enoughSpace(stat.getAvailableBytes(), need);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    @Override
    public void close() {
        cancel();
        io.shutdown();
    }

    // Pure helpers, covered by VoiceModelsTest on the host JVM.

    static final class DigestResult {
        final String sha256;
        final long bytes;

        DigestResult(String sha256, long bytes) {
            this.sha256 = sha256;
            this.bytes = bytes;
        }
    }

    static final class SizeLimitExceededException extends IOException {
        private static final long serialVersionUID = 1L;

        SizeLimitExceededException() {
            super("stream exceeds the allowed size");
        }
    }

    static boolean enoughSpace(long availableBytes, long neededBytes) {
        return availableBytes >= neededBytes;
    }

    static DigestResult copyAndHash(InputStream input, OutputStream output, long maxBytes) throws IOException {
        MessageDigest digest = sha256Digest();
        byte[] buffer = new byte[BUFFER_BYTES];
        long total = 0L;
        while (true) {
            int count = input.read(buffer);
            if (count < 0) break;
            if (count == 0) continue;
            total += count;
            if (total > maxBytes) throw new SizeLimitExceededException();
            digest.update(buffer, 0, count);
            output.write(buffer, 0, count);
        }
        return new DigestResult(hex(digest.digest()), total);
    }

    static DigestResult gunzipAndHash(InputStream gz, OutputStream output, long maxBytes) throws IOException {
        try (GZIPInputStream gzipped = new GZIPInputStream(gz)) {
            return copyAndHash(gzipped, output, maxBytes);
        }
    }

    static String sha256Hex(InputStream input, long maxBytes) throws IOException {
        MessageDigest digest = sha256Digest();
        byte[] buffer = new byte[BUFFER_BYTES];
        long total = 0L;
        while (true) {
            int count = input.read(buffer);
            if (count < 0) break;
            if (count == 0) continue;
            total += count;
            if (total > maxBytes) throw new SizeLimitExceededException();
            digest.update(buffer, 0, count);
        }
        return hex(digest.digest());
    }

    static String sha256Hex(File file) throws IOException {
        try (InputStream input = new BufferedInputStream(new FileInputStream(file))) {
            return sha256Hex(input, Long.MAX_VALUE);
        }
    }

    static String sha256Hex(byte[] data) {
        MessageDigest digest = sha256Digest();
        digest.update(data);
        return hex(digest.digest());
    }

    private static MessageDigest sha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    static String hex(byte[] bytes) {
        char[] digits = "0123456789abcdef".toCharArray();
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 0xff;
            out[i * 2] = digits[value >>> 4];
            out[i * 2 + 1] = digits[value & 0x0f];
        }
        return new String(out);
    }

    static boolean verifyFile(File file, long expectedBytes, String expectedSha256) {
        if (file == null || !file.isFile() || file.length() != expectedBytes) return false;
        try {
            return expectedSha256.equals(sha256Hex(file));
        } catch (IOException io) {
            return false;
        }
    }

    static boolean isGzipHeader(int first, int second) {
        return first == 0x1f && second == 0x8b;
    }

    /** State derived from target and part files without hashing: absent, partial or ready. */
    static String stateOf(File dir, String targetName, String gzName, long expectedBytes) {
        if (dir == null || targetName == null) return "absent";
        File target = new File(dir, targetName);
        if (target.isFile() && target.length() == expectedBytes) return "ready";
        if (target.exists()) return "partial";
        if (new File(dir, targetName + ".part").exists()) return "partial";
        if (gzName != null && new File(dir, gzName + ".part").exists()) return "partial";
        return "absent";
    }

    /** Parse the start offset of {@code Content-Range: bytes start-end/total}; -1 when invalid. */
    static long parseContentRangeStart(String header) {
        if (header == null) return -1L;
        String value = header.trim();
        if (!value.regionMatches(true, 0, "bytes ", 0, 6)) return -1L;
        String range = value.substring(6).trim();
        int dash = range.indexOf('-');
        if (dash <= 0) return -1L;
        try {
            long start = Long.parseLong(range.substring(0, dash).trim());
            return start >= 0L ? start : -1L;
        } catch (NumberFormatException bad) {
            return -1L;
        }
    }

    /** append: append to .part; restart: truncate and start at zero; complete: verify existing. */
    static String resumeAction(int responseCode, long contentRangeStart, long existingBytes) {
        if (responseCode == 206) {
            return contentRangeStart == existingBytes && existingBytes >= 0L ? "append" : "invalid";
        }
        if (responseCode == 200) return "restart";
        if (responseCode == 416 && existingBytes > 0L) return "complete";
        return "invalid";
    }

    static boolean isAllowedUrl(String value) {
        if (value == null) return false;
        try {
            URL url = new URL(value);
            String protocol = url.getProtocol();
            if (!"https".equalsIgnoreCase(protocol)) return false;
            if (url.getHost() == null || url.getHost().isEmpty()) return false;
            return url.getUserInfo() == null;
        } catch (MalformedURLException bad) {
            return false;
        }
    }

    static Artifact identify(DigestResult digest) {
        if (digest == null) return null;
        for (Pack pack : Pack.values()) {
            if (pack.unpackedBytes == digest.bytes && pack.sha256.equals(digest.sha256)) {
                return pack.artifact();
            }
        }
        if (VAD.unpackedBytes == digest.bytes && VAD.sha256.equals(digest.sha256)) return VAD;
        return null;
    }

    static String extensionHint(String name) {
        if (name == null) return "";
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".tzf.gz") || lower.endsWith(".onnx.gz")) return "gz";
        if (lower.endsWith(".tzf")) return "tzf";
        if (lower.endsWith(".onnx")) return "onnx";
        return "";
    }

    static int percent(long done, long total) {
        if (total <= 0L) return done > 0L ? 100 : 0;
        long value = done * 100L / total;
        if (value < 0L) return 0;
        if (value > 100L) return 100;
        return (int) value;
    }

    static boolean atomicRename(File temp, File target) {
        if (temp == null || target == null || !temp.isFile()) return false;
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return false;
        if (temp.renameTo(target)) return true;
        if (target.exists() && target.delete() && temp.renameTo(target)) return true;
        return false;
    }

    static boolean deleteIfExists(File file) {
        return file != null && file.exists() && file.delete();
    }

    static long fileLength(File file) {
        return file != null && file.isFile() ? file.length() : 0L;
    }

    static List<Pack> packs() {
        return Arrays.asList(Pack.FA, Pack.EN);
    }
}
