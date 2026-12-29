package ir.aturzone.dshremote;

import android.content.Context;
import android.webkit.CookieManager;

/**
 * Moves session cookies between Android WebView (0.0.3 fallback/sign-in pages) and the native
 * DshHttp jar. Only the server's own base URL is touched; cookies never leave the app process.
 */
final class CookieBridge {
    private CookieBridge() {}

    /** Copy WebView cookies for the server base into the native jar before the first native request. */
    static boolean importFromWebView(Context context, String baseUrl, DshHttp http) {
        if (context == null || baseUrl == null || http == null) return false;
        try {
            CookieManager manager = CookieManager.getInstance();
            String header = manager.getCookie(baseUrl);
            if (header == null || header.isEmpty()) return false;
            http.importCookieHeader(header);
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    /** Copy native cookies into WebView so an "Open Web view" fallback stays signed in. */
    static boolean exportToWebView(Context context, String baseUrl, DshHttp http) {
        if (context == null || baseUrl == null || http == null) return false;
        try {
            String header = http.cookieHeader();
            if (header.isEmpty()) return false;
            CookieManager manager = CookieManager.getInstance();
            manager.setAcceptCookie(true);
            for (String part : header.split(";")) {
                String item = part.trim();
                int eq = item.indexOf('=');
                if (eq <= 0) continue;
                String name = item.substring(0, eq).trim();
                String value = item.substring(eq + 1).trim();
                if (name.isEmpty() || value.isEmpty()) continue;
                manager.setCookie(baseUrl, name + "=" + value + "; Path=/");
            }
            manager.flush();
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    /** Remove both native and WebView cookies for a server when it is removed or signed out. */
    static void clear(Context context, String baseUrl, DshHttp http) {
        if (http != null) http.clearCookies();
        if (context == null || baseUrl == null) return;
        try {
            CookieManager manager = CookieManager.getInstance();
            String header = manager.getCookie(baseUrl);
            if (header == null || header.isEmpty()) return;
            for (String part : header.split(";")) {
                String item = part.trim();
                int eq = item.indexOf('=');
                if (eq <= 0) continue;
                String name = item.substring(0, eq).trim();
                if (!name.isEmpty()) manager.setCookie(baseUrl, name + "=; Path=/; Max-Age=0");
            }
            manager.flush();
        } catch (RuntimeException ignored) { }
    }
}
