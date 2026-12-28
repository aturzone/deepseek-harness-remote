package ir.aturzone.dshremote;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Holds the web pages below or above the BloodView. A page that loads stays below: it is attached and
 * visible to WebView, so it can report its first paint, but BloodView covers it and gets all input.
 */
final class WebLayer extends FrameLayout {
    private static final int SHOW_MS = 180;
    private static final int HIDE_MS = 140;

    private boolean front;

    WebLayer(Context context) {
        super(context);
        setBackgroundColor(context.getColor(R.color.background));
        // Raising the layer must not cast a shadow over the screen edges.
        setOutlineProvider(null);
        setInputAllowed(false);
    }

    boolean isFront() {
        return front;
    }

    /** Fade the pages in above the BloodView, then run `shown` unless they were hidden again. */
    void show(Runnable shown) {
        if (front) {
            shown.run();
            return;
        }
        front = true;
        animate().cancel();
        setAlpha(0f);
        setTranslationZ(1f);
        setInputAllowed(true);
        animate().alpha(1f).setDuration(SHOW_MS).withEndAction(() -> {
            if (front) shown.run();
        });
    }

    /** Fade the pages out, then run `hidden` unless they were shown again. */
    void hide(Runnable hidden) {
        if (!front) {
            hidden.run();
            return;
        }
        front = false;
        setInputAllowed(false);
        animate().cancel();
        animate().alpha(0f).setDuration(HIDE_MS).withEndAction(() -> {
            if (front) return;
            setTranslationZ(0f);
            setAlpha(1f);
            hidden.run();
        });
    }

    private void setInputAllowed(boolean allowed) {
        setDescendantFocusability(allowed ? ViewGroup.FOCUS_AFTER_DESCENDANTS : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        setImportantForAccessibility(allowed
                ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (!allowed) clearFocus();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return front && super.dispatchTouchEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        return front && super.dispatchGenericMotionEvent(event);
    }
}
