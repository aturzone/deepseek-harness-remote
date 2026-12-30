package ir.aturzone.openhub;

import android.app.Activity;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import ir.aturzone.openhub.bridge.Bridge;
import ir.aturzone.openhub.bridge.Frame;
import ir.aturzone.openhub.bridge.Ops;
import org.bloodlang.ui.BloodView;

/**
 * Hosts the view that Blood draws, and reports the system appearance to it. The report is a fact, not
 * a choice: Blood decides whether to follow it, and answers with the bar icons that fit what it draws.
 */
public final class HubActivity extends Activity implements Bridge.Receiver {
    static {
        System.loadLibrary("openhub");
    }

    private BloodView view;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        drawBehindBars();
        view = new BloodView(this);
        view.setId(R.id.hub_view); // Stable, so Android restores Blood's snapshot.
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            // The view takes events only from here on.
            @Override public void onViewAttachedToWindow(View attached) {
                reportTheme();
            }

            @Override public void onViewDetachedFromWindow(View detached) {}
        });
        Bridge.attach(this);
        setContentView(view);
    }

    @Override protected void onDestroy() {
        Bridge.detach(this);
        super.onDestroy();
    }

    @Override public void onConfigurationChanged(Configuration next) {
        super.onConfigurationChanged(next);
        reportTheme();
    }

    @Override public boolean onFrame(Frame frame) {
        if (frame.op != Ops.SYSTEM_BARS || frame.payload.length != 1) return false;
        view.setDarkStatusBarIcons(frame.payload[0] == 1);
        return true;
    }

    private void reportTheme() {
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        byte dark = (byte) (night == Configuration.UI_MODE_NIGHT_YES ? 1 : 0);
        Bridge.send(view, new Frame(Ops.SYSTEM_THEME, 0, new byte[] {dark}));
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
