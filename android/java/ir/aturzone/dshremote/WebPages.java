package ir.aturzone.dshremote;

import android.app.Activity;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebViewClient;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The pages of the DSH servers. The page of the last few servers stays loaded in the background; one page can
 * be in front. All methods are called on the main thread, and every change is reported to Blood, which draws
 * the connecting and failure screens.
 */
final class WebPages {
    private static final String TAG = "DshRemote";
    private static final int MAX_WARM = 3;
    /** A second renderer loss within this time asks the user instead of reopening the page again. */
    private static final long RENDERER_RETRY_MS = 60_000;

    // Failure codes of core/model.blood.
    private static final int OTHER = 0;
    private static final int OFFLINE = 1;
    private static final int HOST_LOOKUP = 2;
    private static final int CONNECT = 3;
    private static final int TIMEOUT = 4;
    private static final int TLS = 5;
    private static final int REDIRECT_LOOP = 6;
    private static final int RENDERER = 7;
    private static final int WEBVIEW = 8;

    interface Events {
        void post(int code, String text);

        /** A page is now in view in place of the BloodView, or the BloodView is back. */
        void onFrontChanged(boolean web);
    }

    private final class Page implements WebShell.Listener {
        final long id;
        ServerAddress server;
        /** Null after the renderer is lost or when WebView is unavailable. */
        WebShell shell;
        /** What to load when {@link #shell} is created again. */
        String nextUrl;
        /** The page has been painted and holds no error. */
        boolean loaded;
        long lastRendererLoss = -RENDERER_RETRY_MS;

        Page(long id, ServerAddress server) {
            this.id = id;
            this.server = server;
        }

        @Override
        public boolean mayPrompt() {
            return current == this;
        }

        @Override
        public void onPageVisible() {
            loaded = true;
            if (current == this && !layer.isFront()) present();
        }

        @Override
        public void onPageError(int errorCode, String description) {
            loaded = false;
            if (current == this) fail(this, failure(errorCode), errorCode == WebViewClient.ERROR_UNKNOWN ? description : "");
            else events.post(NativeBridge.ON_PAGE_GONE, String.valueOf(id));
        }

        @Override
        public void onRendererGone(boolean crashed, String resumeUrl) {
            closeShell(this, false);
            nextUrl = resumeUrl;
            if (current != this) {
                pages.remove(id);
                events.post(NativeBridge.ON_PAGE_GONE, String.valueOf(id));
                return;
            }
            long now = SystemClock.elapsedRealtime();
            boolean repeated = now - lastRendererLoss < RENDERER_RETRY_MS;
            lastRendererLoss = now;
            if (crashed || repeated) fail(this, RENDERER, "");
            // Android reclaimed the renderer's memory, usually while the app was in the background.
            else if (resumed) load(this, resumeUrl);
            else reopenOnResume = true;
        }

        @Override
        public void onFileInput(ValueCallback<Uri[]> callback, WebChromeClient.FileChooserParams params) {
            filePicker.open(callback, params);
        }

        @Override
        public void onPermission(PermissionRequest request) {
            microphone.onRequest(request, server);
        }
    }

    private final Activity activity;
    private final WebLayer layer;
    private final Events events;
    private final FilePicker filePicker;
    private final MicrophoneGate microphone;
    private final Downloads downloads;
    private final HttpAuthPrompt httpAuth;
    /** Least recently opened page first. */
    private final Map<Long, Page> pages = new LinkedHashMap<>(8, 0.75f, true);
    /** The page that the user waits for or looks at. */
    private Page current;
    private boolean resumed;
    private boolean reopenOnResume;

    WebPages(Activity activity, WebLayer layer, FilePicker filePicker, MicrophoneGate microphone, Events events) {
        this.activity = activity;
        this.layer = layer;
        this.filePicker = filePicker;
        this.microphone = microphone;
        this.events = events;
        this.downloads = new Downloads(activity);
        this.httpAuth = new HttpAuthPrompt(activity);
    }

    /** Id of the server whose page covers the screen, or 0. */
    long frontId() {
        return current != null && layer.isFront() ? current.id : 0;
    }

    /**
     * Bring the page of a server to the front. A loaded page appears at once; `url` is loaded when there is
     * none, or when it carries a login credential.
     */
    void open(long id, String url) {
        ServerAddress server;
        try {
            server = ServerAddress.parse(url);
        } catch (ServerAddress.InvalidAddressException invalid) {
            events.post(NativeBridge.ON_PAGE_FAILED, id + "\n" + OTHER + "\n");
            return;
        }
        Page page = pages.get(id);
        boolean login = !server.entered().equals(server.base());
        if (page != null && page.loaded && page.shell != null && !login && page.server.base().equals(server.base())) {
            select(page);
            present();
            return;
        }
        if (page == null) {
            page = new Page(id, server);
            pages.put(id, page);
        }
        page.server = server;
        load(page, server.entered());
    }

    void retry(long id) {
        Page page = pages.get(id);
        // The page object is kept until the failure screen closes; a request that arrives later is stale.
        if (page == null) return;
        if (page.shell == null) {
            load(page, page.nextUrl == null ? page.server.base() : page.nextUrl);
            return;
        }
        select(page);
        page.shell.setVisible(true);
        events.post(NativeBridge.ON_PAGE_LOADING, String.valueOf(id));
        page.shell.retry();
    }

    void reload(long id) {
        Page page = pages.get(id);
        if (page == null || page.shell == null) return;
        select(page);
        page.loaded = false;
        page.shell.onResume();
        page.shell.setVisible(true);
        events.post(NativeBridge.ON_PAGE_LOADING, String.valueOf(id));
        page.shell.reload();
    }

