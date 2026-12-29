package ir.aturzone.dshremote;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Build;
import android.view.Display;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.bloodlang.ui.BloodView;

/**
 * The root of MainActivity. It holds the pages, a scrim and the one BloodView, in this order, which never
 * changes, and decides how much of the Blood surface lies over the page. docs/plans/VNEXT-PLAN.md A.3
 * explains the choice.
 *
 * <h2>Docks</h2>
 *
 * BloodView draws on a SurfaceView behind the window and shows through a hole at the place of the view. In
 * the mode {@link Mode#TRANSLATE} the view is never hidden: it is moved, the hole moves with it, and the page
 * shows wherever the view is not. W and H are the size of this view, D the panel width of
 * {@link Geometry#panelWidth}, which is {@code panel_width} of core/tokens.blood.
 *
 * <pre>
 * FULL    x = 0              Home, forms, connecting and failure screens
 * PARKED  x = -W             out of view; Blood keeps the left drawer drawn
 * LEFT    x = -(W - D)       the drawer, in the trailing D of the surface
 * RIGHT   x = +(W - D)       the quick panel, in the leading D of the surface
 * VOICE   y = H - inset - S  the dictation strip, in the top S of the surface; the page stays usable
 * </pre>
 *
 * The surface shows one content at a time, so it changes its content only out of view: a move from one open
 * dock to another first closes the surface, and the move from PARKED to RIGHT or VOICE starts beyond the
 * right or bottom edge.
 *
 * <h2>What Blood is told</h2>
 *
 * Before the surface comes into view, {@link Listener#onPrepare} names the dock and a sequence number. Blood
 * draws the content of that dock and answers with {@link #ready}; the surface starts to move then, or after
 * {@link #READY_TIMEOUT_MS}. {@link Listener#onSettled} reports each dock that is reached, also when the
 * user chose it by dragging or by tapping the scrim. A prepare is always followed by a settled, for that dock
 * or for another one; settled PARKED is the moment to draw the drawer again. Blood must not draw the content
 * of another dock on its own, because the surface may still be in view.
 *
 * <h2>Touch</h2>
 *
 * PARKED: the page has every touch, except a drag that starts in one of the two edge strips
 * ({@link EdgeGesture}); Android's Back gesture is kept off a band of each edge. LEFT and RIGHT: the
 * BloodView has the touches on the panel, because touches follow the moved view; this view has all others,
 * so the page gets none. A tap beside the panel closes it and a drag moves it. VOICE: the strip and the
 * page each have their own touches.
 *
 * <h2>Modes</h2>
 *
 * {@link Mode#ONTOP} keeps the surface over the whole window and above it: Blood draws and moves panel and
 * scrim itself on a surface that is transparent elsewhere, and this class only decides who gets the
 * touches. {@link Mode#SWAP} is the behavior of 0.0.2: every dock except PARKED is a full screen of Blood, and
 * PARKED hides the BloodView. Both report prepare and settled like TRANSLATE, without waiting for
 * {@link #ready}.
 *
 * <h2>Use in MainActivity</h2>
 *
 * <pre>
 * ShellDock.Mode mode = ShellDock.Mode.parse(Settings.get(this).overlayMode().value);
 * layer = new WebLayer(this);
 * blood = new BloodView(this, BloodView.Blending.SRGB, ShellDock.surfaceMode(mode));
 * dock = new ShellDock(this, mode, new ShellDock.Listener() {
 *     public void onPrepare(ShellDock.Dock to, int seq) { post(Contract.ON_DOCK, to.prepareText(seq)); }
 *     public void onSettled(ShellDock.Dock at) { post(Contract.ON_DOCK, at.settledText()); }
 * });
 * dock.attach(layer, blood);          // in place of the two root.addView calls
 * setContentView(dock);               // the insets listener that pads the layer moves to the dock unchanged
 *
 * onFrontChanged(web):   if (!web) dock.set(Dock.FULL, true); else if (dock.dock() == Dock.FULL) dock.set(Dock.PARKED, false);
 * OP_DOCK (a):           Dock to = Dock.parse(a); if (to != null) dock.set(to, true);
 * OP_DOCK_READY (id):    dock.ready((int) id);
 * Back:                  if (dock.isPanel()) { if (!blood.dispatchKeyEvent(event) &amp;&amp; released) dock.onBack(); return true; }
 * </pre>
 *
 * All methods belong to the main thread.
 */
