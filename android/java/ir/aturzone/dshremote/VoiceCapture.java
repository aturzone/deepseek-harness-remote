package ir.aturzone.dshremote;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;
import android.os.Process;
import java.util.Arrays;
import java.util.List;

/**
 * One mono 16 kHz PCM16 capture from {@code VOICE_RECOGNITION} in 40 ms reads.
 *
 * <p>Reports each 40 ms chunk to the listener, a 32-bar level snapshot, a single "no sound"
 * callback after two continuous seconds below peak 0.001, and a callback at the five minute cap.
 * {@link #start()} refuses to open a second capture when Android reports another active recording
 * configuration. All callbacks run on the capture thread; {@link #stop()} is safe from any thread
 * except a synchronous call from a listener callback, which only sets the stop flag.
 */
final class VoiceCapture {
    static final int SAMPLE_RATE = 16_000;
    static final int CHANNEL_MASK = AudioFormat.CHANNEL_IN_MONO;
    static final int ENCODING = AudioFormat.ENCODING_PCM_16BIT;
    static final int SAMPLE_BYTES = 2;
    static final int READ_MS = 40;
    static final int SAMPLES_PER_READ = SAMPLE_RATE * READ_MS / 1000;
    static final int LEVEL_BARS = VoiceEvents.LEVEL_BARS;
    static final long MAX_SAMPLES = 5L * 60L * SAMPLE_RATE;
    static final long SILENCE_SAMPLES = 2L * SAMPLE_RATE;
    static final float SILENCE_PEAK = 0.001f;

    interface Listener {
        /** A copy of one 40 ms PCM16 chunk, or the last shorter chunk at stop. */
        void onPcm(short[] pcm, int length);

        /** Exactly 32 level bytes, oldest to newest, each 0..255. */
        void onLevel(byte[] levels);

        /** The peak stayed under 0.001 for two continuous seconds. */
        void onSilence();

        /** The recording reached the five minute cap and stopped itself. */
        void onLimitReached();

        /** Audio capture failed with a short code ({@code audio}); no audio or text is included. */
        void onError(String code);
    }

    static final class CaptureException extends Exception {
        private static final long serialVersionUID = 1L;
        final String code;

        CaptureException(String code) {
            super(code);
            this.code = code;
        }
    }

    private final Context context;
    private final Listener listener;
    private final Object lock = new Object();

    private AudioRecord record;
    private Thread thread;
    private volatile boolean running;
    private volatile boolean paused;
    private volatile boolean stopping;
    private volatile long samplesCaptured;
    private volatile boolean released;
    private volatile boolean failedExternally;
    private boolean limitReached;
    private boolean error;
    private final int[] ring = new int[LEVEL_BARS];
    private int ringNext;
    private boolean silenceReported;
    private long silentSamples;

    VoiceCapture(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    boolean isRunning() {
        return running;
    }

    boolean isPaused() {
        return paused;
    }

    long samplesCaptured() {
        return samplesCaptured;
    }

    /**
     * Open and start the capture. Throws {@code busy} while any recording configuration is active,
     * {@code permission} without RECORD_AUDIO, or {@code audio} when AudioRecord cannot start.
     */
    void start() throws CaptureException {
        synchronized (lock) {
            if (running) throw new CaptureException("state");
            if (released) throw new CaptureException("state");
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                throw new CaptureException("permission");
            }
            if (hasActiveRecording(context)) throw new CaptureException("busy");
            AudioRecord created = createRecord();
            try {
                created.startRecording();
                if (created.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                    throw new CaptureException("audio");
                }
            } catch (RuntimeException failed) {
                releaseQuietly(created);
                throw new CaptureException("audio");
            } catch (CaptureException failed) {
                releaseQuietly(created);
                throw failed;
            }
            record = created;
            running = true;
            paused = false;
            stopping = false;
            failedExternally = false;
            limitReached = false;
            error = false;
            samplesCaptured = 0L;
            silentSamples = 0L;
            silenceReported = false;
            Arrays.fill(ring, 0);
            ringNext = 0;
            Thread capture = new Thread(this::captureLoop, "DshVoiceCapture");
            capture.setDaemon(true);
            thread = capture;
            capture.start();
        }
    }

    /** Pause feeding and stop AudioRecord until {@link #resume()}. */
    void pause() {
        AudioRecord active;
        synchronized (lock) {
            if (!running || paused || stopping) return;
            paused = true;
            active = record;
        }
        if (active != null) {
            try {
                active.stop();
            } catch (RuntimeException ignored) {
                // AudioRecord may already be stopped by an audio focus or device change.
            }
        }
    }

    /** Resume a paused capture; starts a new AudioRecord session. */
    void resume() {
        synchronized (lock) {
            if (!running || !paused || stopping || record == null) return;
            try {
                record.startRecording();
                if (record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                    throw new IllegalStateException("not recording");
                }
            } catch (RuntimeException failed) {
                failedExternally = true;
                stopping = true;
                paused = false;
                lock.notifyAll();
                return;
            }
            paused = false;
            lock.notifyAll();
        }
    }

