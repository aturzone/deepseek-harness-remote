package ir.aturzone.dshremote;

import android.content.Context;
import android.net.Uri;
import android.webkit.CookieManager;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Moves session cookies between Android WebView (0.0.3 fallback/sign-in pages) and the native
 * {@link HarnessAccess}. Only the server's own base URL is touched; cookies never leave the app process.
 */
final class CookieBridge {
    private CookieBridge() {}

    /** Copy WebView cookies for the server base into the native jar before the first native request. */
    static boolean importFromWebView(Context context, HarnessAccess access) {
        if (context == null || access == null) return false;
        try {
            CookieManager manager = CookieManager.getInstance();
            String header = manager.getCookie(access.base());
            if (header == null || header.isEmpty()) return false;
            access.importCookieHeader(header);
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    /**
     * Copy native cookies into WebView, so that a page of the server is signed in. The caller must know that the
     * server accepts them, because they replace WebView cookies with the same name.
     */
    static boolean exportToWebView(Context context, HarnessAccess access) {
        if (context == null || access == null) return false;
        String baseUrl = access.base();
        try {
            CookieManager manager = CookieManager.getInstance();
            manager.setAcceptCookie(true);
            Map<String, String> known = pairs(manager.getCookie(baseUrl));
            Uri uri = Uri.parse(baseUrl);
            boolean secure = "https".equals(uri.getScheme());
            boolean changed = false;
            for (Map.Entry<String, String> cookie : pairs(access.cookieHeader()).entrySet()) {
                String name = cookie.getKey();
                if (cookie.getValue().equals(known.get(name))) continue;
                if (known.containsKey(name)) {
                    // The old one can have another path, and then the server would get both.
                    for (String line : SiteData.expired(name + "=", uri.getHost(), uri.getPath(), secure)) {
                        manager.setCookie(baseUrl, line);
                    }
                }
                // DshHttp keeps one value per name without path/expiry metadata; export uses Path=/. 
                manager.setCookie(baseUrl, name + "=" + cookie.getValue() + "; Path=/; HttpOnly" + (secure ? "; Secure" : ""));
                changed = true;
            }
            if (changed) manager.flush();
            return changed;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private static Map<String, String> pairs(String header) {
        Map<String, String> out = new LinkedHashMap<>();
        if (header == null) return out;
        for (String part : header.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String name = part.substring(0, eq).trim();
            String value = part.substring(eq + 1).trim();
            // The first of two cookies with one name has the longest path, so the server uses it.
            if (!name.isEmpty() && !value.isEmpty()) out.putIfAbsent(name, value);
        }
        return out;
    }
}