final class ShellDock extends FrameLayout {
    /** How long the surface waits for {@link #ready} before it moves: two frames at 60 Hz. */
    static final int READY_TIMEOUT_MS = 32;
    /** Height of the dictation strip, {@code VOICE_STRIP_H} of core/voice.blood. */
    static final float VOICE_STRIP_DP = 148f;

    private static final float SCRIM_ALPHA = 0.5f;
    private static final float GRIP_WIDTH_DP = 4f;
    private static final float GRIP_HEIGHT_DP = 36f;
    private static final float GRIP_MARGIN_DP = 3f;
    /** White at 18%, the grip of the Blood sheets. */
    private static final int GRIP_COLOR = 0x2EFFFFFF;

    /** Where the Blood surface is. The names are the values of the request DOCK and the event ON_DOCK. */
    enum Dock {
        FULL("full"),
        PARKED("parked"),
        LEFT("left"),
        RIGHT("right"),
        VOICE("voice");

        final String wire;

        Dock(String wire) {
            this.wire = wire;
        }

        /** The dock with exactly this name, or null. */
        static Dock parse(String wire) {
            for (Dock dock : values()) {
                if (dock.wire.equals(wire)) return dock;
            }
            return null;
        }

        /** The text of the event ON_DOCK for {@link Listener#onPrepare}: {@code prepare:<dock>:<seq>}. */
        String prepareText(int seq) {
            return "prepare:" + wire + ":" + seq;
        }

        /** The text of the event ON_DOCK for {@link Listener#onSettled}: {@code settled:<dock>}. */
        String settledText() {
            return "settled:" + wire;
        }
    }

    /** How panels get over the page. The names are the values of Settings.overlayMode. */
    enum Mode {
        TRANSLATE("translate"),
        ONTOP("ontop"),
        SWAP("swap");

        final String wire;

        Mode(String wire) {
            this.wire = wire;
        }

        /** The mode with this name; TRANSLATE for any other text. */
        static Mode parse(String wire) {
            for (Mode mode : values()) {
                if (mode.wire.equals(wire)) return mode;
            }
            return TRANSLATE;
        }
    }

    interface Listener {
        /** The surface is about to show {@code dock}: draw its content, then call {@link #ready} with {@code seq}. */
        void onPrepare(Dock dock, int seq);

        /** The surface is at {@code dock} and at rest. */
        void onSettled(Dock dock);
    }

    /** Places and sizes in pixels. Uses no Android class; android/tests/DockSpringTest.java checks it. */
    static final class Geometry {
        static final float PANEL_DP = 320f;
        static final float PANEL_WIDE_DP = 360f;
        static final float PANEL_WIDE_FROM_DP = 600f;
        /** Strip of the page that stays in view beside an open panel. */
        static final float PANEL_PEEK_DP = 56f;

        private Geometry() {}

        /** Width of the drawer and of the quick panel in a window {@code window} dp wide. */
        static float panelWidthDp(float window) {
            float widest = window >= PANEL_WIDE_FROM_DP ? PANEL_WIDE_DP : PANEL_DP;
            return Math.max(Math.min(window - PANEL_PEEK_DP, widest), 0f);
        }

        static int panelWidth(int width, float density) {
            return density > 0f ? Math.round(panelWidthDp(width / density) * density) : 0;
        }

        /**
         * How much of the surface is in view at {@code dock}, along the axis on which that dock moves.
         *
         * @param voice height of the dictation strip plus the bottom inset
         */
        static int extent(Dock dock, int width, int height, int panel, int voice) {
            switch (dock) {
                case FULL:
                    return width;
                case LEFT:
                case RIGHT:
                    return panel;
                case VOICE:
                    return Math.min(height, voice);
                default:
                    return 0;
            }
        }

