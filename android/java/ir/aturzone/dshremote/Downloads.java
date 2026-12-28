package ir.aturzone.dshremote;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.MimeTypeMap;
import android.webkit.URLUtil;
import android.webkit.WebView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Saves server files with DownloadManager, and files that DSH creates in the page with PageDownload. */
final class Downloads {
    private static final String TAG = "DshRemote";

    private final Activity activity;
    private final String pageScript;
    private final ExecutorService files = Executors.newSingleThreadExecutor();
    /** Running page downloads and the page that each one reads from. */
    private final Map<PageDownload, WebView> active = new HashMap<>();

    Downloads(Activity activity) {
        this.activity = activity;
        this.pageScript = readScript(activity);
    }

    /** Let the page remember file names and bytes when a save link is clicked. Safe to repeat. */
    void prepare(WebView page) {
        page.evaluateJavascript(pageScript, null);
    }

    /**
     * @param readInPage whether only the page's own network session can fetch the URL, because the server
     *     asked for HTTP authentication that DownloadManager does not have.
     */
    void start(WebView page, ServerAddress server, String url, String userAgent, String disposition,
            String mimeType, boolean readInPage) {
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (scheme.equals("blob") || scheme.equals("data")) {
            readFromPage(page, url, defaultName(mimeType));
        } else if (!LinkPolicy.isWeb(scheme)) {
            toast(R.string.download_unsupported);
        } else {
            String guessed = FileNames.safe(URLUtil.guessFileName(url, disposition, mimeType), defaultName(mimeType));
            if (readInPage) readFromPage(page, url, guessed);
            else enqueue(server, uri, userAgent, mimeType, guessed);
        }
    }

    /** Stop reading from a page that is about to be destroyed. */
    void abortPageDownloads(WebView page) {
        active.entrySet().removeIf(entry -> {
            if (entry.getValue() != page) return false;
            entry.getKey().abort();
            return true;
        });
    }

    /** Call after every page has been destroyed. */
    void close() {
        // Queued work, including deletion of partial files, still runs.
        files.shutdown();
    }

    private void readFromPage(WebView page, String url, String fallbackName) {
        toast(R.string.download_saving);
        // The application context: the last file step may run after the activity is gone.
        Context context = activity.getApplicationContext();
        PageDownload download = new PageDownload(context, page, files, fallbackName, (finished, name) -> {
            active.remove(finished);
            if (name == null) toast(R.string.download_failed);
            else Toast.makeText(activity, activity.getString(R.string.download_saved, name), Toast.LENGTH_LONG).show();
        });
        active.put(download, page);
        download.start(pageScript, url);
    }

    private void enqueue(ServerAddress server, Uri uri, String userAgent, String mimeType, String name) {
        DownloadManager manager = activity.getSystemService(DownloadManager.class);
        try {
            if (manager == null) throw new IllegalStateException("DownloadManager is unavailable");
            DownloadManager.Request request = new DownloadManager.Request(uri)
                    .setTitle(name)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            if (mimeType != null && !mimeType.isEmpty()) request.setMimeType(mimeType);
            if (userAgent != null) request.addRequestHeader("User-Agent", userAgent);
            // DownloadManager repeats headers after redirects, so only the DSH host receives cookies.
            String cookies = server.isServerHost(uri.getHost())
                    ? CookieManager.getInstance().getCookie(uri.toString()) : null;
            if (cookies != null) request.addRequestHeader("Cookie", cookies);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            } else {
                // Without a storage permission, Android 9 allows only the app's own directory.
                request.setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, name);
            }
            manager.enqueue(request);
            toast(R.string.download_started);
        } catch (IllegalArgumentException | IllegalStateException | SecurityException rejected) {
            // Thrown for a malformed URL, unavailable storage, or a disabled Downloads provider.
            Log.w(TAG, "DownloadManager rejected the download", rejected);
            toast(R.string.download_failed);
        }
    }

    private static String defaultName(String mimeType) {
        String type = mimeType == null ? "" : mimeType.split(";", 2)[0].trim();
        String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(type);
        return "dsh-file." + (extension == null ? "bin" : extension);
    }

    private void toast(int message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }

    private static String readScript(Context context) {
        try (InputStream input = context.getResources().openRawResource(R.raw.page_downloads)) {
            ByteArrayOutputStream text = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int count; (count = input.read(buffer)) > 0; ) text.write(buffer, 0, count);
            return new String(text.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException damagedApk) {
            throw new IllegalStateException(damagedApk);
        }
    }
}
