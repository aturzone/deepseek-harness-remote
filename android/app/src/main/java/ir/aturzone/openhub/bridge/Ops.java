package ir.aturzone.openhub.bridge;

/** Bridge op numbers. Blood holds the same names and numbers. */
public final class Ops {
    /** Java to Blood. Payload: 1 when the system appearance is dark, else 0. */
    public static final int SYSTEM_THEME = 1;
    /** Blood to Java. Payload: 1 when the system bars need dark icons, else 0. */
    public static final int SYSTEM_BARS = 2;

    private Ops() {}
}
