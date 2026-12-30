package ir.aturzone.dshremote;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.TextView;

/**
 * Scans the QR code of DSH Settings → Remote connection. Finishes with the scanned text once it contains an
 * address that DSH Remote can open; other codes are named as wrong and scanning continues.
 */
public final class ScanActivity extends Activity
        implements ScanCamera.Listener, SurfaceHolder.Callback, DisplayManager.DisplayListener {
    static final String EXTRA_TEXT = "text";

    private static final int REQUEST_CAMERA = 201;
    private static final int WRONG_CODE_MS = 2500;
    /** Shows the accepted state for a moment before the scanner closes. */
    private static final int ACCEPTED_MS = 180;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable clearProblem = this::showHint;

    private FrameLayout root;
    private SurfaceView preview;
    private ScanFrame frame;
    private View controls;
    private View windowSpace;
    private ImageButton torchButton;
    private TextView message;
    private View panel;
    private TextView panelText;
    private Button panelAction;

    private ScanCamera camera;
    private boolean surfaceReady;
    private boolean started;
    private boolean asked;
    private boolean torchOn;
    private boolean done;
    private int previewWidth;
    private int previewHeight;
    private int lastRotation;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        MainActivity.drawBehindBars(this);
        setContentView(R.layout.activity_scan);
        root = findViewById(R.id.scan_root);
        preview = findViewById(R.id.scan_preview);
        frame = findViewById(R.id.scan_frame);
        controls = findViewById(R.id.scan_controls);
        windowSpace = findViewById(R.id.scan_window);
        torchButton = findViewById(R.id.scan_torch);
        message = findViewById(R.id.scan_message);
        panel = findViewById(R.id.scan_panel);
        panelText = findViewById(R.id.scan_panel_text);
        panelAction = findViewById(R.id.scan_panel_action);
        asked = state != null;

        root.setOnApplyWindowInsetsListener((view, insets) -> {
            MainActivity.padForBars(controls, insets);
            return insets;
        });
        root.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> layoutPreview());
        controls.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> placeFrame());
        findViewById(R.id.scan_close).setOnClickListener(view -> finish());
        torchButton.setOnClickListener(view -> toggleTorch());

        camera = new ScanCamera(this);
        preview.getHolder().addCallback(this);
        getSystemService(DisplayManager.class).registerDisplayListener(this, handler);
    }

    @Override
    protected void onStart() {
        super.onStart();
        AppLock.of(this).started();
    }

    @Override
    protected void onStop() {
        AppLock.of(this).stopped(isChangingConfigurations());
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        started = true;
        if (allowed()) {
            panel.setVisibility(View.GONE);
            startCamera();
        } else if (!asked) {
            asked = true;
            requestPermissions(new String[] {Manifest.permission.CAMERA}, REQUEST_CAMERA);
        } else {
            showPermissionPanel();
        }
    }

    @Override
    protected void onPause() {
        started = false;
        stopCamera();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        getSystemService(DisplayManager.class).unregisterDisplayListener(this);
        camera.destroy();
        super.onDestroy();
    }

    // Permission

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void showPermissionPanel() {
        // Android stops showing its prompt after a second refusal; then only the settings page helps.
        boolean canAsk = shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
        showPanel(R.string.scan_permission, canAsk ? R.string.scan_allow : R.string.scan_settings, view -> {
            if (canAsk) {
                requestPermissions(new String[] {Manifest.permission.CAMERA}, REQUEST_CAMERA);
            } else {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null)));
            }
        });
    }

    private void showPanel(int text, int action, View.OnClickListener onAction) {
        panelText.setText(text);
        panelAction.setText(action);
        panelAction.setOnClickListener(onAction);
        panel.setVisibility(View.VISIBLE);
        torchButton.setVisibility(View.INVISIBLE);
    }

    // Camera

    private void startCamera() {
        if (!started || !surfaceReady || done || !allowed()) return;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        lastRotation = displayRotation();
        camera.start(preview.getHolder(), lastRotation);
    }

    private void stopCamera() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        camera.stop();
        setTorchState(false);
    }

    private int displayRotation() {
        switch (getWindowManager().getDefaultDisplay().getRotation()) {
            case Surface.ROTATION_90:
                return 90;
            case Surface.ROTATION_180:
                return 180;
            case Surface.ROTATION_270:
                return 270;
            default:
                return 0;
        }
    }

    private void toggleTorch() {
        setTorchState(!torchOn);
        camera.setTorch(torchOn);
    }

    private void setTorchState(boolean on) {
        torchOn = on;
        torchButton.setActivated(on);
        torchButton.setContentDescription(getString(on ? R.string.scan_torch_off : R.string.scan_torch_on));
    }

    @Override
    public void onPreview(int width, int height, boolean hasTorch) {
        previewWidth = width;
        previewHeight = height;
        torchButton.setVisibility(hasTorch ? View.VISIBLE : View.INVISIBLE);
        panel.setVisibility(View.GONE);
        layoutPreview();
    }

    @Override
    public void onUnavailable() {
        if (!started) return;
        showPanel(R.string.scan_unavailable, R.string.scan_retry, view -> {
            panel.setVisibility(View.GONE);
            startCamera();
        });
    }

    @Override
    public void onCode(String text) {
        if (done || !started) return;
        if (!ServerAddress.isScannable(text)) {
            if (!message.isActivated()) message.announceForAccessibility(getString(R.string.scan_wrong));
            message.setText(R.string.scan_wrong);
            message.setActivated(true);
            frame.setCornerColor(getColor(R.color.error));
            handler.removeCallbacks(clearProblem);
            handler.postDelayed(clearProblem, WRONG_CODE_MS);
            return;
        }
        done = true;
        handler.removeCallbacks(clearProblem);
        showHint();
        frame.setCornerColor(getColor(R.color.success));
        frame.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_TEXT, text));
        handler.postDelayed(this::finish, ACCEPTED_MS);
    }

    private void showHint() {
        message.setText(R.string.scan_hint);
        message.setActivated(false);
        frame.setCornerColor(getColor(R.color.text_primary));
    }

    // Layout

    /** Fill the screen with the preview and cut off what does not fit. */
    private void layoutPreview() {
        int width = root.getWidth();
        int height = root.getHeight();
        if (previewWidth == 0 || width == 0 || height == 0) return;
        float scale = Math.max((float) width / previewWidth, (float) height / previewHeight);
        int w = Math.round(previewWidth * scale);
        int h = Math.round(previewHeight * scale);
        ViewGroup.LayoutParams old = preview.getLayoutParams();
        if (old.width == w && old.height == h) return;
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(w, h);
        params.leftMargin = (width - w) / 2;
        params.topMargin = (height - h) / 2;
        // A layout pass may be running, which would drop this request.
        preview.post(() -> preview.setLayoutParams(params));
    }

    private void placeFrame() {
        int[] outer = new int[2];
        int[] inner = new int[2];
        frame.getLocationInWindow(outer);
        windowSpace.getLocationInWindow(inner);
        float density = getResources().getDisplayMetrics().density;
        float side = Math.min(Math.min(windowSpace.getWidth(), windowSpace.getHeight()), 300 * density);
        frame.setSquare(inner[0] - outer[0] + (windowSpace.getWidth() - side) / 2,
                inner[1] - outer[1] + (windowSpace.getHeight() - side) / 2, side);
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        surfaceReady = true;
        startCamera();
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {}

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        surfaceReady = false;
        camera.stop();
    }

    @Override
    public void onDisplayAdded(int displayId) {}

    @Override
    public void onDisplayRemoved(int displayId) {}

    @Override
    public void onDisplayChanged(int displayId) {
        // Turning the phone by 180 degrees changes no configuration, so this is the only signal.
        int rotation = displayRotation();
        if (rotation == lastRotation) return;
        lastRotation = rotation;
        camera.setDisplayRotation(rotation);
    }
}
