package ir.aturzone.dshremote;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.view.WindowManager;

/** The {@link LockState} of this process, and what Android does for it. The app stores no secret of its own. */
final class AppLock {
    private static LockState state;

    private AppLock() {}

    static synchronized LockState of(Context context) {
        if (state == null) {
            state = new LockState(Store.parseBook(Store.savedBook(context)).lock, SystemClock::elapsedRealtime);
        }
        return state;
    }

    /**
     * The screen of Android that asks for the fingerprint, face, PIN, pattern or password of the phone. Null when
     * the phone has no screen lock. BiometricPrompt takes a PIN only from API 29 on.
     */
    @SuppressWarnings("deprecation")
    static Intent confirm(Context context, LockState.Question question) {
        int text = question == LockState.Question.TURN_ON ? R.string.lock_confirm_on
                : question == LockState.Question.TURN_OFF ? R.string.lock_confirm_off : R.string.lock_confirm_open;
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        return keyguard == null ? null
                : keyguard.createConfirmDeviceCredentialIntent(context.getString(R.string.app_name), context.getString(text));
    }

    /**
     * Keep the content out of the recent apps while the lock is on. Android takes that picture when the user
     * leaves, before the app can cover its content. Before API 33 only the flag that also refuses screenshots does it.
     */
    static void protectRecents(Activity activity, boolean on) {
        if (Build.VERSION.SDK_INT >= 33) {
            activity.setRecentsScreenshotEnabled(!on);
        } else {
            activity.getWindow().setFlags(on ? WindowManager.LayoutParams.FLAG_SECURE : 0,
                    WindowManager.LayoutParams.FLAG_SECURE);
        }
    }
}