        /**
         * @param face the dock whose axis the surface is on; PARKED lies on the axis of LEFT
         * @param open how much of the surface is in view
         */
        static float translationX(Dock face, int width, float open) {
            switch (face) {
                case RIGHT:
                    return width - open;
                case VOICE:
                    return 0f;
                default:
                    return open - width;
            }
        }

        static float translationY(Dock face, int height, float open) {
            return face == Dock.VOICE ? height - open : 0f;
        }

        /** Black at half the share of the panel that is in view. Only panels dim the page. */
        static float scrimAlpha(Dock face, float open, int panel) {
            if ((face != Dock.LEFT && face != Dock.RIGHT) || panel <= 0) return 0f;
            return SCRIM_ALPHA * Math.max(0f, Math.min(1f, open / panel));
        }
    }

    private final Mode mode;
    private final Listener listener;
    private final float density;
    private final int maxFling;
    private final EdgeGesture gesture;
    private final DockSpring spring;
    private final Runnable readyTimeout = this::finishWait;
    private final Paint gripPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private WebLayer layer;
    private BloodView blood;
    private View scrim;

    /** The dock that was asked for last, by {@link #set} or by the finger. */
    private Dock target = Dock.FULL;
    /** The dock on whose axis the surface is: PARKED exactly while none of the surface is in view. */
    private Dock face = Dock.FULL;
    /** Pixels of the surface in view along the axis of {@link #face}. */
    private float open;
    /** The surface is at {@link #target} and that was reported. */
    private boolean settled = true;
    /** Whether the steps toward {@link #target} are animated. */
    private boolean animate;
    private float releaseVelocity;

    private int seq;
    /** The sequence number Blood has yet to answer, or 0. */
    private int waitingSeq;
    private Runnable afterReady;

    private int panel;
    private int leftInset;
    private int rightInset;
    private int bottomInset;
    private float voiceStripDp = VOICE_STRIP_DP;
    private CharSequence leftTitle;
    private CharSequence rightTitle;
    private CharSequence voiceTitle;
    private boolean edgeDrag = true;
    private boolean gripWanted = true;
    private boolean gripShown;
    private boolean pageBlocked;
    private List<Rect> bands = Collections.emptyList();

    // One touch
    private VelocityTracker tracker;
    private int pointerId;
    /** The panel that an edge touch opens. */
    private Dock dragDock = Dock.PARKED;
    private float dragOpen;
    /** Blood was asked to draw for an edge touch that has not become a drag. */
    private boolean edgePrepared;
    /** The rest of this touch reaches nobody. */
    private boolean swallow;
    /** ONTOP: the touch goes to the page, around the BloodView. */
    private boolean toPage;

    ShellDock(Context context, Mode mode, Listener listener) {
        super(context);
        this.mode = mode;
        this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        ViewConfiguration configuration = ViewConfiguration.get(context);
        maxFling = configuration.getScaledMaximumFlingVelocity();
        gesture = new EdgeGesture(density, configuration.getScaledTouchSlop());
        spring = new DockSpring(DockSpring.displayFrames(), new DockSpring.Listener() {
            @Override
            public void onMove(float position) {
                setOpen(position);
            }

            @Override
            public void onRest(float position) {
                arrived();
            }
        });
        gripPaint.setColor(GRIP_COLOR);
        setMotionEventSplittingEnabled(false);
    }

    /** The surface mode with which MainActivity must create the BloodView for {@code mode}. */
    static BloodView.SurfaceMode surfaceMode(Mode mode) {
        return mode == Mode.ONTOP ? BloodView.SurfaceMode.TRANSLUCENT : BloodView.SurfaceMode.OPAQUE;
    }

