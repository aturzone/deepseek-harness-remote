package ir.aturzone.dshremote;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

/**
 * Holds the web pages. It is the first child of the root and never changes its place: a page that loads is
 * attached and visible to WebView, so it can report its first paint, while the BloodView after it covers it
 * and gets all input.
 *
 * <p>BloodView draws through a SurfaceView. Its surface lies behind the window and shows through a hole
 * that Android works out in a layout pass, so neither the elevation nor the alpha of this layer can cover the
 * BloodView. The pages are in view when MainActivity hides the BloodView, and only then. This class decides
 * who gets input and reveals the pages; its alpha is decoration and never what makes them visible.
 */
final class WebLayer extends FrameLayout {
    private static final int REVEAL_MS = 180;
    /** Alpha of the pages on the first frame of the reveal. They are never drawn fully transparent. */
    private static final float REVEAL_FROM = 0.4f;
    private static final float REVEAL_RISE_DP = 8f;
    /** The easing of DSH: cubic-bezier(0.4, 0, 0.2, 1). */
    private static final PathInterpolator EASE = new PathInterpolator(0.4f, 0f, 0.2f, 1f);

    private final Runnable settle = this::settle;
    private boolean front;

    WebLayer(Context context) {
        super(context);
        setBackgroundColor(context.getColor(R.color.background));
        setInputAllowed(false);
    }

    boolean isFront() {
        return front;
    }

    /**
     * Give the pages the input, and reveal them where the system allows animations. The pages are opaque
     * enough to read from the first frame, and a timer ends the reveal if the animation never runs.
     */
    void show() {
        if (front) return;
        front = true;
        settle();
        setInputAllowed(true);
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        setAlpha(REVEAL_FROM);
        setTranslationY(REVEAL_RISE_DP * getResources().getDisplayMetrics().density);
        animate().alpha(1f).translationY(0f).setDuration(REVEAL_MS).setInterpolator(EASE).withEndAction(settle);
        postDelayed(settle, REVEAL_MS + 120);
    }

    /** Take the input away at once. Leaving has no animation, so the server list is there immediately. */
    void hide() {
        if (!front) return;
        front = false;
        settle();
        setInputAllowed(false);
    }

    /** Put the layer in its final state: opaque and in place. */
    private void settle() {
        removeCallbacks(settle);
        animate().cancel();
        setAlpha(1f);
        setTranslationY(0f);
    }

    @Override
    protected void onDetachedFromWindow() {
        settle();
        super.onDetachedFromWindow();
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
