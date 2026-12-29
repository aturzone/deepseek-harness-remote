package ir.aturzone.dshremote;

import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;

/** Hooks the WebView host offers to the page bridge (WS4) and asset store (WS5). */
interface PageHooks {
    void onDocumentStart(WebView web, long serverId, ServerAddress server, String url);

    void onCommitted(WebView web, long serverId, ServerAddress server, String url);

    void onFinished(WebView web, long serverId, ServerAddress server, String url);

    WebResourceResponse intercept(long serverId, ServerAddress server, WebResourceRequest request);

    void onClosed(long serverId);
}
