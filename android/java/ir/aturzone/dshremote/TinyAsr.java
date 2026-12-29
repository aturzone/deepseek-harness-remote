package ir.aturzone.dshremote;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;

/**
 * Safe Java wrapper around the native TinyASR JNI library ({@code libdshasr.so}).
 *
 * <p>The native library is loaded lazily on the first {@link #available()} call. All native calls
 * for a wrapper instance execute on one dedicated {@code DshAsr} thread; callers may call the
 * blocking wrapper methods from any thread and the calls are serialized on that owner thread. Model
 * and session handles are only touched from that thread, never logged, and released on failure.
 */
final class TinyAsr implements AutoCloseable {
    static final int EXPECTED_API_VERSION = 10;

    private static final Object LOAD_LOCK = new Object();
    private static volatile boolean loadTried;
    private static volatile boolean libraryLoaded;

    private static native int nativeVersion();

    /** Pin the calling native thread to the fast CPU cluster and return its core count. */
    private static native int nativeInit();

    private static native long nativeLoadModel(String asrPath, String vadPath, int threads) throws IOException;

    private static native void nativeFreeModel(long model);

    private static native long nativeSessionCreate(long model, String lang, int beam, boolean lowCpu)
            throws IllegalArgumentException;

    private static native byte[] nativeSessionFeedPcm16(long session, short[] pcm, int offset, int length);

    private static native byte[] nativeSessionFinish(long session);

    private static native void nativeSessionFree(long session);

    private static native long nativeFileCreate(long model, String lang, int beam) throws IllegalArgumentException;

    private static native void nativeFilePushPcm16(long file, short[] pcm, int offset, int length);

    private static native void nativeFileFinish(long file);

    private static native byte[] nativeFileNext(long file);

    private static native void nativeFileFree(long file);

    private final ExecutorService owner;
    private volatile boolean closed;
    private volatile String lastError = "";
    private volatile boolean modelLoaded;
    private long modelHandle;
    private long sessionHandle;
    private long fileHandle;
    private volatile int bigCores;

    /** Try to load {@code libdshasr.so} once. Returns false on a missing or refused native library. */
    static boolean available() {
        if (loadTried) return libraryLoaded;
        synchronized (LOAD_LOCK) {
            if (loadTried) return libraryLoaded;
            boolean ok = false;
            try {
                System.loadLibrary("dshasr");
                ok = true;
            } catch (UnsatisfiedLinkError missing) {
                // The optional voice engine is absent on unsupported builds; DSH voice stays usable.
                ok = false;
            } catch (SecurityException denied) {
                ok = false;
            }
            libraryLoaded = ok;
            loadTried = true;
            return ok;
        }
    }

