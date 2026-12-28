package ir.aturzone.dshremote;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.HttpAuthHandler;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * Owns the WebView that shows one DSH server, and the short-lived WebViews that receive its new-window
 * requests. A WebView never outlives a lost renderer: {@link WebPages} destroys this object and creates
 * another one.
 */
final class WebShell {
    /** All methods are called on the main thread. */
    interface Listener {
        /** Whether the page is in front, so that it may open a dialog. */
        boolean mayPrompt();

        /** The page has painted or finished loading without an error. */
        void onPageVisible();

        /** The main page failed; errorCode is a WebViewClient.ERROR_* value. */
        void onPageError(int errorCode, String description);

        /** The renderer is gone; the listener must call {@link #destroy()}. */
        void onRendererGone(boolean crashed, String resumeUrl);

        void onFileInput(ValueCallback<Uri[]> callback, WebChromeClient.FileChooserParams params);

        void onPermission(PermissionRequest request);
    }

    /** DSH opens at most one sign-in window at a time; older idle windows are closed. */
    private static final int MAX_WINDOWS = 3;

    private final Activity activity;
    private final Listener listener;
    private final Downloads downloads;
    private final HttpAuthPrompt httpAuth;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final WebView web;
    private final List<WebView> windows = new ArrayList<>();

    private ServerAddress server;
    /** Latest main-page URL that was asked for, whether or not it has loaded. */
    private String requestedUrl;
    /** URL of the page that is showing. */
    private String pageUrl;
    /** Latest DSH page, for reopening after the renderer is lost. */
    private String lastServerUrl;
    /** URL that failed; set until another main-page load starts. */
    private String failedUrl;
    /** A main-page load has been requested and no page has replaced the current one yet. */
    private boolean navigating;
    /** The WebView holds a page that loaded, not an error page. */
    private boolean pageAlive;
    private boolean leftForSignIn;
    private boolean paused;
    private boolean destroyed;
    /** The committed page has real content, so showing it cannot reveal a blank white canvas. */
    private boolean contentReady;
    /** onPageFinished ran for this page; a truly blank page is shown after a short grace period. */
    private boolean pageFinished;
    private long pageFinishedAtMs;

    private static final String CONTENT_READY_JS =
            "(function(){try{var b=document.body;if(!b)return false;"
                    + "var t=(b.innerText||'').trim();if(t.length>0)return true;"
                    + "return !!(b.querySelector('input,button,textarea,select,canvas,video,iframe,img,svg'));"
                    + "}catch(e){return false}})()";

    /** Throws a RuntimeException when no usable WebView provider is installed. */
    WebShell(Activity activity, FrameLayout container, Downloads downloads, HttpAuthPrompt httpAuth,
            Listener listener) {
        this.activity = activity;
        this.downloads = downloads;
        this.httpAuth = httpAuth;
        this.listener = listener;
        WebView.setWebContentsDebuggingEnabled(false);
        web = new WebView(activity);
        web.setBackgroundColor(activity.getColor(R.color.background));
        configure(web);
        web.getSettings().setSupportMultipleWindows(true);
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new PageClient());
        web.setWebChromeClient(new PageChrome());
        web.setDownloadListener((url, userAgent, disposition, mimeType, length) ->
                download(url, userAgent, disposition, mimeType));
        web.setVisibility(View.INVISIBLE);
        container.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Load a URL of this server; only the port, scheme or path may differ from the previous server. */
    void open(ServerAddress target, String url) {
        server = target;
        load(url);
    }

    void focus() {
        web.requestFocus();
    }

    /** Repeat the load that failed, including a login link that has not reached the server yet. */
    void retry() {
        load(requestedUrl);
    }

    void reload() {
        failedUrl = null;
        navigating = true;
        web.reload();
    }

    boolean canGoBack() {
        return web.canGoBack();
    }

    void goBack() {
        failedUrl = null;
        navigating = true;
        web.goBack();
    }

    /** A page must be visible to report its first paint. Hidden pages draw nothing. */
    void setVisible(boolean visible) {
        // Give the front WebView's renderer the main-thread priority it needs for smooth panels;
        // hidden warm pages stay bound so they do not compete with the visible one.
        web.setRendererPriorityPolicy(
                visible ? WebView.RENDERER_PRIORITY_IMPORTANT : WebView.RENDERER_PRIORITY_BOUND, false);
        web.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
    }

    /** Pause the page and report it to DSH as hidden. Does nothing while the page is paused. */
    void onPause() {
        if (paused) return;
        paused = true;
        // Pauses media and rendering only. Timers and sockets keep running, so DSH stays connected for as
        // long as Android lets the process run.
        web.onPause();
        flushCookies();
    }

