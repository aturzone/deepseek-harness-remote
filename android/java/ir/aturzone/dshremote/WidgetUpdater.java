package ir.aturzone.dshremote;

import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.net.ConnectivityManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.Collections;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Keeps the home-screen widgets like the Store: it saves the snapshot and draws the widgets on a thread of its own.
 * It does nothing while no widget is placed. It never starts the web view or Blood, so a widget can be drawn and
 * refreshed while the app is closed.
 */
final class WidgetUpdater {
    /** Android stops a receiver in the foreground after 10 seconds. */
    private static final long RECEIVER_MS = 8_500;
    private static final Class<?>[] PROVIDERS = {WidgetServer.class, WidgetRecent.class, WidgetActions.class};

    private static WidgetUpdater instance;

    private final Context app;
    private final Store store;
    private final CookieFiles cookies;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "DshWidgets");
        thread.setDaemon(true);
        return thread;
    });

    // Only on the worker.
    private final WidgetSnapshot.Plan plan = new WidgetSnapshot.Plan();
    private final WidgetSnapshot.UpdateGate gate = new WidgetSnapshot.UpdateGate();
    private ScheduledFuture<?> planned;

    private WidgetUpdater(Context context) {
        app = context.getApplicationContext();
        cookies = CookieFiles.of(app);
        store = Store.get(app);
        store.addListener(new Store.Listener() {
            @Override public void onChanged(long serverId) { change(false); }

            @Override public void onServers() { change(true); }

            @Override public void onKvChanged(String key) {
                if (Store.KEY_ACTIVE_SERVER.equals(key) || Store.KEY_APPEARANCE.equals(key)) change(true);
            }
        });
        Settings.get(app).addListener(key -> {
            if (Settings.KEY_WIDGET_HIDE_TITLES.equals(key)) change(true);
        });
    }

    /** Main thread. From this call on, the widgets follow every change of the Store. */
    static WidgetUpdater get(Context context) {
        if (instance == null) instance = new WidgetUpdater(context);
        return instance;
    }

    /** The saved Book is in the Store, or will be before anything that is asked from the Store now. */
    void start() { store.settled(() -> change(true)); }

    /** A receiver was asked to draw. Draw everything, and read the current server when it is time for that. */
    void update(BroadcastReceiver.PendingResult result) {
        Runnable finish = finish(result, () -> {});
        ready(() -> draw(() -> {
            long server = currentNative();
            if (server == 0 || offline() || !WidgetSync.begin(server, false, SystemClock.elapsedRealtime())) {
                finish.run();
            } else {
                read(server, false, finish);
            }
        }));
    }

    /** The user asked for the sessions of a server. */
    void refresh(long serverId, BroadcastReceiver.PendingResult result) {
        Runnable finish = finish(result, () -> {
            // The answer is still used if it comes later and Android let the process live.
            if (!WidgetSync.running(serverId)) return;
            WidgetSync.hide(serverId);
            draw(() -> {});
        });
        ready(() -> {
            boolean known = false;
            for (WidgetSnapshot.ServerData server : store.widgetData().servers) {
                known |= server.id == serverId && server.opensNative;
            }
            if (known && WidgetSync.begin(serverId, true, SystemClock.elapsedRealtime())) {
                draw(() -> {});
                read(serverId, true, finish);
            } else {
                draw(finish);
            }
        });
    }

    /** The last widget of a kind was removed. The snapshot has session titles, so it goes with the last widget. */
    void removed(BroadcastReceiver.PendingResult result) {
        Runnable finish = finish(result, () -> {});
        run(() -> {
            if (!placed()) WidgetSnapshot.delete(app);
            finish.run();
        });
    }

    /** Run on the main thread once the Store has the saved Book. */
    private void ready(Runnable task) {
        store.mirrorBook(app.getSharedPreferences(Store.BOOK_PREFERENCES, Context.MODE_PRIVATE)
                .getString(Store.KEY_BOOK, ""));
        store.settled(task);
    }

    /** Finish the receiver once: when the work is done, or before Android stops it. */
    private Runnable finish(BroadcastReceiver.PendingResult result, Runnable late) {
        AtomicBoolean done = new AtomicBoolean();
        Runnable end = () -> {
            if (done.compareAndSet(false, true) && result != null) result.finish();
        };
        main.postDelayed(() -> {
            if (done.get()) return;
            late.run();
            run(end);
        }, RECEIVER_MS);
        return end;
    }

    private long currentNative() {
        WidgetSnapshot.Data data = store.widgetData();
        for (WidgetSnapshot.ServerData server : data.servers) {
            if (server.id == data.currentId && server.opensNative) return server.id;
        }
        return 0;
    }

    private boolean offline() { return app.getSystemService(ConnectivityManager.class).getActiveNetwork() == null; }

    /** Main thread, after {@link WidgetSync#begin} returned true. */
    private void read(long serverId, boolean manual, Runnable finish) {
        String base = "";
        for (Store.ServerInfo server : store.cachedServers()) if (server.id == serverId) base = server.base;
        String saved = base;
        store.requestAddress(serverId, saved, address -> {
            Thread reader = new Thread(contained(() -> {
                try {
                    WidgetFetch answer = WidgetFetch.run(serverId, address, cookies.file(serverId, saved),
                            System::currentTimeMillis);
                    if (answer.batch != null) store.apply(serverId, saved, Collections.singletonList(answer.batch));
                    if (!answer.secureBase.isEmpty()) store.setSecureBase(serverId, saved, answer.secureBase);
                    boolean lost = answer.batch == null && offline();
                    // Without a network nothing is known about the server. Only an answer to the user says so.
                    if (!lost || manual) {
                        store.setSyncState(serverId, saved, lost ? SessionSync.OFFLINE : answer.state,
                                lost ? HarnessFailure.OFFLINE : answer.failure);
                    }
                } finally {
                    WidgetSync.end(serverId);
                    store.settled(() -> draw(finish));
                }
            }), "DshWidgetRead");
            reader.setDaemon(true);
            reader.start();
        });
    }

    private void change(boolean atOnce) {
        run(() -> {
            plan.change(SystemClock.elapsedRealtime(), atOnce);
            if (planned != null) planned.cancel(false);
            planned = worker.schedule(contained(this::rebuild),
                    plan.delayMs(SystemClock.elapsedRealtime(), gate), TimeUnit.MILLISECONDS);
        });
    }

    /** Draw the widgets if the snapshot is not the one they show. */
    private void rebuild() {
        boolean atOnce = plan.immediate();
        plan.done();
        if (!placed()) return;
        String next = WidgetSnapshot.build(store);
        String hash = WidgetSnapshot.hash(next);
        long now = SystemClock.elapsedRealtime();
        if (!gate.shouldUpdate(hash, now, atOnce)) return;
        show(next, hash, now);
    }

    /** Draw the widgets now, also when only the time passed, and then run {@code after}. */
    private void draw(Runnable after) {
        run(() -> {
            try {
                if (!placed()) return;
                String next = WidgetSnapshot.build(store);
                show(next, WidgetSnapshot.hash(next), SystemClock.elapsedRealtime());
            } finally {
                main.post(after);
            }
        });
    }

    private void show(String snapshot, String hash, long now) {
        if (WidgetSnapshot.write(app, snapshot)) gate.markUpdated(hash, now);
        WidgetRenderer.updateAll(app);
    }

    private boolean placed() {
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        if (manager == null) return false;
        for (Class<?> provider : PROVIDERS) {
            if (manager.getAppWidgetIds(new ComponentName(app, provider)).length > 0) return true;
        }
        return false;
    }

    private void run(Runnable task) { worker.execute(contained(task)); }

    /** The launcher, a full disk or an odd answer of a server can fail. The app must not stop for a widget. */
    private static Runnable contained(Runnable task) {
        return () -> {
            try {
                task.run();
            } catch (RuntimeException failed) {
                // The next change or update tries again.
            }
        };
    }
}
