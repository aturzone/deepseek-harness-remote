package ir.aturzone.dshremote;

import android.hardware.Camera;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;
import android.view.SurfaceHolder;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The back camera of the scanner. Uses the original camera API: it covers every device from Android 9 on
 * with one code path, and the preview needs no more than it offers. All camera calls and the decoding run on
 * one background thread; the listener is called on the main thread.
 */
final class ScanCamera {
    interface Listener {
        /** The preview runs. Its size is given for the upright screen. */
        void onPreview(int width, int height, boolean hasTorch);

        void onCode(String text);

        /** No camera, or another app uses it. */
        void onUnavailable();
    }

    private static final String TAG = "DshRemote";
    /** Enough detail for a DSH login link, and quick to decode. */
    private static final int TARGET_PIXELS = 1280 * 720;
    /** Pause between two decoded frames, which leaves time for drawing on slow phones. */
    private static final int FRAME_PAUSE_MS = 40;

    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("DshCamera");
    private final Handler worker;
    private final QrDecoder decoder = new QrDecoder();

    // Camera thread only.
    private Camera camera;
    private Camera.Size size;
    private boolean torch;
    private int sensorRotation;
    private int rotation;

    ScanCamera(Listener listener) {
        this.listener = listener;
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    /** Start the preview. `displayRotation` is in degrees. */
    void start(SurfaceHolder holder, int displayRotation) {
        worker.post(() -> open(holder, displayRotation));
    }

    /** The screen was turned while the preview runs. */
    void setDisplayRotation(int displayRotation) {
        worker.post(() -> {
            if (camera == null) return;
            // Some cameras accept a new orientation only while the preview is stopped.
            try {
                camera.stopPreview();
                applyRotation(displayRotation);
                run();
            } catch (RuntimeException failed) {
                fail(failed);
            }
        });
    }

    void setTorch(boolean on) {
        worker.post(() -> {
            if (camera == null || !torch) return;
            try {
                Camera.Parameters parameters = camera.getParameters();
                parameters.setFlashMode(on ? Camera.Parameters.FLASH_MODE_TORCH : Camera.Parameters.FLASH_MODE_OFF);
                camera.setParameters(parameters);
            } catch (RuntimeException refused) {
                Log.w(TAG, "The camera refused the torch", refused);
            }
        });
    }

    /** Release the camera before the preview surface goes away. */
    void stop() {
        CountDownLatch released = new CountDownLatch(1);
        worker.post(() -> {
            release();
            released.countDown();
        });
        try {
            if (!released.await(2, TimeUnit.SECONDS)) Log.w(TAG, "The camera is slow to close");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    void destroy() {
        worker.post(this::release);
        thread.quitSafely();
    }

    private void open(SurfaceHolder holder, int displayRotation) {
        release();
        try {
            int id = backCamera();
            if (id < 0) throw new IllegalStateException("No camera");
            Camera.CameraInfo info = new Camera.CameraInfo();
            Camera.getCameraInfo(id, info);
            sensorRotation = info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT
                    ? (360 - info.orientation) % 360 : info.orientation;
            camera = Camera.open(id);
            camera.setPreviewDisplay(holder);
            configure();
            applyRotation(displayRotation);
            for (int i = 0; i < 2; i++) camera.addCallbackBuffer(new byte[size.width * size.height * 3 / 2]);
            run();
        } catch (IOException | RuntimeException failed) {
            // Camera reports a missing, busy or blocked camera with unchecked exceptions.
            fail(failed);
        }
    }

    private static int backCamera() {
        Camera.CameraInfo info = new Camera.CameraInfo();
        int any = -1;
        for (int id = 0; id < Camera.getNumberOfCameras(); id++) {
            Camera.getCameraInfo(id, info);
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) return id;
            any = id;
        }
        return any;
    }

    private void configure() {
        Camera.Parameters parameters = camera.getParameters();
        size = null;
        for (Camera.Size each : parameters.getSupportedPreviewSizes()) {
            if (size == null || distance(each) < distance(size)) size = each;
        }
        parameters.setPreviewSize(size.width, size.height);
        List<String> focus = parameters.getSupportedFocusModes();
        if (focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
            parameters.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
        } else if (focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO)) {
            parameters.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
        }
        List<String> flash = parameters.getSupportedFlashModes();
        torch = flash != null && flash.contains(Camera.Parameters.FLASH_MODE_TORCH);
        camera.setParameters(parameters);
    }

    private static int distance(Camera.Size size) {
        return Math.abs(size.width * size.height - TARGET_PIXELS);
    }

    private void applyRotation(int displayRotation) {
        rotation = (sensorRotation - displayRotation + 360) % 360;
        camera.setDisplayOrientation(rotation);
    }

    private void run() {
        camera.setPreviewCallbackWithBuffer(this::onFrame);
        camera.startPreview();
        boolean turned = rotation % 180 != 0;
        int width = turned ? size.height : size.width;
        int height = turned ? size.width : size.height;
        boolean hasTorch = torch;
        main.post(() -> listener.onPreview(width, height, hasTorch));
    }

    private void onFrame(byte[] data, Camera source) {
        if (source != camera || data == null) return;
        String text = decoder.decode(data, size.width, size.height, rotation);
        if (text != null) main.post(() -> listener.onCode(text));
        worker.postDelayed(() -> {
            if (source == camera) source.addCallbackBuffer(data);
        }, FRAME_PAUSE_MS);
    }

    private void fail(Exception failed) {
        Log.w(TAG, "The camera could not be started", failed);
        release();
        main.post(listener::onUnavailable);
    }

    private void release() {
        if (camera == null) return;
        Camera closing = camera;
        camera = null;
        try {
            closing.setPreviewCallbackWithBuffer(null);
            closing.stopPreview();
        } catch (RuntimeException alreadyStopped) {
            Log.w(TAG, "The preview had stopped already", alreadyStopped);
        } finally {
            closing.release();
        }
    }
}
