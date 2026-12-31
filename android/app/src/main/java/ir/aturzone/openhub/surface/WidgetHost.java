package ir.aturzone.openhub.surface;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.util.SizeF;
import android.widget.RemoteViews;
import ir.aturzone.openhub.HubActivity;
import ir.aturzone.openhub.R;
import ir.aturzone.openhub.bridge.Headless;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Router;
import ir.aturzone.openhub.store.Db;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Puts the pictures that headless Blood describes on the home screen. It tells Blood the sizes and what the phone is
 * like, and decides nothing about what a widget shows. Whatever fails, the launcher keeps the picture it has. All
 * work is on the thread {@code widget}, which ends when it has nothing to do.
 */
public final class WidgetHost extends AppWidgetProvider {
    /** A broadcast has ten seconds. */
    private static final long LONGEST_MILLIS = 8000;
    private static final long IDLE_SECONDS = 5;
    private static final ThreadPoolExecutor THREAD = new ThreadPoolExecutor(1, 1, IDLE_SECONDS, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), work -> new Thread(work, "widget"));
    /** What the next piece of work paints. Both are guarded by the set. */
    private static final Set<Integer> WAITING = new HashSet<>();
    private static boolean allWaiting;

    static {
        THREAD.allowCoreThreadTimeOut(true);
    }

    /** The sizes in which one widget is painted. */
    private static final class Places {
        final List<WidgetCodec.Size> sizes = new ArrayList<>();
        /** The launcher chooses by size. Otherwise the first is upright and the second, if there is one, sideways. */
        boolean bySize;

        void add(float width, float height) {
            if (!(width > 0) || !(height > 0) || sizes.size() == WidgetCodec.MOST_PLACES) return;
            WidgetCodec.Size next = new WidgetCodec.Size(side(width), side(height));
            if (!sizes.contains(next)) sizes.add(next);
        }

        private static int side(float dp) {
            return Math.max(1, Math.min(WidgetCodec.LARGEST, Math.round(dp * WidgetCodec.UNIT)));
        }

        @Override public boolean equals(Object other) {
            return other instanceof Places && ((Places) other).bySize == bySize && ((Places) other).sizes.equals(sizes);
        }

        @Override public int hashCode() {
            return sizes.hashCode();
        }
    }

    /** What one place shows: the same always, or one picture for each appearance of the phone. */
    private static final class Look {
        DisplayList always;
        DisplayList light;
        DisplayList dark;

        boolean complete() {
            return always != null ? light == null && dark == null : light != null && dark != null;
        }
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        broadcast(context, ids);
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        broadcast(context, id);
    }

    /** Paints every placed widget again. Any thread. */
    public static void refresh(Context context) {
        Context app = context.getApplicationContext();
        synchronized (WAITING) {
            if (allWaiting) return;
            allWaiting = true;
        }
        THREAD.execute(() -> paintWaiting(app));
    }

    private void broadcast(Context context, int... ids) {
        Context app = context.getApplicationContext();
        PendingResult result = goAsync();
        synchronized (WAITING) {
            for (int id : ids) WAITING.add(id);
        }
        THREAD.execute(() -> {
            try {
                paintWaiting(app);
            } finally {
                if (result != null) result.finish();
            }
        });
    }

    /** Takes everything that waits, so work that was queued behind it finds nothing left to do. */
    private static void paintWaiting(Context context) {
        boolean all;
        Set<Integer> wanted;
        synchronized (WAITING) {
            all = allWaiting;
            wanted = new HashSet<>(WAITING);
            allWaiting = false;
            WAITING.clear();
        }
        if (!all && wanted.isEmpty()) return;
        long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(LONGEST_MILLIS);
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            if (manager == null) return; // A phone without widgets.
            // Widgets of one size share a run. An id that is not ours is left out.
            Map<Places, List<Integer>> groups = new LinkedHashMap<>();
            for (int id : manager.getAppWidgetIds(new ComponentName(context, WidgetHost.class))) {
                if (!all && !wanted.contains(id)) continue;
                Places places = places(context, manager, id);
                if (!places.sizes.isEmpty()) groups.computeIfAbsent(places, key -> new ArrayList<>()).add(id);
            }
            for (Map.Entry<Places, List<Integer>> group : groups.entrySet()) {
                long left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime());
                if (left <= 0) return;
                try {
                    paint(context, manager, group.getKey(), group.getValue(), left);
                } catch (RuntimeException | OutOfMemoryError | LinkageError e) {
                    // Also these two: a widget must never end an app that is open. Not logged, because it could quote a payload. The other sizes still get their turn.
                }
            }
        } catch (RuntimeException e) {
            // The widget service is gone. There is nobody to paint for.
        }
    }

    private static Places places(Context context, AppWidgetManager manager, int id) {
        Places places = new Places();
        Bundle options = manager.getAppWidgetOptions(id);
        if (Build.VERSION.SDK_INT >= 31) {
            List<SizeF> sizes = options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
            if (sizes != null) {
                for (SizeF size : sizes) places.add(size.getWidth(), size.getHeight());
            }
            places.bySize = !places.sizes.isEmpty();
            if (places.bySize) return places;
        }
        int narrow = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int wide = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH);
        int low = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
        int high = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        if (narrow > 0 && wide > 0 && low > 0 && high > 0) {
            places.add(narrow, high);
            places.add(wide, low);
            return places;
        }
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        float density = context.getResources().getDisplayMetrics().density;
        if (info != null) places.add(info.minWidth / density, info.minHeight / density);
        return places;
    }

    private static void paint(Context context, AppWidgetManager manager, Places places, List<Integer> ids, long millis) {
        Configuration phone = context.getResources().getConfiguration();
        DisplayMetrics screen = context.getResources().getDisplayMetrics();
        boolean dark = (phone.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean both = Build.VERSION.SDK_INT >= 31;
        int zone = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000;
        byte[] show = WidgetCodec.show(dark, both, zone, phone.fontScale, places.sizes);
        WidgetPainter painter = new WidgetPainter(context.getAssets(), screen.density);
        Message painted = Headless.run(new Message(Ops.WIDGET_SHOW, 0, show), Ops.WIDGET_PAINT,
                Router.first(Db.get(context), painter), millis);
        if (painted == null) return;
        List<WidgetCodec.Picture> pictures = WidgetCodec.pictures(painted.payload);
        if (pictures.isEmpty()) return;

        List<Look> looks = new ArrayList<>();
        for (int i = 0; i < places.sizes.size(); i++) looks.add(new Look());
        long pixels = 0;
        for (WidgetCodec.Picture picture : pictures) {
            if (picture.place >= looks.size() || (!both && picture.shown != WidgetCodec.Shown.ALWAYS)) return;
            DisplayList list = DisplayList.decode(picture.list);
            pixels += painter.pixels(list);
            Look look = looks.get(picture.place);
            if (picture.shown == WidgetCodec.Shown.ALWAYS) look.always = list;
            else if (picture.shown == WidgetCodec.Shown.IN_LIGHT) look.light = list;
            else look.dark = list;
        }
        for (Look look : looks) {
            if (!look.complete()) return;
        }
        // The system refuses a widget whose pictures have more pixels than one and a half screens.
        long most = (long) screen.widthPixels * screen.heightPixels;
        double scale = pixels > most ? Math.sqrt((double) most / pixels) : 1;

        List<RemoteViews> views = new ArrayList<>();
        for (Look look : looks) views.add(views(context, painter, look, scale));
        RemoteViews whole = views.get(0);
        if (places.bySize && Build.VERSION.SDK_INT >= 31) {
            Map<SizeF, RemoteViews> each = new LinkedHashMap<>();
            for (int i = 0; i < views.size(); i++) {
                WidgetCodec.Size size = places.sizes.get(i);
                each.put(new SizeF((float) size.width / WidgetCodec.UNIT, (float) size.height / WidgetCodec.UNIT), views.get(i));
            }
            whole = new RemoteViews(each);
        } else if (views.size() == 2) {
            whole = new RemoteViews(views.get(1), views.get(0));
        }
        for (int id : ids) manager.updateAppWidget(id, whole);
    }

    private static RemoteViews views(Context context, WidgetPainter painter, Look look, double scale) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget);
        if (look.always != null) {
            views.setImageViewBitmap(R.id.widget_picture, painter.draw(look.always, scale));
        } else if (Build.VERSION.SDK_INT >= 31) {
            Bitmap light = painter.draw(look.light, scale);
            Bitmap dark = painter.draw(look.dark, scale);
            views.setIcon(R.id.widget_picture, "setImageIcon", Icon.createWithBitmap(light), Icon.createWithBitmap(dark));
        }
        // An update can reach a layout that is already there, with the places of the picture before.
        views.removeAllViews(R.id.widget_hits);
        DisplayList list = look.always != null ? look.always : look.light;
        for (DisplayList.Hit hit : list.hits) views.addView(R.id.widget_hits, hit(context, painter, list, hit));
        return views;
    }

    private static RemoteViews hit(Context context, WidgetPainter painter, DisplayList list, DisplayList.Hit hit) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_hit);
        views.setViewPadding(R.id.widget_hit_frame, painter.pixels(hit.x), painter.pixels(hit.y),
                painter.pixels(list.width - hit.x - hit.width), painter.pixels(list.height - hit.y - hit.height));
        views.setContentDescription(R.id.widget_hit, hit.label);
        // A press only opens the app (AGENTS I-8). The target is the data, so different places have different intents.
        Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(hit.target), context, HubActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        views.setOnClickPendingIntent(R.id.widget_hit, PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        return views;
    }
}
