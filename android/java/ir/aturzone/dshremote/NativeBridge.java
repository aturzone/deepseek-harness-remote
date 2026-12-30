package ir.aturzone.dshremote;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebView;
import java.nio.charset.StandardCharsets;

/**
 * The calls that the Blood code makes through app/native/bridge.c. They arrive on BloodView's thread. The
 * numbers are shared with app/host.blood and core/model.blood. Later numbers are in {@link Contract}.
 */
final class NativeBridge {
    static final int OPEN = 1;
    static final int CLOSE = 2;
    static final int CLOSE_CLEAR_HOST = 3;
    static final int CLOSE_CLEAR_ALL = 4;
    static final int RETRY = 5;
    static final int RELOAD = 6;
    static final int CANCEL = 7;
    static final int SCAN = 8;
    static final int PASTE = 9;
    static final int BROWSER = 10;
    private static final int SAVE = 11;

    private static final int READ_SERVERS = 1;
    private static final int READ_VERSION = 2;
    private static final int READ_WEB_VERSION = 3;
    private static final int READ_LOCK = 8;

    /** Codes of the events that Android posts to Blood. */
    static final int ON_SCANNED = 1;
    static final int ON_SCAN_FAILED = 2;
    static final int ON_PASTED = 3;
    static final int ON_PAGE_LOADING = 4;
    static final int ON_PAGE_SHOWN = 5;
    static final int ON_PAGE_FAILED = 6;
    static final int ON_PAGE_LEFT = 7;
    static final int ON_PAGE_GONE = 8;
    static final int ON_REOPEN = 9;

    private static final String PREFERENCES = Store.BOOK_PREFERENCES;
    private static final String KEY_BOOK = Store.KEY_BOOK;

    /** Runs requests on the main thread. */
    interface Host {
        void onRequest(int op, long id, String a, String b);

        /** The app lock can have changed with the settings. */
        void onLockSetting();
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Context app;
    /** Main thread only. */
    private static Host host;

    private NativeBridge() {}

    /** Must run before BloodView attaches, because Blood reads the saved list when it opens. */
    static void attach(Context context, Host receiver) {
        app = context.getApplicationContext();
        host = receiver;
        CookieFiles.of(app);
        Store.get(app).mirrorBook(Store.savedBook(app));
        useHiddenTitles(Store.parseBook(Store.savedBook(app)));
        WidgetUpdater.get(app).start();
    }

    static void detach(Host receiver) {
        if (host == receiver) host = null;
    }

    /** Called from bridge.c. */
    static void request(int op, long id, byte[] a, byte[] b) {
        String first = text(a);
        String second = text(b);
        if (op == SAVE) {
            preferences().edit().putString(KEY_BOOK, first).apply();
            Store.get(app).mirrorBook(first);
            Store.ParsedBook book = Store.parseBook(first);
            useHiddenTitles(book);
            LockState lock = AppLock.of(app);
            if (!book.valid || book.lock == lock.enabled()) return;
            lock.setEnabled(book.lock);
            MAIN.post(() -> {
                if (host != null) host.onLockSetting();
            });
            return;
        }
        MAIN.post(() -> {
            if (host != null) host.onRequest(op, id, first, second);
        });
    }

    /** Called from bridge.c. Returns null when there is no value. */
    static byte[] read(int key) {
        String value;
        switch (key) {
            case READ_SERVERS:
                value = preferences().getString(KEY_BOOK, null);
                break;
            case READ_VERSION:
                value = versionName();
                break;
            case READ_WEB_VERSION:
                PackageInfo provider = WebView.getCurrentWebViewPackage();
                value = provider == null ? null : provider.versionName;
                break;
            case READ_LOCK:
                value = AppLock.of(app).locked() ? "locked" : "open";
                break;
            default:
                value = null;
        }
        return value == null ? null : value.getBytes(StandardCharsets.UTF_8);
    }

    /** Give the widgets the choice of the user. A Book from before the choice existed changes nothing. */
    private static void useHiddenTitles(Store.ParsedBook book) {
        Boolean hide = book.titlesHidden();
        if (hide != null && hide != Settings.get(app).widgetHideTitles()) Settings.get(app).setWidgetHideTitles(hide);
    }

    private static SharedPreferences preferences() {
        return app.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    private static String versionName() {
        try {
            return app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String text(byte[] utf8) {
        return new String(utf8, StandardCharsets.UTF_8);
    }
}