    /**
     * Add the two layers, once, before this view is attached to the window. The dock starts at FULL, where
     * Blood shows Home.
     */
    void attach(WebLayer pages, BloodView surface) {
        if (blood != null) throw new IllegalStateException("the dock already has its layers");
        layer = pages;
        blood = surface;
        scrim = new View(getContext());
        scrim.setBackgroundColor(0xFF000000);
        scrim.setAlpha(0f);
        scrim.setVisibility(INVISIBLE);
        scrim.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int match = ViewGroup.LayoutParams.MATCH_PARENT;
        // The pages first and the BloodView last, always: a page layer after the BloodView would cover its hole.
        addView(layer, new LayoutParams(match, match));
        addView(scrim, new LayoutParams(match, match));
        if (mode == Mode.ONTOP) {
            // The surface of a view that is already attached keeps its place behind the window.
            View canvas = blood.getChildAt(0);
            if (canvas instanceof SurfaceView) ((SurfaceView) canvas).setZOrderOnTop(true);
        }
        addView(blood, new LayoutParams(match, match));
    }

    /** Names that a screen reader announces when a panel opens. Without them nothing is announced. */
    void setPaneTitles(CharSequence left, CharSequence right, CharSequence voice) {
        leftTitle = left;
        rightTitle = right;
        voiceTitle = voice;
    }

    /** Height of the dictation strip in dp, when Blood draws another height than {@link #VOICE_STRIP_DP}. */
    void setVoiceStripDp(float dp) {
        voiceStripDp = Math.max(0f, dp);
        if (settled && face == Dock.VOICE) setOpen(extent(face));
    }

    /** Whether a drag from a side edge of a page opens a panel. On by default. */
    void setEdgeDragEnabled(boolean enabled) {
        edgeDrag = enabled;
        updateEdges();
    }

    /** Whether the bands that are kept from the Back gesture show a grip. On by default. */
    void setGripVisible(boolean visible) {
        gripWanted = visible;
        updateEdges();
    }

    /** The dock that the surface is at or on its way to. */
    Dock dock() {
        return target;
    }

    /** Whether a panel or the dictation strip lies over the page, or is on its way there. */
    boolean isPanel() {
        return target == Dock.LEFT || target == Dock.RIGHT || target == Dock.VOICE;
    }

    /**
     * Move the surface to {@code next}. It replaces a move that is under way, and a drag of the user.
     *
     * @param animated slide there; ignored when the system has animations off, and in the other two modes
     */
    void set(Dock next, boolean animated) {
        requireLayers();
        if (mode != Mode.TRANSLATE) {
            switchTo(next);
            return;
        }
        if (next == target && !gesture.owned()) {
            // Already there or on the way. A request without animation ends the slide.
            if (!settled && !animated && animate) {
                animate = false;
                proceed();
            }
            return;
        }
        endTouch();
        target = next;
        settled = false;
        animate = animated && motionAllowed();
        updateEdges();
        proceed();
    }

    /** Blood has drawn what {@link Listener#onPrepare} asked for with this number. An old number does nothing. */
    void ready(int answered) {
        if (waitingSeq != 0 && answered == waitingSeq) finishWait();
    }

    /** System Back: close the panel or the dictation strip. Returns false when none is open. */
    boolean onBack() {
        if (!isPanel()) return false;
        set(Dock.PARKED, true);
        return true;
    }

    // The steps of a move, in the mode TRANSLATE

    /** Take the next step toward {@link #target}. */
    private void proceed() {
        cancelWait();
        spring.cancel();
        if (face != Dock.PARKED && face != target) {
            // Another content is wanted, or none: the surface leaves the screen first.
            moveTo(0f);
        } else if (face == target) {
            moveTo(extent(face));
        } else {
            Dock to = target;
            prepare(to, () -> {
                // Still out of view, now beyond the edge from which this dock comes in.
                face = to;
                place();
                enter(to);
                moveTo(extent(to));
            });
        }
    }

    private void moveTo(float destination) {
        float velocity = releaseVelocity;
        releaseVelocity = 0f;
        if (!animate) {
            spring.cancel();
            setOpen(destination);
            arrived();
            return;
        }
        spring.setRange(0f, extent(face));
        // Home slides on the curve of DSH; a panel is a spring that goes on at the speed of the finger.
        if (face == Dock.FULL) spring.glide(open, destination, false);
        else spring.spring(open, velocity, destination, false);
    }

