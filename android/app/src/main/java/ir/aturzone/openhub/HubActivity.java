package ir.aturzone.openhub;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.os.PowerManager;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import ir.aturzone.openhub.bridge.Bridge;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Router;
import ir.aturzone.openhub.files.Images;
import ir.aturzone.openhub.files.Picker;
import ir.aturzone.openhub.files.Saver;
import ir.aturzone.openhub.media.Camera;
import ir.aturzone.openhub.net.Http;
import ir.aturzone.openhub.store.Db;
import ir.aturzone.openhub.surface.WidgetHost;
import ir.aturzone.openhub.vault.Vault;
import org.bloodlang.ui.BloodView;

/**
 * Hosts the view that Blood draws, and reports the system appearance to it. The report is a fact, not
 * a choice: Blood decides whether to follow it, and answers with the bar icons that fit what it draws.
 */
public final class HubActivity extends Activity implements Bridge.Receiver {
    static {
        System.loadLibrary("openhub");
    }

    /** Of a pressed place, in bytes. No widget holds a longer one. */
    private static final int MOST_PLACE = 2048;

    private BloodView view;
    private Picker picker;
    private Saver saver;
    private Camera camera;
    private Network network;
    private boolean powerRegistered;
    /** The place of a widget that was pressed, until the view can take it. */
    private byte[] pressed;
    /** A secret is on the screen, so a copy of it is one too. */
    private boolean secret;
    private final BroadcastReceiver powerReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            reportPowerSave();
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        drawBehindBars();
        view = new BloodView(this);
        view.setId(R.id.hub_view); // Stable, so Android restores Blood's snapshot.
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            // The view takes events only from here on.
            @Override public void onViewAttachedToWindow(View attached) {
                reportTheme();
                reportPowerSave(); // The first onResume comes before this, and its report is lost.
                reportPressed();
            }

            @Override public void onViewDetachedFromWindow(View detached) {}
        });
        picker = new Picker(this);
        saver = new Saver(this);
        camera = new Camera(this);
        network = new Network(this);
        Bridge.attach(this, view, Router.first(Db.get(this), Http.get(), Vault.get(), picker, saver, new Images(), new Links(this), camera));
        // A restored activity and one from the list of recent apps still have the intent of an old press.
        if (state == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) keepPressed(getIntent());
        setContentView(view);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        keepPressed(intent);
        if (view.isAttachedToWindow()) reportPressed();
    }

    /** Any app can start this activity, so this is only a wish to see something, and Blood checks it again. */
    private void keepPressed(Intent intent) {
        Uri place = intent.getData();
        if (place == null || !"openhub".equals(place.getScheme())) return;
        byte[] bytes = place.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (bytes.length <= MOST_PLACE) pressed = bytes;
    }

    private void reportPressed() {
        if (pressed != null && Bridge.send(new Message(Ops.WIDGET_OPEN, 0, pressed))) pressed = null;
    }

    @Override protected void onResume() {
        super.onResume();
        reportCovered(false);
        reportPowerSave();
        if (!powerRegistered) {
            IntentFilter filter = new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(powerReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(powerReceiver, filter);
            }
            powerRegistered = true;
        }
        network.watch();
    }

    @Override protected void onPause() {
        camera.pause();
        network.leave();
        if (powerRegistered) {
            unregisterReceiver(powerReceiver);
            powerRegistered = false;
        }
        reportCovered(true);
        super.onPause();
    }

    @Override protected void onDestroy() {
        Bridge.detach(this);
        // The word that something was saved can be lost with the view.
        if (isFinishing()) WidgetHost.refresh(this);
        super.onDestroy();
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        picker.result(code, result, data);
        saver.result(code, result, data);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        camera.permission(code, results);
    }

    private void reportCovered(boolean covered) {
        Bridge.send(new Message(Ops.SYSTEM_COVERED, 0, new byte[] {(byte) (covered ? 1 : 0)}));
    }

    private void reportPowerSave() {
        PowerManager power = (PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean on = power != null && power.isPowerSaveMode();
        Bridge.send(new Message(Ops.SYSTEM_POWER_SAVE, 0, new byte[] {(byte) (on ? 1 : 0)}));
    }

    @Override public void onConfigurationChanged(Configuration next) {
        super.onConfigurationChanged(next);
        reportTheme();
    }

    @Override public boolean onEvent(Message message) {
        if (message.op == Ops.SYSTEM_BARS && message.payload.length == 1) {
            view.setDarkStatusBarIcons(message.payload[0] == 1);
            return true;
        }
        if (message.op == Ops.SYSTEM_SECURE && message.payload.length == 1) {
            secret = message.payload[0] == 1;
            getWindow().setFlags(secret ? WindowManager.LayoutParams.FLAG_SECURE : 0, WindowManager.LayoutParams.FLAG_SECURE);
            return true;
        }
        if (message.op == Ops.SYSTEM_CLIPBOARD) {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                String text = new String(message.payload, java.nio.charset.StandardCharsets.UTF_8);
                ClipData clip = ClipData.newPlainText("", text);
                if (secret && Build.VERSION.SDK_INT >= 33) {
                    PersistableBundle extras = new PersistableBundle();
                    extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
                    clip.getDescription().setExtras(extras);
                }
                clipboard.setPrimaryClip(clip);
            }
            return true;
        }
        if (message.op == Ops.SYSTEM_HAPTIC && message.payload.length == 1) {
            int feedback = message.payload[0] == 0
                    ? HapticFeedbackConstants.KEYBOARD_TAP : HapticFeedbackConstants.LONG_PRESS;
            view.performHapticFeedback(feedback);
            return true;
        }
        if (message.op == Ops.WIDGET_CHANGED && message.payload.length == 0) {
            WidgetHost.refresh(this);
            return true;
        }
        return false;
    }

    private void reportTheme() {
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        byte dark = (byte) (night == Configuration.UI_MODE_NIGHT_YES ? 1 : 0);
        Bridge.send(new Message(Ops.SYSTEM_THEME, 0, new byte[] {dark}));
        int zone = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000 + 1440;
        Bridge.send(new Message(Ops.SYSTEM_ZONE, 0, new byte[] {(byte) zone, (byte) (zone >> 8), 0, 0}));
        String tag = getResources().getConfiguration().getLocales().get(0).toLanguageTag();
        Bridge.send(new Message(Ops.SYSTEM_LOCALE, 0,
                tag.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private void drawBehindBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }
}
