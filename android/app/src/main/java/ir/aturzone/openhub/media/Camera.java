package ir.aturzone.openhub.media;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.hardware.display.DisplayManager;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Size;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import ir.aturzone.openhub.bridge.Failures;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Requests;
import ir.aturzone.openhub.bridge.Router;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Shows the picture of the camera at a place that Blood gives, and reports the text of each code in it. There is a camera,
 * a view and a thread only while a CAMERA_SCAN request is open, the app is in front and the user allowed it. A picture
 * lives in memory until the next one, and neither a picture nor a text is ever written anywhere.
 */
public final class Camera implements Router.Worker {
    private static final int CODE = 80;
    /** Between the starts of two searches. The preview is not slowed by it. */
    private static final long PAUSE_MS = 120;

    private final Activity activity;
    /** Main thread only. */
    private Scan open;

    public Camera(Activity activity) {
        this.activity = activity;
    }

    @Override public boolean start(Message message, Requests.Request request) {
        if (message.op != Ops.CAMERA_SCAN) return false;
        boolean ask;
        try {
            ask = ScanCodec.flag(message.payload);
        } catch (IllegalArgumentException e) {
            request.fail(Failures.BAD_REQUEST);
            return true;
        }
        Scan scan = new Scan(request);
        // Set here, so that a place that follows at once is not lost.
        request.onInput(scan::input);
        activity.runOnUiThread(() -> begin(scan, ask));
        return true;
    }

    private void begin(Scan scan, boolean ask) {
        if (scan.request.cancelled() || activity.isDestroyed()) {
            scan.request.fail(Failures.CANCELLED);
            return;
        }
        if (open != null) {
            scan.request.fail(Failures.UNAVAILABLE);
            return;
        }
        open = scan;
        scan.request.onCancel(() -> activity.runOnUiThread(() -> scan.end(Failures.CANCELLED)));
        if (!activity.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            scan.end(Failures.MISSING);
        } else if (activity.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            scan.allowed();
        } else if (!ask) {
            scan.end(Failures.DENIED);
        } else {
            scan.asking = true;
            scan.request.progress(Ops.CAMERA_STATE, ScanCodec.state(ScanCodec.ASKING));
            activity.requestPermissions(new String[] {Manifest.permission.CAMERA}, CODE);
        }
    }

