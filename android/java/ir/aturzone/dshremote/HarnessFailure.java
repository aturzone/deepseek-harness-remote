package ir.aturzone.dshremote;

/**
 * Failure numbers of a native connection. Blood's {@code Failure.from_code} reads the same numbers, so a number
 * never changes its meaning. Pure Java.
 */
final class HarnessFailure {
    private HarnessFailure() {}

    static final int OTHER = 0;
    static final int OFFLINE = 1;
    static final int HOST_LOOKUP = 2;
    static final int CONNECT = 3;
    static final int TIMEOUT = 4;
    static final int TLS = 5;
    static final int REDIRECT_LOOP = 6;
    // 7 and 8 are WebView renderer failures.
    static final int WRONG_PASSWORD = 10;
    /** The server wants a sign-in. */
    static final int SIGN_IN = 11;
    /** The login link was used before, has expired or is not one. */
    static final int LINK_USED = 12;
    static final int REFUSED = 15;
    /** The gateway asks for a sign-in method that only the web view supports. */
    static final int METHOD = 16;
    static final int NOT_SERVER = 17;
    /** The harness is there, but this app cannot talk to its version. */
    static final int VERSION = 18;
    /** The server or its gateway answered with an error of its own. */
    static final int SERVER = 19;
    /** The harness refused the command; the detail is its error code. */
    static final int REJECTED = 20;

    /** Not a failure. Follows a request that succeeded. */
    static final int NONE = 99;

    /** Whether the user has to sign in before the connection can work again. */
    static boolean needsSignIn(int failure) {
        return failure == WRONG_PASSWORD || failure == SIGN_IN || failure == LINK_USED;
    }

    /** Whether the same request can succeed later without any change by the user. */
    static boolean passes(int failure) {
        switch (failure) {
            case OFFLINE:
            case HOST_LOOKUP:
            case CONNECT:
            case TIMEOUT:
            case SERVER:
            case OTHER:
                return true;
            default:
                return false;
        }
    }

    /** Whether the request got no answer, as opposed to an unwelcome one. */
    static boolean unreachable(int failure) {
        return failure == OFFLINE || failure == HOST_LOOKUP || failure == CONNECT || failure == TIMEOUT;
    }

    /** A request that failed. The detail can be shown: it never has an address, a cookie or typed text. */
    static final class HarnessException extends Exception {
        final int failure;
        final String detail;

        HarnessException(int failure, String detail) {
            super("harness failure " + failure);
            this.failure = failure;
            this.detail = detail == null ? "" : detail;
        }
    }
}
