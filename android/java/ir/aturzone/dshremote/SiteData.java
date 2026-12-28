package ir.aturzone.dshremote;

import android.content.Context;
import android.net.Uri;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebViewDatabase;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Deletes what WebView stores for removed servers. Close their pages first, so that a page cannot write the
 * data again. Android offers no call that deletes the cookies of one host, so they are expired by name.
 */
final class SiteData {
    private static final String TAG = "DshRemote";

    private SiteData() {}

    /** Expire the cookies of the server's host, on every port, and delete the storage of its origins. */
    static void clearHost(ServerAddress server) {
        try {
            CookieManager cookies = CookieManager.getInstance();
            for (String url : new String[] {server.base(), "https://" + server.host + "/", "http://" + server.host + "/"}) {
                for (String cookie : expired(cookies.getCookie(url), server.host, Uri.parse(url).getPath(),
                        url.startsWith("https:"))) {
                    cookies.setCookie(url, cookie);
                }
            }
            cookies.flush();
            WebStorage storage = WebStorage.getInstance();
            storage.getOrigins(origins -> {
                if (origins == null) return;
                for (Object key : origins.keySet()) {
                    String origin = String.valueOf(key);
                    if (server.isServerHost(Uri.parse(origin).getHost())) storage.deleteOrigin(origin);
                }
            });
        } catch (RuntimeException unavailable) {
            // Android throws unchecked types when no WebView provider is installed; then no data is reachable.
            Log.e(TAG, "Site data could not be cleared", unavailable);
        }
    }

    /** Remove cookies, site storage and saved HTTP credentials of every site. */
    static void clearAll(Context context) {
        try {
            WebStorage.getInstance().deleteAllData();
            WebViewDatabase database = WebViewDatabase.getInstance(context);
            database.clearHttpAuthUsernamePassword();
            CookieManager cookies = CookieManager.getInstance();
            cookies.removeAllCookies(removed -> cookies.flush());
        } catch (RuntimeException unavailable) {
            Log.e(TAG, "Browsing data could not be cleared", unavailable);
        }
    }

    /**
     * `Set-Cookie` lines that expire every cookie of a `Cookie` header, for the paths and domains that could
     * have set it. A line that matches no cookie has no effect.
     */
    static Set<String> expired(String header, String host, String path, boolean secure) {
        Set<String> lines = new LinkedHashSet<>();
        if (header == null) return lines;
        Set<String> paths = new LinkedHashSet<>();
        paths.add("/");
        String clean = path == null ? "/" : path;
        for (int slash = clean.indexOf('/', 1); slash > 0; slash = clean.indexOf('/', slash + 1)) {
            paths.add(clean.substring(0, slash));
            paths.add(clean.substring(0, slash + 1));
        }
        paths.add(clean);
        for (String pair : header.split(";")) {
            int equals = pair.indexOf('=');
            String name = (equals < 0 ? pair : pair.substring(0, equals)).trim();
            if (name.isEmpty()) continue;
            for (String each : paths) {
                String line = name + "=; Max-Age=0; Path=" + each + (secure ? "; Secure" : "");
                lines.add(line);
                if (!host.startsWith("[")) lines.add(line + "; Domain=" + host);
            }
        }
        return lines;
    }
}