    /** The answer of the user to the question of the system. Main thread only. */
    public void permission(int code, int[] results) {
        if (code != CODE || open == null || !open.asking) return;
        open.asking = false;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            open.allowed();
        } else if (results.length == 0 || activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            open.end(Failures.DENIED);
        } else {
            // The system may not ask again.
            open.end(Failures.BLOCKED);
        }
    }

    /** The app is no longer in front. The question of the system also covers it, and then nothing runs yet. */
    public void pause() {
        if (open != null && !open.asking) open.end(Failures.CANCELLED);
    }

    /** One request from its start to its end. Everything is on the main thread unless it says otherwise. */
    private final class Scan implements TextureView.SurfaceTextureListener, DisplayManager.DisplayListener {
        final Requests.Request request;
        boolean asking;
        private boolean allowed;
        private boolean ended;
        private boolean shown;
        private int[] place = new int[5];
        private boolean light;
        private TextureView view;
        private Eye eye;

        Scan(Requests.Request request) {
            this.request = request;
        }

        /** On the thread of Blood. */
        void input(Message message) {
            try {
                if (message.op == Ops.CAMERA_PLACE) {
                    int[] next = ScanCodec.place(message.payload);
                    activity.runOnUiThread(() -> put(next));
                } else if (message.op == Ops.CAMERA_TORCH) {
                    boolean on = ScanCodec.flag(message.payload);
                    activity.runOnUiThread(() -> {
                        light = on;
                        if (eye != null) eye.light(on);
                    });
                }
            } catch (IllegalArgumentException e) {
                activity.runOnUiThread(() -> end(Failures.BAD_REQUEST));
            }
        }

        void allowed() {
            allowed = true;
            show();
        }

        private void put(int[] next) {
            place = next;
            show();
        }

        /** There is a view as soon as it is both allowed and known where. */
        private void show() {
            if (ended || !allowed) return;
            float unit = activity.getResources().getDisplayMetrics().density / 16;
            int width = Math.round(place[2] * unit);
            int height = Math.round(place[3] * unit);
            if (width <= 0 || height <= 0) {
                if (view != null) view.setVisibility(View.INVISIBLE);
                return;
            }
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(width, height, Gravity.LEFT | Gravity.TOP);
            at.leftMargin = Math.round(place[0] * unit);
            at.topMargin = Math.round(place[1] * unit);
            float corner = place[4] * unit;
            boolean fresh = view == null;
            if (fresh) {
                view = new TextureView(activity);
                // Blood says what is on the screen. The view takes no touch, so each one goes on to Blood.
                view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                // Nothing is there until the first picture.
                view.setOpaque(false);
                view.setClipToOutline(true);
                view.setSurfaceTextureListener(this);
                activity.getSystemService(DisplayManager.class).registerDisplayListener(this, new Handler(Looper.getMainLooper()));
            }
            view.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View target, Outline outline) {
                    outline.setRoundRect(0, 0, target.getWidth(), target.getHeight(), corner);
                }
            });
            if (fresh) {
                activity.addContentView(view, at);
            } else {
                view.setLayoutParams(at);
                view.setVisibility(View.VISIBLE);
                fit();
            }
        }

        private void fit() {
            if (eye == null || view == null || view.getWidth() == 0 || view.getHeight() == 0) return;
            int display = activity.getWindowManager().getDefaultDisplay().getRotation() * 90;
            PreviewFit fit = new PreviewFit(view.getWidth(), view.getHeight(), eye.size.getWidth(), eye.size.getHeight(), eye.sensor, display);
            Matrix matrix = new Matrix();
            float x = view.getWidth() / 2f;
            float y = view.getHeight() / 2f;
            matrix.setScale(fit.scaleX, fit.scaleY, x, y);
            matrix.postRotate(fit.degrees, x, y);
            view.setTransform(matrix);
            eye.seen = fit.seen;
        }

        @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
            if (ended || eye != null) return;
            Eye next = null;
            int failure = Failures.UNAVAILABLE;
            try {
                next = eye(this, texture);
                if (next == null) failure = Failures.MISSING;
            } catch (CameraAccessException | RuntimeException e) {
                // The camera is taken, switched off by a rule of the phone, or broken.
                next = null;
            }
            if (next == null) {
                int why = failure;
                // Not here: the view is being drawn.
                view.post(() -> end(why));
                return;
            }
            eye = next;
            fit();
            eye.open(light);
        }

        @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) {
            if (eye == null) return;
            // The view has just set its own size.
            texture.setDefaultBufferSize(eye.size.getWidth(), eye.size.getHeight());
            fit();
        }

        /** The camera may still be writing. {@link Eye#close} releases it afterwards. */
        @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
            return eye == null;
        }

        @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {
            if (shown || ended || eye == null) return;
            shown = true;
            request.progress(Ops.CAMERA_STATE, ScanCodec.state(eye.hasLight ? ScanCodec.LIVE_WITH_LIGHT : ScanCodec.LIVE));
        }

        /** Half a turn changes no size, so only this tells of it. */
        @Override public void onDisplayChanged(int display) {
            fit();
        }

        @Override public void onDisplayAdded(int display) {}

        @Override public void onDisplayRemoved(int display) {}

        /** Lets go of everything. Later calls do nothing. */
        void end(int failure) {
            if (ended) return;
            ended = true;
            if (open == this) open = null;
            if (view != null) {
                activity.getSystemService(DisplayManager.class).unregisterDisplayListener(this);
                if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
                view = null;
            }
            // After the view, which no longer draws the pictures now.
            if (eye != null) eye.close();
            request.fail(failure);
        }
    }

    /** The camera that looks away from the user, or one that is plugged in. Null when there is none. */
    private Eye eye(Scan scan, SurfaceTexture texture) throws CameraAccessException {
        CameraManager manager = activity.getSystemService(CameraManager.class);
        String found = null;
        CameraCharacteristics about = null;
        for (String id : manager.getCameraIdList()) {
            CameraCharacteristics each = manager.getCameraCharacteristics(id);
            Integer facing = each.get(CameraCharacteristics.LENS_FACING);
            int[] abilities = each.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
            if (facing == null || facing == CameraMetadata.LENS_FACING_FRONT || !has(abilities,
                    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE)) continue;
            boolean back = facing == CameraMetadata.LENS_FACING_BACK;
            if (found == null || back) {
                found = id;
                about = each;
            }
            if (back) break;
        }
        if (found == null) return null;
        StreamConfigurationMap map = about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        if (map == null) return null;
        // One size for both, so that what is searched is what is seen.
        List<Size> sizes = new ArrayList<>(Arrays.asList(map.getOutputSizes(ImageFormat.YUV_420_888)));
        sizes.retainAll(Arrays.asList(map.getOutputSizes(SurfaceTexture.class)));
        int[][] numbers = new int[sizes.size()][];
        for (int i = 0; i < numbers.length; i++) numbers[i] = new int[] {sizes.get(i).getWidth(), sizes.get(i).getHeight()};
        int best = PreviewFit.best(numbers);
        if (best < 0) return null;
        Integer sensor = about.get(CameraCharacteristics.SENSOR_ORIENTATION);
        boolean light = Boolean.TRUE.equals(about.get(CameraCharacteristics.FLASH_INFO_AVAILABLE));
        int[] focus = about.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
        return new Eye(scan, manager, found, texture, sizes.get(best), sensor == null ? 0 : sensor, light,
                has(focus, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE));
    }

    private static boolean has(int[] all, int wanted) {
        if (all != null) for (int each : all) if (each == wanted) return true;
        return false;
    }

    /** The camera itself. It lives on a thread of its own, on which also the search runs. */
    private final class Eye extends CameraDevice.StateCallback {
        final Size size;
        final int sensor;
        final boolean hasLight;
        /** The part of a picture that is on the screen. Set by the main thread. */
        volatile int[] seen;

        private final Scan scan;
        private final CameraManager manager;
        private final String id;
        private final boolean focuses;
        private final SurfaceTexture texture;
        private final HandlerThread thread = new HandlerThread("camera");
        private Handler handler;
        /** Set by the main thread; read everywhere. */
        private volatile boolean closed;

        // Only on `thread` from here on.
        private boolean opening;
        private boolean released;
        private boolean lit;
        private Surface preview;
        private ImageReader reader;
        private CameraDevice device;
        private CameraCaptureSession session;
        private CaptureRequest.Builder builder;
        private final QrReader codes = new QrReader();
        private final Luma luma = new Luma();
        private long next;
        private int turn;
        private String last;

        Eye(Scan scan, CameraManager manager, String id, SurfaceTexture texture, Size size, int sensor, boolean hasLight, boolean focuses) {
            this.scan = scan;
            this.manager = manager;
            this.id = id;
            this.texture = texture;
            this.size = size;
            this.sensor = sensor;
            this.hasLight = hasLight;
            this.focuses = focuses;
        }

        void open(boolean light) {
            texture.setDefaultBufferSize(size.getWidth(), size.getHeight());
            thread.start();
            handler = new Handler(thread.getLooper());
            handler.post(() -> begin(light));
        }

        void light(boolean on) {
            handler.post(() -> {
                lit = on;
                repeat();
            });
        }

        /** Ends everything on its own thread, and the thread after the last call of the camera. */
        void close() {
            closed = true;
            // While it is opening, its first call finds that it is no longer wanted.
            handler.post(() -> {
                if (!opening) release();
            });
        }

        private void fail() {
            if (!closed) activity.runOnUiThread(() -> scan.end(Failures.UNAVAILABLE));
        }

        private void begin(boolean light) {
            if (closed) return;
            lit = light;
            preview = new Surface(texture);
            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 2);
            reader.setOnImageAvailableListener(this::look, handler);
            opening = true;
            try {
                manager.openCamera(id, executor(), this);
            } catch (CameraAccessException | RuntimeException e) {
                opening = false;
                fail();
            }
        }

        private Executor executor() {
            return handler::post;
        }

        @Override public void onOpened(CameraDevice camera) {
            opening = false;
            device = camera;
            if (closed) {
                release();
                return;
            }
            try {
                List<OutputConfiguration> outputs = Arrays.asList(new OutputConfiguration(preview), new OutputConfiguration(reader.getSurface()));
                camera.createCaptureSession(new SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs, executor(),
                        new CameraCaptureSession.StateCallback() {
                            @Override public void onConfigured(CameraCaptureSession made) {
                                if (closed) return;
                                session = made;
                                start();
                            }

                            @Override public void onConfigureFailed(CameraCaptureSession made) {
                                fail();
                            }
                        }));
            } catch (CameraAccessException | RuntimeException e) {
                fail();
            }
        }

        @Override public void onDisconnected(CameraDevice camera) {
            lost(camera);
        }

        @Override public void onError(CameraDevice camera, int error) {
            lost(camera);
        }

        private void lost(CameraDevice camera) {
            opening = false;
            device = camera;
            if (closed) release();
            else fail();
        }

        @Override public void onClosed(CameraDevice camera) {
            thread.quitSafely();
        }

        private void start() {
            try {
                builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                builder.addTarget(preview);
                builder.addTarget(reader.getSurface());
                if (focuses) builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                repeat();
            } catch (CameraAccessException | RuntimeException e) {
                fail();
            }
        }

        private void repeat() {
            if (closed || session == null || builder == null) return;
            if (hasLight) builder.set(CaptureRequest.FLASH_MODE, lit ? CameraMetadata.FLASH_MODE_TORCH : CameraMetadata.FLASH_MODE_OFF);
            try {
                session.setRepeatingRequest(builder.build(), null, null);
            } catch (CameraAccessException | RuntimeException e) {
                fail();
            }
        }

        private void look(ImageReader from) {
            if (closed) return;
            try (Image image = from.acquireLatestImage()) {
                int[] part = seen;
                long now = SystemClock.elapsedRealtime();
                if (image == null || part == null || now < next) return;
                next = now + PAUSE_MS;
                Image.Plane plane = image.getPlanes()[0];
                byte[] grey = luma.copy(plane.getBuffer(), plane.getRowStride(), plane.getPixelStride(), part[0], part[1], part[2], part[3]);
                if (grey != null) search(grey, part[2], part[3]);
            } catch (IllegalStateException e) {
                // The camera took the picture back. The next one comes.
            }
        }

        /** The quick look each time, and one of the others in turn. */
        private void search(byte[] grey, int width, int height) {
            String text = codes.read(grey, width, height, 0);
            if (text == null) {
                turn = (turn + 1) % 4;
                text = codes.read(grey, width, height, turn % 2 == 0 ? 1 : turn == 1 ? 2 : 3);
            }
            // The same code is there in many pictures, and it is told once.
            if (text == null || text.equals(last) || closed) return;
            last = text;
            scan.request.progress(Ops.CAMERA_TEXT, ScanCodec.text(text));
        }

        private void release() {
            if (released) return;
            released = true;
            last = null;
            luma.forget();
            codes.forget();
            session = null;
            CameraDevice camera = device;
            device = null;
            if (camera != null) camera.close();
            if (reader != null) reader.close();
            if (preview != null) preview.release();
            texture.release();
            // Otherwise `onClosed` is the last call.
            if (camera == null) thread.quitSafely();
        }
    }
}