    /** The surface is where the last step sent it. */
    private void arrived() {
        if (open <= 0f && face != Dock.PARKED) {
            face = Dock.PARKED;
            place();
            leave();
        }
        if (face == target) settle();
        else proceed();
    }

    private void settle() {
        settled = true;
        announce(target);
        updateEdges();
        listener.onSettled(target);
    }

    private void prepare(Dock dock, Runnable then) {
        seq = seq == Integer.MAX_VALUE ? 1 : seq + 1;
        int asked = seq;
        waitingSeq = asked;
        afterReady = then;
        listener.onPrepare(dock, asked);
        // The listener may have answered already.
        if (waitingSeq == asked) postDelayed(readyTimeout, READY_TIMEOUT_MS);
    }

    private void finishWait() {
        Runnable then = afterReady;
        cancelWait();
        if (then != null) then.run();
    }

    private void cancelWait() {
        removeCallbacks(readyTimeout);
        waitingSeq = 0;
        afterReady = null;
    }

    private void setOpen(float value) {
        open = Math.max(0f, Math.min(extent(face), value));
        place();
    }

    private void place() {
        // Whole pixels: the hole in the window and the surface behind it are placed by different threads.
        float shown = Math.round(open);
        blood.setTranslationX(Geometry.translationX(face, getWidth(), shown));
        blood.setTranslationY(Geometry.translationY(face, getHeight(), shown));
        float alpha = Geometry.scrimAlpha(face, shown, panel);
        scrim.setAlpha(alpha);
        // Between invisible and visible no layout runs, so the page is not measured during a slide.
        scrim.setVisibility(alpha > 0f ? VISIBLE : INVISIBLE);
    }

    private int extent(Dock dock) {
        int voice = Math.round(voiceStripDp * density) + bottomInset;
        return Geometry.extent(dock, getWidth(), getHeight(), panel, voice);
    }

    private static boolean motionAllowed() {
        return ValueAnimator.areAnimatorsEnabled();
    }

    // The modes ONTOP and SWAP

    private void switchTo(Dock next) {
        if (next == target) return;
        endTouch();
        target = next;
        face = next;
        if (mode == Mode.SWAP) blood.setVisibility(next == Dock.PARKED ? GONE : VISIBLE);
        if (next == Dock.PARKED) {
            leave();
        } else {
            seq = seq == Integer.MAX_VALUE ? 1 : seq + 1;
            listener.onPrepare(next, seq);
            enter(next);
            // In SWAP the surface is new: draw on it without waiting for input.
            if (mode == Mode.SWAP) blood.requestFrame();
        }
        settle();
    }

    // Focus and accessibility

    /** The surface comes into view for {@code dock}. */
    private void enter(Dock dock) {
        blood.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if (dock != Dock.FULL) hideKeyboard();
        // The page stays in use beside the dictation strip.
        if (dock == Dock.VOICE && mode != Mode.SWAP) return;
        if (dock != Dock.FULL) blockPage(true);
        if (!blood.hasFocus()) blood.requestFocus();
    }

    /** The surface went out of view: the page, if one is in front, has focus and screen reader again. */
    private void leave() {
        boolean focused = blood.hasFocus();
        blood.setAccessibilityPaneTitle(null);
        blood.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        blockPage(false);
        if (focused && layer.isFront()) layer.requestFocus();
    }

    /** Tell a screen reader which panel opened and move it there. */
    private void announce(Dock dock) {
        CharSequence title = dock == Dock.LEFT ? leftTitle : dock == Dock.RIGHT ? rightTitle
                : dock == Dock.VOICE ? voiceTitle : null;
        blood.setAccessibilityPaneTitle(title);
        if (dock == Dock.LEFT || dock == Dock.RIGHT) {
            blood.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        }
    }

