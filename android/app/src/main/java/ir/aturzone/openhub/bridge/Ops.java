package ir.aturzone.openhub.bridge;

/** Bridge op numbers. core/port/frame.blood holds the same names and numbers. */
public final class Ops {
    /** Java to Blood. Payload: 1 when the system appearance is dark, else 0. */
    public static final int SYSTEM_THEME = 1;
    /** Blood to Java. Payload: 1 when the system bars need dark icons, else 0. */
    public static final int SYSTEM_BARS = 2;
    /** Blood to Java, with the id of the request to cancel. No payload and no answer of its own. */
    public static final int SYSTEM_CANCEL = 3;
    /** The good end of a request. Payload: the result of its op. */
    public static final int SYSTEM_DONE = 4;
    /** The bad end of a request. Payload: a code of {@link Failures} as u16. */
    public static final int SYSTEM_FAIL = 5;

    /** One statement without rows. Done: changed rows, u64. */
    public static final int DB_EXEC = 16;
    /** One statement with rows. Done: the rows. */
    public static final int DB_QUERY = 17;
    /** Several statements in one transaction. Done: changed rows, u64. */
    public static final int DB_TX = 18;
    /** DB_TX on a copy of the file, which replaces the file only on success. Done: changed rows, u64. */
    public static final int DB_MIGRATE = 19;
    /** Moves a damaged database and its sidecars aside. No payload; Done: empty. */
    public static final int DB_DISCARD = 20;

    private Ops() {}
}
