package ir.aturzone.openhub.bridge;

/** Codes in a SYSTEM_FAIL frame. Blood holds the same numbers with the prefix FAIL_. */
public final class Failures {
    public static final int CANCELLED = 1;
    /** The payload could not be read, or a frame of it was lost. */
    public static final int BAD_REQUEST = 2;
    /** Nobody serves this op. */
    public static final int UNSUPPORTED = 3;
    public static final int TOO_LARGE = 4;
    /** The resource could not be opened. */
    public static final int UNAVAILABLE = 5;
    /** The stored data is damaged. It is left where it is. */
    public static final int CORRUPT = 6;
    /** No space left. */
    public static final int FULL = 7;
    /** A constraint of the schema was broken. */
    public static final int CONSTRAINT = 8;
    public static final int INTERNAL = 9;

    /** The other side does not answer, or stopped answering. */
    public static final int UNREACHABLE = 10;
    /** Cleartext to an address that is not private. Nothing was sent. */
    public static final int INSECURE = 11;
    /** The certificate or the name in it was not accepted. Nothing was sent. */
    public static final int CERTIFICATE = 12;
    /** The answer breaks the rules of its protocol. */
    public static final int PROTOCOL = 13;

    /** The user did not allow it, and may be asked again. */
    public static final int DENIED = 14;
    /** The user did not allow it, and the system may not ask again. */
    public static final int BLOCKED = 15;
    /** The phone has no such part. */
    public static final int MISSING = 16;

    private Failures() {}
}