    /** The user left the connecting or failure screen. */
    void cancel(long id) {
        Page page = pages.get(id);
        if (page == null || page == current && layer.isFront()) return;
        close(id, false);
        events.post(NativeBridge.ON_PAGE_GONE, String.valueOf(id));
    }

    void close(long id, boolean clearCache) {
        Page page = pages.remove(id);
        if (page == null) return;
        closeShell(page, clearCache);
        if (current == page) current = null;
    }

    /** System Back while a page is in front: one step back in the page, or back to the server list. */
    void back() {
        if (current != null && current.shell != null && current.shell.canGoBack()) current.shell.goBack();
        else leave();
    }

    /** A native screen takes over from the page. Unlike {@link #back}, this posts no event: Blood asked for it. */
    void hide() {
        Page page = current;
        if (page == null) return;
        current = null;
        if (layer.isFront()) {
            WebShell.flushCookies();
            hideLayer();
        }
        rest(page);
    }

    void onResume() {
        resumed = true;
        if (current == null) return;
        if (current.shell != null) {
            current.shell.onResume();
        } else if (reopenOnResume) {
            load(current, current.nextUrl);
        }
        reopenOnResume = false;
    }

    void onPause() {
        resumed = false;
        if (current == null || current.shell == null) return;
        // Android's microphone prompt pauses this activity while the page stays in view. DSH drops a voice
        // request when its page is hidden, and pausing the WebView hides the page.
        if (microphone.isRequesting()) WebShell.flushCookies();
        else current.shell.onPause();
    }

    /** The app left the screen, possibly while the microphone prompt kept the page active in onPause(). */
    void onStop() {
        if (current != null && current.shell != null) current.shell.onPause();
    }

    void destroy() {
        filePicker.cancel();
        microphone.cancel();
        for (Page page : new ArrayList<>(pages.values())) closeShell(page, false);
        pages.clear();
        current = null;
        httpAuth.cancel();
        downloads.close();
    }

    private void load(Page page, String url) {
        select(page);
        if (layer.isFront()) hideLayer();
        page.loaded = false;
        page.nextUrl = url;
        events.post(NativeBridge.ON_PAGE_LOADING, String.valueOf(page.id));
        if (page.shell == null) {
            evict();
            try {
                page.shell = new WebShell(activity, layer, downloads, httpAuth, page);
            } catch (RuntimeException unavailable) {
                // Android throws different unchecked types for a missing, disabled or updating provider.
                Log.e(TAG, "WebView could not be created", unavailable);
                fail(page, WEBVIEW, "");
                return;
            }
        }
        page.nextUrl = null;
        page.shell.onResume();
        page.shell.setVisible(true);
        page.shell.open(page.server, url);
    }

    /** Make `page` the one that the user waits for, and put all others to rest. */
    private void select(Page page) {
        current = page;
        reopenOnResume = false;
        for (Page other : pages.values()) if (other != page) rest(other);
    }

    private static void rest(Page page) {
        if (page.shell == null) return;
        page.shell.onPause();
        page.shell.setVisible(false);
    }

    /** Put the page of `current` in view. Blood learns of it at once, not at the end of an animation. */
    private void present() {
        Page page = current;
        page.shell.onResume();
        page.shell.setVisible(true);
        layer.show();
        events.onFrontChanged(true);
        page.shell.focus();
        events.post(NativeBridge.ON_PAGE_SHOWN, String.valueOf(page.id));
    }

    /** Go back to the native screens and tell Blood. */
    void leave() {
        Page page = current;
        if (page == null) return;
        // The page stays loaded, so tapping its server shows it again without a new sign-in.
        events.post(NativeBridge.ON_PAGE_LEFT, String.valueOf(page.id));
        current = null;
        WebShell.flushCookies();
        hideLayer();
        rest(page);
    }

    private void hideLayer() {
        layer.hide();
        events.onFrontChanged(false);
    }

    private void fail(Page page, int failure, String detail) {
        events.post(NativeBridge.ON_PAGE_FAILED, page.id + "\n" + failure + "\n" + detail);
        if (page.shell != null) page.shell.setVisible(false);
        if (layer.isFront()) hideLayer();
    }

    private void evict() {
        List<Page> warm = new ArrayList<>();
        for (Page page : pages.values()) if (page.shell != null && page != current) warm.add(page);
        for (int i = 0; i <= warm.size() - MAX_WARM; i++) {
            Page oldest = warm.get(i);
            close(oldest.id, false);
            events.post(NativeBridge.ON_PAGE_GONE, String.valueOf(oldest.id));
        }
    }

    private void closeShell(Page page, boolean clearCache) {
        if (page == current) {
            filePicker.cancel();
            microphone.cancel();
        }
        page.loaded = false;
        if (page.shell == null) return;
        if (clearCache) page.shell.destroyAndClearCache();
        else page.shell.destroy();
        page.shell = null;
    }

    private int failure(int errorCode) {
        ConnectivityManager network = activity.getSystemService(ConnectivityManager.class);
        if (network != null && network.getActiveNetwork() == null) return OFFLINE;
        switch (errorCode) {
            case WebViewClient.ERROR_HOST_LOOKUP:
                return HOST_LOOKUP;
            case WebViewClient.ERROR_CONNECT:
            case WebViewClient.ERROR_IO:
                return CONNECT;
            case WebViewClient.ERROR_TIMEOUT:
                return TIMEOUT;
            case WebViewClient.ERROR_FAILED_SSL_HANDSHAKE:
                return TLS;
            case WebViewClient.ERROR_REDIRECT_LOOP:
                return REDIRECT_LOOP;
            default:
                return OTHER;
        }
    }
}