    /** Keep keys and the screen reader out of the page under a panel. This view keeps the touches out. */
    private void blockPage(boolean block) {
        if (pageBlocked == block) return;
        pageBlocked = block;
        if (block) {
            layer.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            layer.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        } else if (layer.isFront()) {
            // A layer that is not in front was closed by WebLayer itself and stays closed.
            layer.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            layer.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        }
    }

    private void hideKeyboard() {
        InputMethodManager keyboard = getContext().getSystemService(InputMethodManager.class);
        if (keyboard != null && getWindowToken() != null) keyboard.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    @Override
    public void addFocusables(ArrayList<View> views, int direction, int focusableMode) {
        // A surface out of view takes no keys: Tab at the end of a page would otherwise reach it.
        if (blood != null && face == Dock.PARKED) layer.addFocusables(views, direction, focusableMode);
        else super.addFocusables(views, direction, focusableMode);
    }

    // Touch

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (blood == null || mode == Mode.ONTOP) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return touchDown(event);
            case MotionEvent.ACTION_MOVE:
                // A child has the touch. Only an edge touch that is still watched can be taken from it.
                if (!gesture.watching()) return false;
                track(event);
                if (!gesture.move(x(event), y(event))) return false;
                claimEdge();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                gesture.drop();
                return false;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                endTouch();
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (blood == null || mode == Mode.ONTOP) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // onInterceptTouchEvent saw it first. It stays here when the dock has it or still watches it.
                return swallow || gesture.owned() || gesture.watching();
            case MotionEvent.ACTION_MOVE:
                track(event);
                boolean edge = gesture.watching();
                if (gesture.move(x(event), y(event))) {
                    if (edge) claimEdge();
                    else claimScrim();
                }
                if (gesture.dragging()) dragTo(gesture.open(x(event)));
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                gesture.drop();
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerId(event.getActionIndex()) == pointerId) release(event, false);
                return true;
            case MotionEvent.ACTION_UP:
                release(event, false);
                return true;
            case MotionEvent.ACTION_CANCEL:
                release(event, true);
                return true;
            default:
                return true;
        }
    }

    @Override
    public void requestDisallowInterceptTouchEvent(boolean disallow) {
        // A page that handles touches itself asks for all of them. A touch that began in an edge strip may
        // still become a drag of the dock.
        if (disallow && gesture.watching()) return;
        super.requestDisallowInterceptTouchEvent(disallow);
    }

    /** The first finger went down. Returns whether this view takes the touch at once. */
    private boolean touchDown(MotionEvent event) {
        endTouch();
        pointerId = event.getPointerId(0);
        float x = event.getX();
        float y = event.getY();
        if (mode == Mode.TRANSLATE && besidePanel(x)) {
            track(event);
            if (target == face || target == Dock.PARKED) {
                // Catch a panel that is still moving where it is.
                spring.cancel();
                gesture.downOnScrim(x, y, side(face), open, extent(face));
            } else {
                // The surface is closing to change its content; the touch must not reach the page.
                swallow = true;
            }
            return true;
        }
        if (!edgeActive() || !settled) return false;
        EdgeGesture.Side side = gesture.downAtEdge(x, y, panel);
        if (side == EdgeGesture.Side.NONE) return false;
        track(event);
        dragDock = side == EdgeGesture.Side.LEFT ? Dock.LEFT : Dock.RIGHT;
        if (mode == Mode.TRANSLATE) {
            // Blood draws while the finger still decides, so that the drag has content to pull in.
            edgePrepared = true;
            prepare(dragDock, null);
        }
        return false;
    }

    /** An edge touch became a drag: the page loses the touch. */
    private void claimEdge() {
        if (mode != Mode.TRANSLATE) {
            // Blood opens the panel itself; the rest of this touch moves nothing.
            set(dragDock, true);
            swallow = true;
            return;
        }
        edgePrepared = false;
        target = dragDock;
        settled = false;
        face = dragDock;
        open = 0f;
        dragOpen = 0f;
        place();
        enter(dragDock);
        updateEdges();
        // Until Blood has drawn, or the wait is over, the surface stays out of view.
        if (waitingSeq != 0) afterReady = () -> setOpen(dragOpen);
    }

    /** A touch beside the panel left the slop: from now on the finger decides where the panel goes. */
    private void claimScrim() {
        target = face;
        settled = false;
    }

    private void dragTo(float value) {
        dragOpen = value;
        if (waitingSeq == 0) setOpen(value);
    }

    /** The finger of the touch went up, or the touch was taken away. */
    private void release(MotionEvent event, boolean cancelled) {
        if (gesture.dragging()) {
            float velocity = 0f;
            if (!cancelled && tracker != null) {
                tracker.addMovement(event);
                tracker.computeCurrentVelocity(1000, maxFling);
                velocity = gesture.toward(tracker.getXVelocity(pointerId));
            }
            // A flick that ended before Blood answered moves now.
            cancelWait();
            setOpen(dragOpen);
            float size = extent(face);
            boolean opens = DockSpring.opens(open, velocity, size / 2f);
            endTouch();
            target = opens ? face : Dock.PARKED;
            animate = motionAllowed();
            releaseVelocity = velocity;
            moveTo(opens ? size : 0f);
        } else if (gesture.tapping()) {
            endTouch();
            if (!cancelled) {
                target = Dock.PARKED;
                settled = false;
            }
            // A tap closes the panel. A touch that was taken away lets a caught panel go on.
            if (!settled) {
                animate = motionAllowed();
                moveTo(target == Dock.PARKED ? 0f : extent(face));
            }
        } else {
            endTouch();
        }
    }

    private void endTouch() {
        if (edgePrepared) {
            // The touch stayed with the page: Blood draws the drawer again.
            edgePrepared = false;
            cancelWait();
            listener.onSettled(Dock.PARKED);
        }
        gesture.end();
        swallow = false;
        toPage = false;
        if (tracker != null) {
            tracker.recycle();
            tracker = null;
        }
    }

    private void track(MotionEvent event) {
        if (tracker == null) tracker = VelocityTracker.obtain();
        tracker.addMovement(event);
    }

    private float x(MotionEvent event) {
        int index = event.findPointerIndex(pointerId);
        return event.getX(Math.max(index, 0));
    }

    private float y(MotionEvent event) {
        int index = event.findPointerIndex(pointerId);
        return event.getY(Math.max(index, 0));
    }

    /** Whether {@code x} lies beside a panel that is in view, on the dimmed page. */
    private boolean besidePanel(float x) {
        if (face == Dock.LEFT) return x >= open;
        return face == Dock.RIGHT && x <= getWidth() - open;
    }

    private static EdgeGesture.Side side(Dock dock) {
        if (dock == Dock.LEFT) return EdgeGesture.Side.LEFT;
        return dock == Dock.RIGHT ? EdgeGesture.Side.RIGHT : EdgeGesture.Side.NONE;
    }

    /** A page is in front with nothing over it, so its side edges open the panels. */
    private boolean edgeActive() {
        return edgeDrag && blood != null && target == Dock.PARKED && layer.isFront();
    }

    // ONTOP: the surface covers the window, so the order of the views cannot give the page its touches.

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (blood == null || mode != Mode.ONTOP) return super.dispatchTouchEvent(event);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            endTouch();
            pointerId = event.getPointerId(0);
            toPage = pageOwns(event.getY());
            if (toPage && edgeActive()) {
                EdgeGesture.Side side = gesture.downAtEdge(event.getX(), event.getY(), panel);
                dragDock = side == EdgeGesture.Side.RIGHT ? Dock.RIGHT : Dock.LEFT;
            }
        }
        if (swallow) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) endTouch();
            return true;
        }
        if (!toPage) return super.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_POINTER_DOWN) gesture.drop();
        if (action == MotionEvent.ACTION_MOVE && gesture.watching() && gesture.move(x(event), y(event))) {
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            layer.dispatchTouchEvent(cancel);
            cancel.recycle();
            claimEdge();
            return true;
        }
        boolean handled = layer.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) endTouch();
        return handled;
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (blood != null && mode == Mode.ONTOP && event.isFromSource(InputDevice.SOURCE_CLASS_POINTER)
                && pageOwns(event.getY())) {
            return layer.dispatchGenericMotionEvent(event);
        }
        return super.dispatchGenericMotionEvent(event);
    }

    /** ONTOP: whether a pointer at the height {@code y} belongs to the page under the transparent surface. */
    private boolean pageOwns(float y) {
        if (!layer.isFront()) return false;
        if (target == Dock.PARKED) return true;
        return target == Dock.VOICE && y < getHeight() - extent(Dock.VOICE);
    }

    // Size, insets and the edges of the screen

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        panel = Geometry.panelWidth(width, density);
        gesture.setBounds(width, leftInset, rightInset);
        replace();
        updateEdges();
    }

    @Override
    public WindowInsets dispatchApplyWindowInsets(WindowInsets insets) {
        int left;
        int right;
        int bottom;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            left = bars.left;
            right = bars.right;
            bottom = bars.bottom;
        } else {
            // The stable insets leave out the keyboard, which the dictation strip hides anyway.
            left = insets.getStableInsetLeft();
            right = insets.getStableInsetRight();
            bottom = insets.getStableInsetBottom();
        }
        if (left != leftInset || right != rightInset || bottom != bottomInset) {
            leftInset = left;
            rightInset = right;
            bottomInset = bottom;
            gesture.setBounds(getWidth(), left, right);
            if (blood != null && settled && face == Dock.VOICE) setOpen(extent(face));
            updateEdges();
        }
        return super.dispatchApplyWindowInsets(insets);
    }

    /** The size changed: put the surface where it belongs now, without a slide. */
    private void replace() {
        if (blood == null || mode != Mode.TRANSLATE) return;
        endTouch();
        spring.cancel();
        if (settled) {
            setOpen(extent(face));
            return;
        }
        animate = false;
        proceed();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Display display = getDisplay();
        float rate = display == null ? 0f : display.getRefreshRate();
        if (rate >= 30f) spring.setFrameSeconds(1.0 / rate);
    }

    @Override
    protected void onDetachedFromWindow() {
        // No frame and no timer may arrive at a view that left its window; the next request starts anew.
        spring.cancel();
        cancelWait();
        edgePrepared = false;
        endTouch();
        super.onDetachedFromWindow();
    }

    /** Keep Android's Back gesture off a band of each side edge while those edges open the panels. */
    private void updateEdges() {
        boolean active = edgeActive() && getWidth() > 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            List<Rect> next = Collections.emptyList();
            if (active) {
                float[] band = EdgeGesture.band(getHeight(), density);
                int strip = Math.round(EdgeGesture.EDGE_DP * density);
                int top = Math.round(band[0]);
                int bottom = Math.round(band[1]);
                next = new ArrayList<>(2);
                next.add(new Rect(0, top, leftInset + strip, bottom));
                next.add(new Rect(getWidth() - rightInset - strip, top, getWidth(), bottom));
            }
            if (!next.equals(bands)) {
                bands = next;
                exclude(this, next);
            }
        }
        // Before Android 10 no gesture competes for the edges, and nothing needs a mark.
        boolean grip = active && gripWanted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
        if (grip != gripShown) {
            gripShown = grip;
            invalidate();
        }
    }

    private static void exclude(View view, List<Rect> rects) {
        if (Build.VERSION.SDK_INT >= 29) {
            view.setSystemGestureExclusionRects(rects);
        }
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (!gripShown) return;
        float width = GRIP_WIDTH_DP * density;
        float half = GRIP_HEIGHT_DP * density / 2f;
        float margin = GRIP_MARGIN_DP * density;
        float middle = getHeight() / 2f;
        float radius = width / 2f;
        float left = leftInset + margin;
        float right = getWidth() - rightInset - margin;
        canvas.drawRoundRect(left, middle - half, left + width, middle + half, radius, radius, gripPaint);
        canvas.drawRoundRect(right - width, middle - half, right, middle + half, radius, radius, gripPaint);
    }

    private void requireLayers() {
        if (blood == null) throw new IllegalStateException("attach() has not run");
    }
}
