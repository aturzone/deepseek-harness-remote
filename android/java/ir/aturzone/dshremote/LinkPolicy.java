package ir.aturzone.dshremote;

import java.util.Locale;

/** Decides where a link opens. Uses no Android classes so that it can be tested on a plain JVM. */
final class LinkPolicy {
    enum Action {
        /** Continue in the frame or window that asked. */
        STAY,
        /** Load in the main page (new windows only). */
        MAIN_PAGE,
        /** Open in the phone's browser. */
        BROWSER,
        /** Offer to the app that handles the scheme. */
        OTHER_APP,
        /** Save the in-page file (new windows only). */
        SAVE_FILE,
        BLOCK
    }

    private LinkPolicy() {}

    /**
     * Policy for the main page.
     *
     * @param redirect whether the server answered with an HTTP redirect to this URL. DSH behind an access
     *     proxy redirects to a sign-in host and back; that must stay here, where the session cookie is needed.
     * @param onSignInHost whether the current page is such a sign-in page, outside the DSH host.
     */
    static Action forMainPage(ServerAddress server, String scheme, String host, boolean redirect,
            boolean onSignInHost) {
        String kind = normalize(scheme);
        if (isWeb(kind)) {
            return server.isServerHost(host) || redirect || onSignInHost ? Action.STAY : Action.BROWSER;
        }
        return isInPage(kind) ? Action.STAY : forOtherScheme(kind);
    }

    /** Policy for target=_blank links and window.open(). Another port on the DSH host is another service. */
    static Action forNewWindow(ServerAddress server, String scheme, String host, int port) {
        String kind = normalize(scheme);
        if (isWeb(kind)) return server.isServerOrigin(kind, host, port) ? Action.MAIN_PAGE : Action.BROWSER;
        if (kind.equals("about")) return Action.STAY;
        return isInPage(kind) ? Action.SAVE_FILE : forOtherScheme(kind);
    }

    /** Policy for frames inside the page, such as DSH document previews. */
    static Action forFrame(String scheme) {
        String kind = normalize(scheme);
        return isWeb(kind) || isInPage(kind) ? Action.STAY : forOtherScheme(kind);
    }

    static boolean isWeb(String scheme) {
        return "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
    }

    private static boolean isInPage(String kind) {
        return kind.equals("about") || kind.equals("blob") || kind.equals("data");
    }

    private static Action forOtherScheme(String kind) {
        switch (kind) {
            case "":
            case "javascript":
            case "file":
            case "content":
            case "android.resource":
            case "chrome":
                return Action.BLOCK;
            default:
                return Action.OTHER_APP;
        }
    }

    private static String normalize(String scheme) {
        return scheme == null ? "" : scheme.toLowerCase(Locale.ROOT);
    }
}
