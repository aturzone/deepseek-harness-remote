package ir.aturzone.dshremote;

/**
 * Decides which touches drag the dock of {@link ShellDock}, and how far.
 *
 * <p>Two touches can become a drag. A touch that goes down in one of the two edge strips of a page is only
 * watched: a tap stays with the page, and the touch is claimed once it has moved 8 dp, mostly sideways and
 * away from its edge. A touch that goes down on the scrim beside an open panel belongs to the dock at once: it
 * is a tap that closes the panel until it leaves the touch slop, and a drag after that.
 *
 * <p>A drag moves the panel by exactly the distance of the finger, counted from the point where the touch
 * became a drag, so the panel does not jump at that moment.
 *
 * <p>This class uses no Android class; ShellDock feeds it coordinates in its own pixels, and
 * android/tests/DockSpringTest.java checks it on a plain JVM.
 */
final class EdgeGesture {
    /** Width of the strip at each side edge in which a drag can begin. */
    static final float EDGE_DP = 20f;
    /** Travel after which an edge touch is claimed or left to the page. */
    static final float CLAIM_DP = 8f;
    /** Height of the band per edge that is taken from the system Back gesture: Android's limit per edge. */
    static final float EXCLUSION_DP = 200f;

    enum Side { NONE, LEFT, RIGHT }

    private enum Phase {
        IDLE,
        /** Down in an edge strip; the page still has the touch. */
        EDGE,
        /** Down on the scrim; a tap so far. */
        SCRIM,
        DRAG,
        /** Left to the page for the rest of the touch. */
        DROPPED
    }

    private final float edge;
    private final float claim;
    private final float slop;
    private float width;
    private float leftInset;
    private float rightInset;

    private Phase phase = Phase.IDLE;
    private Side side = Side.NONE;
    private float downX;
    private float downY;
    /** Where the finger was when the touch became a drag, and how far the panel was open then. */
    private float dragX;
    private float dragOpen;
    private float extent;

    /**
     * @param density pixels per dp
     * @param touchSlop travel in pixels below which a touch on the scrim is a tap
     */
    EdgeGesture(float density, float touchSlop) {
        edge = EDGE_DP * density;
        claim = CLAIM_DP * density;
        slop = touchSlop;
    }

    /**
     * @param width width of the dock in pixels
     * @param leftInset width of what the system draws over the left edge, such as a navigation bar in
     *     landscape; the strip begins after it
     */
    void setBounds(float width, float leftInset, float rightInset) {
        this.width = width;
        this.leftInset = Math.max(0f, leftInset);
        this.rightInset = Math.max(0f, rightInset);
    }

    /** The edge strip that holds {@code x}. A dock too narrow for two strips has none. */
    Side edgeAt(float x) {
        float left = leftInset + edge;
        float right = width - rightInset - edge;
        if (!(left < right) || x < 0f || x > width) return Side.NONE;
        if (x <= left) return Side.LEFT;
        return x >= right ? Side.RIGHT : Side.NONE;
    }

    /**
     * The first pointer went down over a page. Returns the edge whose panel this touch may open, which is then
     * watched, or NONE.
     *
     * @param extent width of the panel in pixels
     */
    Side downAtEdge(float x, float y, float extent) {
        end();
        Side at = edgeAt(x);
        if (at == Side.NONE) return Side.NONE;
        begin(Phase.EDGE, at, x, y, 0f, extent);
        return at;
    }

    /**
     * The first pointer went down on the scrim beside the panel of {@code panel}, which is in view by
     * {@code open} pixels; a panel that is still moving is caught where it is.
     */
    void downOnScrim(float x, float y, Side panel, float open, float extent) {
        end();
        if (panel == Side.NONE) return;
        begin(Phase.SCRIM, panel, x, y, open, extent);
    }

    private void begin(Phase next, Side at, float x, float y, float open, float size) {
        phase = next;
        side = at;
        downX = x;
        downY = y;
        dragX = x;
        dragOpen = open;
        extent = Math.max(0f, size);
    }

    /**
     * The pointer moved. Returns true for the one move that turns the touch into a drag; ShellDock then takes
     * the touch from the page.
     */
    boolean move(float x, float y) {
        float dx = x - downX;
        float dy = y - downY;
        switch (phase) {
            case EDGE:
                if (Math.hypot(dx, dy) < claim) return false;
                // Decided once: a touch that began as a scroll of the page stays one.
                if (Math.abs(dx) > 2f * Math.abs(dy) && toward(dx) > 0f) {
                    startDrag(x);
                    return true;
                }
                phase = Phase.DROPPED;
                return false;
            case SCRIM:
                if (Math.hypot(dx, dy) < slop) return false;
                startDrag(x);
                return true;
            default:
                return false;
        }
    }

    private void startDrag(float x) {
        phase = Phase.DRAG;
        dragX = x;
    }

    /** Leave the watched touch to the page, for example when a second finger makes it a pinch. */
    void drop() {
        if (phase == Phase.EDGE) phase = Phase.DROPPED;
    }

    /** The touch ended or was cancelled. */
    void end() {
        phase = Phase.IDLE;
        side = Side.NONE;
    }

    /** An edge touch that is still undecided. */
    boolean watching() {
        return phase == Phase.EDGE;
    }

    boolean dragging() {
        return phase == Phase.DRAG;
    }

    /** A scrim touch that has not left the slop: lifting the finger now is a tap. */
    boolean tapping() {
        return phase == Phase.SCRIM;
    }

    /** The scrim or a claimed drag has the touch, so no child may get it. */
    boolean owned() {
        return phase == Phase.SCRIM || phase == Phase.DRAG;
    }

    /** The side of the panel that the touch watches or drags. */
    Side side() {
        return side;
    }

    /** How far the panel is open with the finger at {@code x}: one pixel per pixel, inside the panel width. */
    float open(float x) {
        float value = dragOpen + toward(x - dragX);
        return Math.max(0f, Math.min(extent, value));
    }

    /** A horizontal distance or speed as the part that opens the panel of this touch. */
    float toward(float dx) {
        switch (side) {
            case LEFT:
                return dx;
            case RIGHT:
                return -dx;
            default:
                return 0f;
        }
    }

    /**
     * Top and bottom of the band at mid-height that {@link #EXCLUSION_DP} allows per edge, in a dock
     * {@code height} pixels high.
     */
    static float[] band(float height, float density) {
        float half = Math.min(height, EXCLUSION_DP * density) / 2f;
        float middle = height / 2f;
        return new float[] {middle - half, middle + half};
    }
}
