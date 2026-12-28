package ir.aturzone.dshremote;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.webkit.WebView;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * Saves a file that only the page can read, by polling res/raw/page_downloads.js piece by piece. Page
 * calls run on the main thread and file writes on the download thread; one step is active at a time.
 */
final class PageDownload {
    interface Listener {
        /** Called once on the main thread, unless the download was aborted; name is null after a failure. */
        void onFinished(PageDownload download, String name);
    }

    private static final String TAG = "DshRemote";
    private static final long POLL_MS = 40;
    private static final long STALL_MS = 120_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context context;
    private final WebView page;
    private final ExecutorService files;
    private final String fallbackName;
    private final Listener listener;
    private final String id = UUID.randomUUID().toString();
    private long lastProgress = SystemClock.elapsedRealtime();
    /** Main thread only; stops page calls and callbacks. */
    private boolean ended;
    private String name;
    /** Download thread only. */
    private DownloadSink sink;

    PageDownload(Context context, WebView page, ExecutorService files, String fallbackName, Listener listener) {
        this.context = context;
        this.page = page;
        this.files = files;
        this.fallbackName = fallbackName;
        this.listener = listener;
    }

    void start(String script, String url) {
        page.evaluateJavascript(script, null);
        page.evaluateJavascript(call("open", JSONObject.quote(id) + "," + JSONObject.quote(url)), answer -> read());
    }

    /** Stop without a callback and delete the partial file. */
    void abort() {
        if (ended) return;
        ended = true;
        files.execute(this::discard);
    }

    private void read() {
        if (!ended) page.evaluateJavascript(call("read", JSONObject.quote(id)), this::onAnswer);
    }

    private void onAnswer(String json) {
        if (ended) return;
        String answer = decode(json);
        char kind = answer.isEmpty() ? 'X' : answer.charAt(0);
        String payload = answer.isEmpty() ? "" : answer.substring(1);
        switch (kind) {
            case 'W':
                if (SystemClock.elapsedRealtime() - lastProgress > STALL_MS) fail("The page stopped answering", null);
                else main.postDelayed(this::read, POLL_MS);
                return;
            case 'M':
                name = FileNames.safe(suggestedName(payload), fallbackName);
                run(() -> sink = DownloadSink.create(context, name), this::read);
                return;
            case 'C':
                run(() -> sink.write(Base64.decode(payload, Base64.DEFAULT)), this::read);
                return;
            case 'D':
                run(() -> {
                    sink.commit();
                    sink = null;
                }, () -> finish(name));
                return;
            default:
                // E: the page could not read the file. X or null: the page was replaced by another one.
                fail("The page could not provide the file", null);
        }
    }

    private interface FileStep {
        void run() throws IOException;
    }

    private void run(FileStep step, Runnable next) {
        files.execute(() -> {
            try {
                step.run();
            } catch (IOException | IllegalArgumentException | SecurityException failure) {
                // IllegalArgumentException: the piece is not base64. SecurityException: storage was refused.
                main.post(() -> fail("Saving failed", failure));
                return;
            }
            main.post(() -> {
                if (ended) return;
                lastProgress = SystemClock.elapsedRealtime();
                next.run();
            });
        });
    }

    private void fail(String reason, Exception cause) {
        if (ended) return;
        Log.w(TAG, "Page download failed: " + reason, cause);
        page.evaluateJavascript(call("close", JSONObject.quote(id)), null);
        files.execute(this::discard);
        finish(null);
    }

    private void finish(String savedName) {
        if (ended) return;
        ended = true;
        listener.onFinished(this, savedName);
    }

    private void discard() {
        if (sink != null) sink.abort();
        sink = null;
    }

    private static String call(String method, String arguments) {
        return "window.__dshRemoteDownloads?window.__dshRemoteDownloads." + method + "(" + arguments + "):'X'";
    }

    /** evaluateJavascript answers with the JSON form of the returned value. */
    private static String decode(String json) {
        if (json == null) return "";
        try {
            Object value = new JSONTokener(json).nextValue();
            return value instanceof String ? (String) value : "";
        } catch (JSONException malformed) {
            return "";
        }
    }

    private static String suggestedName(String meta) {
        try {
            return new JSONObject(meta).optString("name");
        } catch (JSONException malformed) {
            return "";
        }
    }
}