    TinyAsr() {
        if (!available()) throw new UnsatisfiedLinkError("dshasr library unavailable");
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "DshAsr");
            thread.setDaemon(true);
            return thread;
        };
        owner = Executors.newSingleThreadExecutor(factory);
    }

    /** Last native or wrapper error message, empty after a successful operation. */
    String lastError() {
        return lastError;
    }

    /** Native tinyasr API version reported by the loaded library. */
    int version() throws IOException {
        return call(() -> nativeVersion());
    }

    boolean isModelLoaded() {
        return modelLoaded;
    }

    int threads() {
        return bigCores;
    }

    /**
     * Verify the native API version, pin the owner thread to the fast cores, and load the
     * uncompressed {@code .tzf} and {@code silero_vad.onnx} files.
     */
    void loadModels(String asrPath, String vadPath) throws IOException {
        if (asrPath == null || vadPath == null) throw new IOException("missing model path");
        call(() -> {
            requireNoRecognition();
            int version = nativeVersion();
            if (version != EXPECTED_API_VERSION) {
                throw new IOException("unexpected tinyasr API version " + version);
            }
            if (modelHandle != 0) {
                nativeFreeModel(modelHandle);
                modelHandle = 0;
                modelLoaded = false;
            }
            bigCores = nativeInit();
            long loaded = nativeLoadModel(asrPath, vadPath, bigCores);
            modelHandle = loaded;
            modelLoaded = loaded != 0;
            if (!modelLoaded) throw new IOException("tinyasr model load failed");
            return null;
        });
    }

    /** Free the loaded models and any active session or file handle. Safe to call repeatedly. */
    void freeModels() throws IOException {
        call(() -> {
            if (sessionHandle != 0) {
                nativeSessionFree(sessionHandle);
                sessionHandle = 0;
            }
            if (fileHandle != 0) {
                nativeFileFree(fileHandle);
                fileHandle = 0;
            }
            if (modelHandle != 0) {
                nativeFreeModel(modelHandle);
                modelHandle = 0;
            }
            modelLoaded = false;
            return null;
        });
    }

    /** Start a live streaming session for one language code (for example {@code "fa"} or {@code "en"}). */
    Session openSession(String lang, int beam, boolean lowCpu) throws IOException {
        if (lang == null || lang.isEmpty()) throw new IOException("missing language");
        long handle = call(() -> {
            if (sessionHandle != 0 || fileHandle != 0) throw new IOException("recognition already active");
            if (modelHandle == 0) throw new IOException("models are not loaded");
            long created;
            try {
                created = nativeSessionCreate(modelHandle, lang, beam, lowCpu);
            } catch (IllegalArgumentException badLanguageOrModel) {
                throw new IOException(String.valueOf(badLanguageOrModel.getMessage()));
            }
            if (created == 0) throw new IOException("tinyasr session could not start");
            sessionHandle = created;
            return created;
        });
        return new Session(handle);
    }

    /** Start a file transcription session for buffered PCM after a slow live pass. */
    FileSession openFile(String lang, int beam) throws IOException {
        if (lang == null || lang.isEmpty()) throw new IOException("missing language");
        long handle = call(() -> {
            if (sessionHandle != 0 || fileHandle != 0) throw new IOException("recognition already active");
            if (modelHandle == 0) throw new IOException("models are not loaded");
            long created;
            try {
                created = nativeFileCreate(modelHandle, lang, beam);
            } catch (IllegalArgumentException badLanguageOrModel) {
                throw new IOException(String.valueOf(badLanguageOrModel.getMessage()));
            }
            if (created == 0) throw new IOException("tinyasr file session could not start");
            fileHandle = created;
            return created;
        });
        return new FileSession(handle);
    }

    private void requireNoRecognition() throws IOException {
        if (sessionHandle != 0 || fileHandle != 0) throw new IOException("recognition already active");
        if (closed) throw new IOException("engine is closed");
    }

    private String feedSession(long handle, short[] pcm, int offset, int length) throws IOException {
        return call(() -> {
            if (handle == 0 || handle != sessionHandle) throw new IOException("session is closed");
            byte[] bytes = nativeSessionFeedPcm16(handle, pcm, offset, length);
            return decode(bytes);
        });
    }

    private String finishSession(long handle) throws IOException {
        return call(() -> {
            if (handle == 0 || handle != sessionHandle) throw new IOException("session is closed");
            byte[] bytes = nativeSessionFinish(handle);
            return decode(bytes);
        });
    }

    private void closeSession(long handle) {
        if (closed) return;
        try {
            call(() -> {
                if (handle != 0 && handle == sessionHandle) {
                    nativeSessionFree(handle);
                    sessionHandle = 0;
                }
                return null;
            });
        } catch (IOException ignored) {
            // The owning executor closed first; freeModels already released native handles.
        }
    }

    private void pushFile(long handle, short[] pcm, int offset, int length) throws IOException {
        call(() -> {
            if (handle == 0 || handle != fileHandle) throw new IOException("file session is closed");
            nativeFilePushPcm16(handle, pcm, offset, length);
            return null;
        });
    }

    private void finishFile(long handle) throws IOException {
        call(() -> {
            if (handle == 0 || handle != fileHandle) throw new IOException("file session is closed");
            nativeFileFinish(handle);
            return null;
        });
    }

    private String nextFile(long handle) throws IOException {
        return call(() -> {
            if (handle == 0 || handle != fileHandle) throw new IOException("file session is closed");
            byte[] bytes = nativeFileNext(handle);
            return bytes == null ? null : decode(bytes);
        });
    }

    private void closeFile(long handle) {
        if (closed) return;
        try {
            call(() -> {
                if (handle != 0 && handle == fileHandle) {
                    nativeFileFree(handle);
                    fileHandle = 0;
                }
                return null;
            });
        } catch (IOException ignored) {
            // The owning executor closed first; freeModels already released native handles.
        }
    }

    private static String decode(byte[] utf8) {
        return utf8 == null ? "" : new String(utf8, StandardCharsets.UTF_8);
    }

    private <T> T call(Callable<T> task) throws IOException {
        if (closed) throw new IOException("engine is closed");
        try {
            Future<T> future = owner.submit(task);
            T value = future.get();
            lastError = "";
            return value;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            lastError = "interrupted";
            throw new IOException("interrupted", interrupted);
        } catch (RejectedExecutionException rejected) {
            lastError = "closed";
            throw new IOException("engine is closed", rejected);
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            lastError = cause == null ? "native failure" : String.valueOf(cause.getMessage());
            if (cause instanceof IOException) throw (IOException) cause;
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new IOException(lastError, cause);
        }
    }

    /** Close the executor. Call {@link #freeModels()} before this when possible. */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        owner.shutdown();
    }

    /** A live streaming recognition session. Closed with {@link #close()} or via its engine. */
    final class Session implements AutoCloseable {
        private final long handle;
        private volatile boolean sessionClosed;

        private Session(long handle) {
            this.handle = handle;
        }

        /** Feed signed 16-bit mono PCM at 16 kHz and return the JSON event array. */
        String feed(short[] pcm, int offset, int length) throws IOException {
            if (sessionClosed) throw new IOException("session is closed");
            return feedSession(handle, pcm, offset, length);
        }

        /** Flush the open utterance and return the final JSON event array. */
        String finish() throws IOException {
            if (sessionClosed) throw new IOException("session is closed");
            return finishSession(handle);
        }

        @Override
        public void close() {
            if (sessionClosed) return;
            sessionClosed = true;
            closeSession(handle);
        }
    }

    /** A file-mode transcription session used when live pushes fall behind. */
    final class FileSession implements AutoCloseable {
        private final long handle;
        private volatile boolean sessionClosed;

        private FileSession(long handle) {
            this.handle = handle;
        }

        /** Feed a buffered PCM16 chunk; results are read with {@link #next()}. */
        void push(short[] pcm, int offset, int length) throws IOException {
            if (sessionClosed) throw new IOException("file session is closed");
            pushFile(handle, pcm, offset, length);
        }

        /** Finish the recording after all audio has been pushed. */
        void finish() throws IOException {
            if (sessionClosed) throw new IOException("file session is closed");
            finishFile(handle);
        }

        /** Return the next JSON word array, or null when no more pieces are ready. */
        String next() throws IOException {
            if (sessionClosed) throw new IOException("file session is closed");
            return nextFile(handle);
        }

        @Override
        public void close() {
            if (sessionClosed) return;
            sessionClosed = true;
            closeFile(handle);
        }
    }
}
