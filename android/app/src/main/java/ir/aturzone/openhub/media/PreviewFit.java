package ir.aturzone.openhub.media;

/**
 * How the picture of a camera fills a rectangle of the screen: upright, not stretched, and cut at two sides. It also says
 * which part of the picture that is, so that only what the user sees is searched. It has no Android class, so host tests
 * cover it.
 */
public final class PreviewFit {
    /** A little more than what is seen, as a share of the picture at each side. */
    private static final double SPARE = 0.05;
    /** The size that is wanted: a code of a computer screen is read well, and a picture is searched quickly. */
    private static final int WANTED = 1280 * 960;
    private static final int LONGEST = 1920;

    /** Applied around the middle of the view, first the scales and then the turn. */
    public final float scaleX;
    public final float scaleY;
    public final int degrees;
    /** The part of the picture as the camera delivers it: left, top, width, height in pixels. */
    public final int[] seen;

    /**
     * @param sensor degrees that the picture of the camera has to be turned clockwise on an upright phone
     * @param display degrees that the screen is turned: 0, 90, 180 or 270
     */
    public PreviewFit(int viewWidth, int viewHeight, int width, int height, int sensor, int display) {
        // The view shows the picture as it is on an upright phone, stretched to its own size.
        boolean turned = sensor % 180 != 0;
        double wide = turned ? height : width;
        double high = turned ? width : height;
        boolean sideways = display % 180 != 0;
        double shownWide = sideways ? high : wide;
        double shownHigh = sideways ? wide : high;
        double scale = Math.max(viewWidth / shownWide, viewHeight / shownHigh);
        scaleX = (float) (wide * scale / viewWidth);
        scaleY = (float) (high * scale / viewHeight);
        degrees = (360 - display) % 360;
        double partWide = Math.min(1, viewWidth / (shownWide * scale) + 2 * SPARE);
        double partHigh = Math.min(1, viewHeight / (shownHigh * scale) + 2 * SPARE);
        boolean crossed = turned != sideways;
        int cutWide = even((crossed ? partHigh : partWide) * width);
        int cutHigh = even((crossed ? partWide : partHigh) * height);
        seen = new int[] {even((width - cutWide) / 2.0), even((height - cutHigh) / 2.0), cutWide, cutHigh};
    }

    private static int even(double pixels) {
        return (int) pixels & ~1;
    }

    /** The index of the best size for looking for a code, or -1. Each size is a width and a height. */
    public static int best(int[][] sizes) {
        int best = -1;
        long least = Long.MAX_VALUE;
        for (int i = 0; i < sizes.length; i++) {
            if (Math.max(sizes[i][0], sizes[i][1]) > LONGEST) continue;
            long away = Math.abs((long) sizes[i][0] * sizes[i][1] - WANTED);
            if (away < least) {
                least = away;
                best = i;
            }
        }
        return best;
    }
}