    /** Undo {@link #onPause()}. Does nothing while the page is not paused. */
    void onResume() {
        if (!paused) return;
        paused = false;
        web.onResume();
    }

    static void flushCookies() {
        CookieManager.getInstance().flush();
    }

    void destroy() {
        if (destroyed) return;
        destroyed = true;
        downloads.abortPageDownloads(web);
        if (listener.mayPrompt()) httpAuth.cancel();
        for (WebView window : windows) window.destroy();
        windows.clear();
        ViewGroup parent = (ViewGroup) web.getParent();
        if (parent != null) parent.removeView(web);
        web.setWebChromeClient(null);
        web.setDownloadListener(null);
        web.destroy();
    }

    void destroyAndClearCache() {
        // Keep the HTTP cache. DSH's client scripts are immutable and several megabytes; clearing
        // the shared WebView cache when one server is removed would make slow networks download
        // every other server's UI again. Cookies are cleared by the caller when required.
        web.clearHistory();
        destroy();
    }

    private void load(String url) {
        failedUrl = null;
        requestedUrl = url;
        navigating = true;
        web.loadUrl(url);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private static void configure(WebView view) {
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        // DSH starts read-aloud after a network request, when the tap no longer counts as a gesture.
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSafeBrowsingEnabled(true);
        settings.setGeolocationEnabled(false);
        settings.setAllowFileAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        // Chosen upload files arrive as content: URIs.
        settings.setAllowContentAccess(true);
    }

    private void download(String url, String userAgent, String disposition, String mimeType) {
        if (destroyed) return;
        // The load became a file, so the previous page, if any, stays and the loading panel must go.
        navigating = false;
        if (pageAlive) listener.onPageVisible();
        else reportError(WebViewClient.ERROR_UNKNOWN, "the address is a file", requestedUrl);
        boolean readInPage = httpAuth.usedFor(Uri.parse(url).getHost());
        downloads.start(web, server, url, userAgent, disposition, mimeType, readInPage);
    }

    private boolean onSignInHost() {
        if (pageUrl == null) return false;
        Uri page = Uri.parse(pageUrl);
        return LinkPolicy.isWeb(page.getScheme()) && !server.isServerHost(page.getHost());
    }

    private void prepareDownloads() {
        if (failedUrl == null && !onSignInHost()) downloads.prepare(web);
    }

    private String resumeUrl() {
        return lastServerUrl == null || ServerAddress.isLoginLink(lastServerUrl) ? server.base() : lastServerUrl;
    }

    private void reportError(int errorCode, String description, String url) {
        failedUrl = url;
        requestedUrl = url;
        navigating = false;
        listener.onPageError(errorCode, description);
    }

    private void openWindow(Message result) {
        while (windows.size() >= MAX_WINDOWS) windows.remove(0).destroy();
        WebView window = new WebView(activity);
        configure(window);
        window.setWebViewClient(new WindowClient());
        window.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onCloseWindow(WebView closing) {
                closeWindow(closing);
            }
        });
        window.setDownloadListener((url, userAgent, disposition, mimeType, length) -> {
            closeWindow(window);
            download(url, userAgent, disposition, mimeType);
        });
        windows.add(window);
        ((WebView.WebViewTransport) result.obj).setWebView(window);
        result.sendToTarget();
    }

    /** Forget the window now, but destroy it later: this runs inside the window's own callbacks. */
    private void closeWindow(WebView window) {
        if (windows.remove(window)) main.post(window::destroy);
    }

    /** Page of the DSH server and of the sign-in pages that the server redirects to. */
    private final class PageClient extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            if (!request.isForMainFrame()) {
                LinkPolicy.Action action = LinkPolicy.forFrame(url.getScheme());
                if (action == LinkPolicy.Action.STAY) return false;
                // A frame may not start other apps on its own.
                if (action == LinkPolicy.Action.OTHER_APP && request.hasGesture()) openApp(url);
                return true;
            }
            switch (LinkPolicy.forMainPage(server, url.getScheme(), url.getHost(), request.isRedirect(),
                    onSignInHost())) {
                case STAY:
                    failedUrl = null;
                    requestedUrl = url.toString();
                    navigating = true;
                    return false;
                case BROWSER:
                    flushCookies();
                    ExternalLinks.openBrowser(activity, url);
                    return true;
                case OTHER_APP:
                    openApp(url);
                    return true;
                default:
                    return true;
            }
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            // WebView also starts the error page of a failed load, under the failed URL.
            if (failedUrl != null && !failedUrl.equals(url)) failedUrl = null;
            navigating = false;
            pageUrl = url;
            contentReady = false;
            pageFinished = false;
            pageFinishedAtMs = 0L;
            if (onSignInHost()) leftForSignIn = true;
            prepareDownloads();
        }

        @Override
        public void onPageCommitVisible(WebView view, String url) {
            if (failedUrl != null) return;
            applyBootStyle(view);
            checkContent(view, url);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (failedUrl != null) return;
            pageAlive = true;
            // Repeated here because a script sent while the page was starting can be lost.
            prepareDownloads();
            if (leftForSignIn && !onSignInHost()) {
                // Back must not return from DSH to a finished sign-in page.
                leftForSignIn = false;
                view.clearHistory();
            }
            restyleGateway(view);
            applyPerformanceStyle(view, url);
            pageFinished = true;
            pageFinishedAtMs = SystemClock.elapsedRealtime();
            checkContent(view, url);
        }

        /**
         * WebView reports a first paint for the blank HTML shell long before a JavaScript app such as
         * DSH has anything on screen. Waiting for actual content keeps the native connecting screen
         * over the WebView, so the user never sees a white page that looks like a crash. A finished
         * but genuinely empty page is still shown after a short grace period.
         */
        private void checkContent(WebView view, String url) {
            if (destroyed || failedUrl != null || contentReady || url == null || !url.equals(pageUrl)) return;
            view.evaluateJavascript(CONTENT_READY_JS, value -> {
                if (destroyed || failedUrl != null || contentReady || url == null || !url.equals(pageUrl)) return;
                boolean ready = "true".equals(value);
                if (!ready && pageFinished && pageFinishedAtMs > 0L
                        && SystemClock.elapsedRealtime() - pageFinishedAtMs >= 1200L) {
                    ready = true;
                }
                if (ready) {
                    contentReady = true;
                    listener.onPageVisible();
                } else {
                    view.postDelayed(() -> checkContent(view, url), 300L);
                }
            });
        }

        /** Set the dark base before layout so no page transition can flash the browser's white canvas. */
        private void applyBootStyle(WebView view) {
            String js = "(function(){try{var h=document.documentElement;if(!h)return;"
                    + "h.style.colorScheme='dark';"
                    + "if(document.getElementById('dsh-remote-boot-style'))return;"
                    + "var s=document.createElement('style');s.id='dsh-remote-boot-style';"
                    + "s.textContent='html,body{background-color:#151517!important}';"
                    + "(document.head||h).appendChild(s);}catch(e){}})()";
            view.evaluateJavascript(js, null);
        }

        /**
         * DSH's desktop sidebar and panel motion is expensive on a phone WebView. The app keeps the
         * design but removes long CSS transitions and backdrop blur on the DSH origin; functional
         * spinners and the page's own JavaScript are untouched.
         */
        private void applyPerformanceStyle(WebView view, String url) {
            Uri uri = Uri.parse(url);
            if (!LinkPolicy.isWeb(uri.getScheme()) || !server.isServerHost(uri.getHost())) return;
            String css = "*{transition-duration:0.01s!important;transition-delay:0s!important;"
                    + "scroll-behavior:auto!important;backdrop-filter:none!important;"
                    + "-webkit-backdrop-filter:none!important}";
            String js = "(function(){try{if(document.getElementById('dsh-remote-perf-style'))return;"
                    + "var s=document.createElement('style');s.id='dsh-remote-perf-style';"
                    + "s.textContent='" + css + "';document.head.appendChild(s);}catch(e){}})()";
            view.evaluateJavascript(js, null);
        }

        /**
         * The access gateway in front of some DSH servers has its own sign-in form. DSH's native
         * pairing page follows it, so this only replaces that form's green button and blue focus
         * with the neutral DSH controls; it never changes fields, actions or credentials.
         */
        private void restyleGateway(WebView view) {
            String css = "html,body{background:#0B0C0F!important;color:#F3F5FA!important;"
                    + "font-family:system-ui,-apple-system,sans-serif!important}"
                    + "body{display:flex!important;align-items:center!important;justify-content:center!important}"
                    + ".card{background:#15171B!important;border:1px solid rgba(255,255,255,.08)!important;"
                    + "border-radius:20px!important;box-shadow:none!important}"
                    + "input{background:#1B1D22!important;border:1px solid rgba(255,255,255,.12)!important;"
                    + "color:#F9FAFB!important;border-radius:12px!important;outline:none!important}"
                    + "input:focus{border-color:rgba(255,255,255,.45)!important;"
                    + "box-shadow:0 0 0 3px rgba(255,255,255,.08)!important}"
                    + "button{background:#F9FAFB!important;color:#0B0C0F!important;border-radius:12px!important;"
                    + "font-weight:600!important;box-shadow:none!important}"
                    + "button:active{background:#D5D8DB!important}a{color:#F9FAFB!important}";
            String js = "(function(){try{var b=document.body;if(!b)return;"
                    + "var t=b.innerText||'';if(t.indexOf('Remote access')<0||t.indexOf('Stays signed in')<0)return;"
                    + "if(document.getElementById('dsh-remote-gateway-style'))return;"
                    + "var s=document.createElement('style');s.id='dsh-remote-gateway-style';"
                    + "s.textContent='" + css + "';document.head.appendChild(s);}catch(e){}})()";
            view.evaluateJavascript(js, null);
        }

        @Override
        public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
            // The only signal for a history step inside the page, which starts no new load.
            navigating = false;
            Uri visited = Uri.parse(url);
            if (server.isServerOrigin(visited.getScheme(), visited.getHost(), visited.getPort())) lastServerUrl = url;
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (!request.isForMainFrame()) return;
            String description = String.valueOf(error.getDescription());
            // The user or the page replaced this load with another one.
            if (description.contains("ERR_ABORTED")) return;
            pageAlive = false;
            reportError(error.getErrorCode(), description, request.getUrl().toString());
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            handler.cancel();
            // Older WebViews report no page error after a cancelled handshake. Subresources stay silent.
            Uri failed = Uri.parse(error.getUrl());
            String requestedHost = requestedUrl == null ? null : Uri.parse(requestedUrl).getHost();
            if (navigating && failed.getHost() != null && failed.getHost().equalsIgnoreCase(requestedHost)) {
                reportError(ERROR_FAILED_SSL_HANDSHAKE, "SSL error", requestedUrl);
            }
        }

        @Override
        public void onReceivedHttpAuthRequest(WebView view, HttpAuthHandler handler, String host, String realm) {
            String url = navigating || pageUrl == null ? requestedUrl : pageUrl;
            Uri page = Uri.parse(url == null ? server.base() : url);
            // Only the page itself may ask for a password, not an embedded resource of another host.
            boolean own = server.isServerHost(host) || host.equalsIgnoreCase(page.getHost());
            if (own && listener.mayPrompt()) {
                httpAuth.onChallenge(handler, host, realm, "https".equalsIgnoreCase(page.getScheme()));
            } else {
                handler.cancel();
            }
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            if (!destroyed) listener.onRendererGone(detail.didCrash(), resumeUrl());
            return true;
        }
    }

    private void openApp(Uri url) {
        flushCookies();
        ExternalLinks.openApp(activity, url);
    }

    private final class PageChrome extends WebChromeClient {
        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message result) {
            openWindow(result);
            return true;
        }

        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
            listener.onFileInput(callback, params);
            return true;
        }

        @Override
        public void onPermissionRequest(PermissionRequest request) {
            listener.onPermission(request);
        }

        @Override
        public boolean onConsoleMessage(ConsoleMessage message) {
            // Page messages can contain conversation text; keep them out of the system log.
            return true;
        }
    }

    /**
     * Window that is never shown. It exists because DSH opens an empty window during a tap and gives it
     * an address later; the first real address is routed and the window is closed.
     */
    private final class WindowClient extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return route(view, request.getUrl());
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            // Some first loads of a new window skip shouldOverrideUrlLoading.
            if (route(view, Uri.parse(url))) view.stopLoading();
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            // Without this answer Android ends the whole app when the shared renderer is lost.
            closeWindow(view);
            return true;
        }

        /** Returns whether the URL was taken away from the window. */
        private boolean route(WebView window, Uri url) {
            if (destroyed || !windows.contains(window)) return true;
            LinkPolicy.Action action =
                    LinkPolicy.forNewWindow(server, url.getScheme(), url.getHost(), url.getPort());
            if (action == LinkPolicy.Action.STAY) return false;
            closeWindow(window);
            switch (action) {
                case MAIN_PAGE:
                    load(url.toString());
                    break;
                case BROWSER:
                    flushCookies();
                    ExternalLinks.openBrowser(activity, url);
                    break;
                case OTHER_APP:
                    openApp(url);
                    break;
                case SAVE_FILE:
                    download(url.toString(), null, null, null);
                    break;
                default:
                    break;
            }
            return true;
        }
    }
}
