package ir.aturzone.dshremote;

/**
 * The saved sign-in at one server, and the {@link HarnessAdapter} that uses it. A {@link HarnessProfile} makes one for
 * each connection. Pure Java.
 */
interface HarnessAccess {
    HarnessAdapter adapter();

    /** The address that answered last. */
    String base();

    /** The https address that the server moved to, or an empty text. */
    String secureBase();

    /** The cookies for {@link #base} as a header value, or an empty text without a sign-in. */
    String cookieHeader();

    void importCookieHeader(String header);

    void clearCookies();
}