    /** Stop the loop, release AudioRecord and wait for the capture thread to finish. */
    void stop() {
        Thread capture;
        AudioRecord active;
        synchronized (lock) {
            if (!running && record == null) return;
            stopping = true;
            paused = false;
            lock.notifyAll();
            capture = thread;
            active = record;
        }
        if (active != null) {
            try {
                active.stop();
            } catch (RuntimeException ignored) {
                // The recorder may already have stopped at the five minute cap.
            }
        }
        if (capture != null && capture != Thread.currentThread()) {
            try {
                capture.join(2000L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Release all native recorder resources; idempotent. */
    void release() {
        stop();
        synchronized (lock) {
            released = true;
            if (record != null && thread == null) {
                releaseQuietly(record);
                record = null;
            }
        }
    }

    private static boolean hasActiveRecording(Context context) {
        try {
            AudioManager manager = context.getSystemService(AudioManager.class);
            if (manager == null) return false;
            List<AudioRecordingConfiguration> active = manager.getActiveRecordingConfigurations();
            return active != null && !active.isEmpty();
        } catch (RuntimeException unavailable) {
            // Some devices restrict the list; AudioRecord.startRecording still reports busy.
            return false;
        }
    }

    private AudioRecord createRecord() throws CaptureException {
        int minBytes = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_MASK, ENCODING);
        if (minBytes <= 0) throw new CaptureException("audio");
        int readBytes = SAMPLES_PER_READ * SAMPLE_BYTES;
        int bufferBytes = Math.max(minBytes, readBytes * 4);
        AudioFormat format = new AudioFormat.Builder()
                .setEncoding(ENCODING)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(CHANNEL_MASK)
                .build();
        try {
            AudioRecord created = new AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferBytes)
                    .build();
            if (created.getState() != AudioRecord.STATE_INITIALIZED) {
                releaseQuietly(created);
                throw new CaptureException("audio");
            }
            return created;
        } catch (UnsupportedOperationException | IllegalArgumentException failed) {
            throw new CaptureException("audio");
        }
    }

    private void captureLoop() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
        } catch (RuntimeException ignored) {
            // Priority is an optimization; capture continues when the thread cannot raise it.
        }
        short[] chunk = new short[SAMPLES_PER_READ];
        boolean reachedLimit = false;
        boolean failed = false;
        try {
            while (true) {
                synchronized (lock) {
                    while (paused && !stopping) {
                        try {
                            lock.wait();
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            stopping = true;
                        }
                    }
                    if (stopping) {
                        failed = failedExternally;
                        break;
                    }
                }
                AudioRecord active = record;
                if (active == null) break;
                int count;
                try {
                    count = active.read(chunk, 0, SAMPLES_PER_READ);
                } catch (RuntimeException readFailed) {
                    count = AudioRecord.ERROR_INVALID_OPERATION;
                }
                if (count < 0) {
                    if (stopping || paused) continue;
                    failed = true;
                    break;
                }
                if (count == 0) continue;
                if (paused) continue;
                int remaining = (int) Math.min(Integer.MAX_VALUE, MAX_SAMPLES - samplesCaptured);
                if (remaining <= 0) {
                    reachedLimit = true;
                    break;
                }
                int length = Math.min(count, remaining);
                samplesCaptured += length;
                boolean blockSilent;
                short[] copy = Arrays.copyOf(chunk, length);
                long sumSquares = 0L;
                int peak = 0;
                for (int i = 0; i < length; i++) {
                    int sample = copy[i];
                    int magnitude = sample < 0 ? -sample : sample;
                    if (magnitude > peak) peak = magnitude;
                    sumSquares += (long) sample * (long) sample;
                }
                float peakAmplitude = peak / 32768.0f;
                blockSilent = !(peakAmplitude >= SILENCE_PEAK);
                if (blockSilent) {
                    silentSamples += length;
                    if (!silenceReported && silentSamples >= SILENCE_SAMPLES) {
                        silenceReported = true;
                        listener.onSilence();
                    }
                } else {
                    silentSamples = 0L;
                    silenceReported = false;
                }
                double rms = length > 0 ? Math.sqrt(sumSquares / (double) length) / 32768.0 : 0.0;
                int level = (int) Math.round(Math.min(1.0, rms * 5.0) * 255.0);
                if (level < 0) level = 0;
                if (level > 255) level = 255;
                ring[ringNext] = level;
                ringNext = (ringNext + 1) % LEVEL_BARS;
                byte[] bars = new byte[LEVEL_BARS];
                for (int i = 0; i < LEVEL_BARS; i++) {
                    int value = ring[(ringNext + i) % LEVEL_BARS];
                    bars[i] = (byte) (value & 0xff);
                }
                listener.onPcm(copy, length);
                listener.onLevel(bars);
                if (samplesCaptured >= MAX_SAMPLES) {
                    reachedLimit = true;
                    break;
                }
            }
        } catch (RuntimeException failedCapture) {
            failed = true;
        } finally {
            AudioRecord active;
            synchronized (lock) {
                active = record;
                record = null;
                running = false;
                paused = false;
                thread = null;
                limitReached = reachedLimit;
                error = failed;
                lock.notifyAll();
            }
            if (active != null) releaseQuietly(active);
        }
        if (reachedLimit) listener.onLimitReached();
        else if (failed) listener.onError("audio");
    }

    private static void releaseQuietly(AudioRecord recorder) {
        if (recorder == null) return;
        try {
            recorder.release();
        } catch (RuntimeException ignored) {
            // Releasing twice or after a failed build is harmless.
        }
    }
}
