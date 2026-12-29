package ir.aturzone.dshremote;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Reads widget.json, builds the pure widget view models and binds the static RemoteViews layouts.
 * The pure model methods and the JSON reader use only java.* so they run on a plain host JVM.
 */
final class WidgetRenderer {
    static final String SNAPSHOT_FILE = "widget.json";
    static final int SNAPSHOT_SCHEMA = 1;
    static final int MAX_SERVERS = 4;
    static final int MAX_RECENT = 8;
    static final int MAX_SNAPSHOT_BYTES = 256 * 1024;

    static final String LAYOUT_EMPTY = "empty";
    static final String LAYOUT_SERVER_COMPACT = "server_compact";
    static final String LAYOUT_SERVER_DEFAULT = "server_default";
    static final String LAYOUT_SERVER_WIDE = "server_wide";

    static final int KIND_SERVER = 1;
    static final int KIND_RECENT = 2;
    static final int KIND_ACTIONS = 3;

    /** Half an hour between two periodic updates, and some time for Android to be late. */
    static final long ONLINE_MS = 40 * 60_000L;
    /** The least height for a line with the address. */
    static final int HOST_HEIGHT = 130;

    private static final int MAX_JSON_DEPTH = 32;
    private static final int MAX_ID_JSON = 1024;
    private static final int MAX_TITLE = 512;
    private static final int MAX_WORKSPACE = 256;
    private static final int MAX_NAME = 128;
    private static final int MAX_HOST = 256;

    private WidgetRenderer() {}

    // ---------------------------------------------------------------------------------------------
    // Pure view model

    enum Health {
        OK,
        OFFLINE,
        SIGNIN,
        ERROR,
        UNKNOWN;

        static Health parse(String value) {
            if ("ok".equals(value)) return OK;
            if ("offline".equals(value)) return OFFLINE;
            if ("signin".equals(value)) return SIGNIN;
            if ("error".equals(value)) return ERROR;
            return UNKNOWN;
        }
    }

    enum State {
        INPUT,
        RUNNING,
        FAILED,
        UNREAD,
        IDLE;

        static State parse(String value) {
            if ("input".equals(value)) return INPUT;
            if ("running".equals(value)) return RUNNING;
            if ("unread".equals(value)) return UNREAD;
            if ("failed".equals(value)) return FAILED;
            return IDLE;
        }
    }

    /** Row state in the order of the native Home: input, running, failed, unread, idle. */
    static State deriveState(boolean needsInput, boolean running, boolean unread, boolean failed) {
        if (needsInput) return State.INPUT;
        if (running) return State.RUNNING;
        if (failed) return State.FAILED;
        if (unread) return State.UNREAD;
        return State.IDLE;
    }

    /** Every session is in one count, so the sum is the number of sessions. */
    static final class Counts {
        static final Counts ZERO = new Counts(0, 0, 0, 0, 0);
        final int running;
        final int unread;
        final int needsInput;
        final int failed;
        final int idle;

        Counts(int running, int unread, int needsInput, int failed, int idle) {
            this.running = running;
            this.unread = unread;
            this.needsInput = needsInput;
            this.failed = failed;
            this.idle = idle;
        }

        /** "Needs you" of the native Home: a question, or a finished turn that was not read. */
        int needsYou() { return (int) Math.min(Integer.MAX_VALUE, (long) needsInput + unread); }

        boolean none() { return needsYou() == 0 && running == 0 && failed == 0 && idle == 0; }
    }

    static final class Recent {
        final String sessionId;
        final String title;
        final String workspace;
        final long updatedAt;
        final State state;

        Recent(String sessionId, String title, String workspace, long updatedAt, State state) {
            this.sessionId = sessionId;
            this.title = title;
            this.workspace = workspace;
            this.updatedAt = updatedAt;
            this.state = state;
        }
    }

    static final class Server {
        final long id;
        final String name;
        final String host;
        final long imageRev;
        final Health health;
        final long lastOkAt;
        final Counts counts;
        final String firstInputSessionId;
        final List<Recent> recent;
        /** The native client opens this server, so a session of it can be opened, created and refreshed. */
        final boolean opensNative;
        final int theme;
        /** The 25 dots of the server's mark. */
        final byte[] mark;

        Server(long id, String name, String host, long imageRev, Health health, long lastOkAt, Counts counts,
                String firstInputSessionId, List<Recent> recent, boolean opensNative, int theme, byte[] mark) {
            this.mark = mark == null ? MarkBitmap.dots(host.isEmpty() ? Long.toString(id) : host) : mark;
            this.opensNative = opensNative;
            this.theme = theme;
            this.id = id;
            this.name = name;
            this.host = host;
            this.imageRev = imageRev;
            this.health = health;
            this.lastOkAt = lastOkAt;
            this.counts = counts == null ? Counts.ZERO : counts;
            this.firstInputSessionId = firstInputSessionId;
            this.recent = Collections.unmodifiableList(new ArrayList<>(recent));
        }
    }

    static final class Snapshot {
        static final Snapshot EMPTY = new Snapshot(SNAPSHOT_SCHEMA, 0, false, false, 0, 0, Collections.emptyList());
        final int schema;
        final long generatedAt;
        final boolean hideTitles;
        final boolean voiceReady;
        final long current;
        final WidgetLook look;
        final List<Server> servers;

        Snapshot(int schema, long generatedAt, boolean hideTitles, boolean voiceReady, long current, int look,
                List<Server> servers) {
            this.look = WidgetLook.of(look);
            this.schema = schema;
            this.generatedAt = generatedAt;
            this.hideTitles = hideTitles;
            this.voiceReady = voiceReady;
            this.current = current;
            this.servers = Collections.unmodifiableList(new ArrayList<>(servers));
        }

        Server currentServer() {
            if (current <= 0) return null;
            for (Server server : servers) {
                if (server.id == current) return server;
            }
            return null;
        }

        static Snapshot parse(String json) {
            return parseSnapshot(json);
        }
    }

    static final class ServerView {
        final boolean empty;
        final String layout;
        final long serverId;
        final String name;
        final String host;
        final int theme;
        final long imageRev;
        final Health health;
        final Counts counts;
        final boolean showInput;
        final String inputSessionId;
        final long updatedAt;
        final String updatedClock;
        final boolean showHost;
        final boolean showAdd;
        final boolean showLast;
        final boolean hasLast;
        final String lastTitle;
        final State lastState;
        final boolean hideTitles;
        final byte[] mark;

        private ServerView(Snapshot source, Server server, int widthDp, int heightDp, long now) {
            empty = false;
            mark = server.mark;
            layout = serverLayout(widthDp, heightDp);
            serverId = server.id;
            name = server.name.isEmpty() ? server.host : server.name;
            host = server.host;
            theme = server.theme;
            imageRev = server.imageRev;
            health = shownHealth(server, now);
            counts = server.counts;
            showInput = counts.needsYou() > 0;
            // A session can only be opened in the native client. Otherwise the row opens the server.
            inputSessionId = server.opensNative && counts.needsInput > 0
                    && WidgetIntents.validId(server.firstInputSessionId) ? server.firstInputSessionId : "";
            updatedAt = server.lastOkAt;
            updatedClock = clockLabel(updatedAt, now, null);
            boolean named = !host.isEmpty() && !host.equals(name);
            showHost = named && !layout.equals(LAYOUT_SERVER_COMPACT) && heightDp >= HOST_HEIGHT;
            showAdd = layout.equals(LAYOUT_SERVER_WIDE) && canCreate(server);
            showLast = layout.equals(LAYOUT_SERVER_WIDE);
            hideTitles = source.hideTitles;
            Recent last = server.recent.isEmpty() ? null : server.recent.get(0);
            hasLast = last != null;
            lastTitle = last == null ? "" : hideTitles ? last.workspace : last.title;
            lastState = last == null ? State.IDLE : last.state;
        }

        private ServerView() {
            empty = true;
            mark = new byte[0];
            layout = LAYOUT_EMPTY;
            serverId = 0;
            name = "";
            host = "";
            theme = 0;
            imageRev = 0;
            health = Health.UNKNOWN;
            counts = Counts.ZERO;
            showInput = false;
            inputSessionId = "";
            updatedAt = 0;
            updatedClock = "";
            showHost = false;
            showAdd = false;
            showLast = false;
            hasLast = false;
            lastTitle = "";
            lastState = State.IDLE;
            hideTitles = false;
        }
    }

    static final class RecentRow {
        final String sessionId;
        final String title;
        final String workspace;
        final String time;
        final State state;
        final boolean hideTitles;

        RecentRow(String sessionId, String title, String workspace, String time, State state, boolean hideTitles) {
            this.sessionId = sessionId;
            this.title = title;
            this.workspace = workspace;
            this.time = time;
            this.state = state;
            this.hideTitles = hideTitles;
        }
    }

    static final class RecentView {
        final boolean empty;
        final long serverId;
        final String name;
        final String host;
        final long imageRev;
        final Health health;
        final long updatedAt;
        final String updatedClock;
        final List<RecentRow> rows;
        final boolean noRows;
        final boolean opensNative;
        final byte[] mark;

        RecentView(boolean empty, long serverId, String name, String host, long imageRev, Health health, long updatedAt,
                String updatedClock, List<RecentRow> rows, boolean noRows, boolean opensNative, byte[] mark) {
            this.mark = mark;
            this.opensNative = opensNative;
            this.empty = empty;
            this.serverId = serverId;
            this.name = name;
            this.host = host;
            this.imageRev = imageRev;
            this.health = health;
            this.updatedAt = updatedAt;
            this.updatedClock = updatedClock;
            this.rows = Collections.unmodifiableList(new ArrayList<>(rows));
            this.noRows = noRows;
        }

        static RecentView empty() {
            return new RecentView(true, 0, "", "", 0, Health.UNKNOWN, 0, "", Collections.emptyList(), false,
                    false, new byte[0]);
        }
    }

    static final class Action {
        final String kind;
        final long serverId;
        final boolean tokenRequired;

        Action(String kind, long serverId) {
            this.kind = kind;
            this.serverId = serverId;
            this.tokenRequired = WidgetIntents.tokenRequired(kind);
        }
    }

    static Snapshot parseSnapshot(String json) {
        if (json == null || json.length() > MAX_SNAPSHOT_BYTES) return Snapshot.EMPTY;
        Object root;
        try {
            root = new JsonReader(json).parse();
        } catch (RuntimeException invalid) {
            return Snapshot.EMPTY;
        }
        if (!(root instanceof JsonObject)) return Snapshot.EMPTY;
        JsonObject top = (JsonObject) root;
        long schema = asLong(top.get("schema"), 0);
        if (schema != SNAPSHOT_SCHEMA) return Snapshot.EMPTY;
        long generatedAt = Math.max(0, asLong(top.get("generatedAt"), 0));
        boolean hideTitles = asBoolean(top.get("hideTitles"), false);
        boolean voiceReady = asBoolean(top.get("voiceReady"), false);
        long current = Math.max(0, asLong(top.get("current"), 0));
        List<Server> servers = new ArrayList<>();
        Object serverList = top.get("servers");
        if (serverList instanceof JsonArray) {
            for (Object item : ((JsonArray) serverList).values) {
                if (servers.size() >= MAX_SERVERS) break;
                if (!(item instanceof JsonObject)) continue;
                Server server = parseServer((JsonObject) item);
                if (server != null) servers.add(server);
            }
        }
        return new Snapshot(SNAPSHOT_SCHEMA, generatedAt, hideTitles, voiceReady, current,
                WidgetSnapshot.choice(asLong(top.get("look"), 0)), servers);
    }

    private static Server parseServer(JsonObject object) {
        long id = asLong(object.get("id"), 0);
        if (id <= 0) return null;
        String name = clean(asString(object.get("name")), MAX_NAME);
        String host = clean(asString(object.get("host")), MAX_HOST);
        long imageRev = Math.max(0, asLong(object.get("imageRev"), 0));
        Health health = Health.parse(asString(object.get("health")));
        long lastOkAt = Math.max(0, asLong(object.get("lastOkAt"), 0));
        Counts counts = Counts.ZERO;
        Object countsValue = object.get("counts");
        if (countsValue instanceof JsonObject) {
            JsonObject c = (JsonObject) countsValue;
            counts = new Counts(nonNegativeInt(c.get("running")), nonNegativeInt(c.get("unread")),
                    nonNegativeInt(c.get("needsInput")), nonNegativeInt(c.get("failed")),
                    nonNegativeInt(c.get("idle")));
        }
        String firstInput = clean(asString(object.get("firstInputSessionId")), MAX_ID_JSON);
        List<Recent> recent = new ArrayList<>();
        Object recentValue = object.get("recent");
        if (recentValue instanceof JsonArray) {
            for (Object item : ((JsonArray) recentValue).values) {
                if (recent.size() >= MAX_RECENT) break;
                if (!(item instanceof JsonObject)) continue;
                JsonObject r = (JsonObject) item;
                Object stateValue = r.get("state");
                State state = State.parse(asString(stateValue));
                if (!(stateValue instanceof String)) {
                    state = deriveState(asBoolean(r.get("pendingInput"), false) || asBoolean(r.get("needsInput"), false),
                            asBoolean(r.get("running"), false), asBoolean(r.get("unread"), false),
                            asBoolean(r.get("failed"), false));
                }
                recent.add(new Recent(
                        clean(asString(r.get("sessionId")), MAX_ID_JSON),
                        clean(asString(r.get("title")), MAX_TITLE),
                        clean(asString(r.get("workspace")), MAX_WORKSPACE),
                        Math.max(0, asLong(r.get("updatedAt"), 0)),
                        state));
            }
        }
        return new Server(id, name, host, imageRev, health, lastOkAt, counts, firstInput, recent,
                asBoolean(object.get("native"), false), WidgetSnapshot.choice(asLong(object.get("theme"), 0)),
                MarkBitmap.decode(asString(object.get("mark"))));
    }

    static String serverLayout(int widthDp, int heightDp) {
        if (heightDp < 100) return LAYOUT_SERVER_COMPACT;
        if (widthDp >= 220) return LAYOUT_SERVER_WIDE;
        return LAYOUT_SERVER_DEFAULT;
    }

    static int recentRowLimit(int heightDp) {
        if (heightDp < 140) return 3;
        if (heightDp < 190) return 4;
        if (heightDp < 240) return 5;
        return 6;
    }

    /**
     * A server that answered is only shown as online for {@link #ONLINE_MS}, because nothing checks it while the app
     * is closed. The state of a failed try stays: it is the last thing that is known.
     */
    static Health shownHealth(Server server, long now) {
        boolean old = server.lastOkAt <= 0 || now - server.lastOkAt > ONLINE_MS;
        return server.health == Health.OK && old ? Health.UNKNOWN : server.health;
    }

    private static boolean canCreate(Server server) { return server.opensNative && server.health != Health.SIGNIN; }

    static ServerView serverView(Snapshot snapshot, int widthDp, int heightDp, long now) {
        Server server = snapshot == null ? null : snapshot.currentServer();
        return server == null ? new ServerView() : new ServerView(snapshot, server, widthDp, heightDp, now);
    }

    static RecentView recentView(Snapshot snapshot, int widthDp, int heightDp, long now) {
        Snapshot source = snapshot == null ? Snapshot.EMPTY : snapshot;
        Server server = source.currentServer();
        if (server == null) return RecentView.empty();
        String name = server.name.isEmpty() ? server.host : server.name;
        long updatedAt = server.lastOkAt;
        String clock = clockLabel(updatedAt, now, null);
        int limit = recentRowLimit(heightDp);
        List<RecentRow> rows = new ArrayList<>();
        for (Recent recent : server.recent) {
            if (rows.size() >= limit) break;
            if (!WidgetIntents.validId(recent.sessionId)) continue;
            String title;
            String workspace;
            if (source.hideTitles) {
                title = recent.workspace;
                workspace = "";
            } else {
                title = recent.title;
                workspace = recent.workspace;
            }
            rows.add(new RecentRow(recent.sessionId, title, workspace, shortTime(recent.updatedAt, now, null),
                    recent.state, source.hideTitles));
        }
        return new RecentView(false, server.id, name, server.host, server.imageRev, shownHealth(server, now),
                updatedAt, clock, rows, rows.isEmpty(), server.opensNative, server.mark);
    }

    /**
     * The buttons that do something for the current server, the most useful first. Search and dictation have no
     * native screen yet, so there is no button for them.
     */
    static List<Action> actions(Snapshot snapshot, int widthDp) {
        Server current = snapshot == null ? null : snapshot.currentServer();
        List<Action> all = new ArrayList<>();
        if (current != null) {
            if (canCreate(current)) {
                all.add(new Action(WidgetIntents.ACTION_NEW, current.id));
                all.add(new Action(WidgetIntents.ACTION_REFRESH, current.id));
            }
            all.add(new Action(WidgetIntents.ACTION_OPEN, current.id));
        }
        all.add(new Action(WidgetIntents.ACTION_SCAN, 0));
        int most = widthDp < 150 ? 2 : widthDp < 210 ? 3 : 4;
        return all.size() <= most ? all : new ArrayList<>(all.subList(0, most));
    }

    // ---------------------------------------------------------------------------------------------
    // Time labels

    static String freshness(long updatedAt, long now, TimeZone zone) {
        String clock = clockLabel(updatedAt, now, zone);
        return clock.isEmpty() ? "" : "Updated " + clock;
    }

    static String freshness(long updatedAt, long now) {
        return freshness(updatedAt, now, null);
    }

    static String clockLabel(long updatedAt, long now, TimeZone zone) {
        if (updatedAt <= 0) return "";
        TimeZone timeZone = zone == null ? TimeZone.getDefault() : zone;
        Calendar updated = Calendar.getInstance(timeZone, Locale.US);
        updated.setTimeInMillis(updatedAt);
        Calendar current = Calendar.getInstance(timeZone, Locale.US);
        current.setTimeInMillis(now);
        String hourMinute = format("HH:mm", updatedAt, timeZone);
        boolean sameDay = updated.get(Calendar.YEAR) == current.get(Calendar.YEAR)
                && updated.get(Calendar.DAY_OF_YEAR) == current.get(Calendar.DAY_OF_YEAR);
        if (sameDay) return hourMinute;
        return format("EEE", updatedAt, timeZone) + " " + hourMinute;
    }

    static String shortTime(long updatedAt, long now, TimeZone zone) {
        if (updatedAt <= 0) return "";
        TimeZone timeZone = zone == null ? TimeZone.getDefault() : zone;
        long difference = now - updatedAt;
        Calendar updated = Calendar.getInstance(timeZone, Locale.US);
        updated.setTimeInMillis(updatedAt);
        Calendar current = Calendar.getInstance(timeZone, Locale.US);
        current.setTimeInMillis(now);
        boolean sameDay = updated.get(Calendar.YEAR) == current.get(Calendar.YEAR)
                && updated.get(Calendar.DAY_OF_YEAR) == current.get(Calendar.DAY_OF_YEAR);
        if (sameDay) return format("HH:mm", updatedAt, timeZone);
        if (difference >= 0 && difference < 7L * 24 * 60 * 60 * 1000) return format("EEE", updatedAt, timeZone);
        return format("d MMM", updatedAt, timeZone);
    }

    static String shortTime(long updatedAt, long now) {
        return shortTime(updatedAt, now, null);
    }

    private static String format(String pattern, long time, TimeZone zone) {
        SimpleDateFormat formatter = new SimpleDateFormat(pattern, Locale.US);
        formatter.setTimeZone(zone);
        return formatter.format(new Date(time));
    }

    // ---------------------------------------------------------------------------------------------
    // Snapshot reading and widget updates

    /** Read filesDir/widget.json only. Missing, oversized or malformed files give an empty snapshot. */
    static Snapshot read(Context context) {
        if (context == null) return Snapshot.EMPTY;
        File file = new File(context.getFilesDir(), SNAPSHOT_FILE);
        if (!file.isFile()) return Snapshot.EMPTY;
        long length = file.length();
        if (length <= 0 || length > MAX_SNAPSHOT_BYTES) return Snapshot.EMPTY;
        try (FileInputStream input = new FileInputStream(file)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream((int) length);
            byte[] buffer = new byte[4096];
            int total = 0;
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > MAX_SNAPSHOT_BYTES) return Snapshot.EMPTY;
                output.write(buffer, 0, read);
            }
            return parseSnapshot(new String(output.toByteArray(), StandardCharsets.UTF_8));
        } catch (IOException unreadable) {
            return Snapshot.EMPTY;
        } catch (RuntimeException malformed) {
            return Snapshot.EMPTY;
        }
    }

    /** Update every configured widget of all three providers. Does nothing when none is on the home screen. */
    static void updateAll(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        if (manager == null) return;
        int[] serverIds = manager.getAppWidgetIds(new ComponentName(app, WidgetServer.class));
        int[] recentIds = manager.getAppWidgetIds(new ComponentName(app, WidgetRecent.class));
        int[] actionIds = manager.getAppWidgetIds(new ComponentName(app, WidgetActions.class));
        boolean any = (serverIds != null && serverIds.length > 0)
                || (recentIds != null && recentIds.length > 0)
                || (actionIds != null && actionIds.length > 0);
        if (!any) return;
        Snapshot snapshot = read(app);
        long now = System.currentTimeMillis();
        updateIds(app, manager, KIND_SERVER, serverIds, snapshot, now);
        updateIds(app, manager, KIND_RECENT, recentIds, snapshot, now);
        updateIds(app, manager, KIND_ACTIONS, actionIds, snapshot, now);
    }

    static void update(Context context, AppWidgetManager manager, int kind, int[] ids) {
        if (context == null || manager == null || ids == null || ids.length == 0) return;
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        Snapshot snapshot = read(app);
        long now = System.currentTimeMillis();
        updateIds(app, manager, kind, ids, snapshot, now);
    }

    static void updateOne(Context context, AppWidgetManager manager, int kind, int appWidgetId, Bundle options) {
        if (context == null || manager == null || appWidgetId <= 0) return;
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        Snapshot snapshot = read(app);
        RemoteViews views = render(app, kind, options, snapshot, System.currentTimeMillis());
        if (views != null) manager.updateAppWidget(appWidgetId, views);
    }

    private static void updateIds(Context app, AppWidgetManager manager, int kind, int[] ids, Snapshot snapshot,
            long now) {
        if (ids == null || ids.length == 0) return;
        for (int id : ids) {
            Bundle options = manager.getAppWidgetOptions(id);
            RemoteViews views = render(app, kind, options, snapshot, now);
            if (views != null) manager.updateAppWidget(id, views);
        }
    }

    /**
     * The options give the size of the widget as two ranges: a phone held upright has the least width and the greatest
     * height, and a phone on its side the other two. Android picks one of both views.
     */
    static RemoteViews render(Context context, int kind, Bundle options, Snapshot snapshot, long now) {
        int width = kind == KIND_SERVER ? 110 : 250;
        int height = kind == KIND_ACTIONS ? 40 : 110;
        int least = option(options, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width);
        int tall = option(options, AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height);
        int wide = option(options, AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, least);
        int low = option(options, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, tall);
        RemoteViews upright = render(context, kind, snapshot, least, tall, now);
        if (upright == null || wide == least && low == tall) return upright;
        return new RemoteViews(render(context, kind, snapshot, wide, low, now), upright);
    }

    private static RemoteViews render(Context context, int kind, Snapshot snapshot, int widthDp, int heightDp, long now) {
        if (kind == KIND_SERVER) return renderServer(context, snapshot, widthDp, heightDp, now);
        if (kind == KIND_RECENT) return renderRecent(context, snapshot, widthDp, heightDp, now);
        if (kind == KIND_ACTIONS) return renderActions(context, snapshot, widthDp);
        return null;
    }

    private static int option(Bundle options, String key, int fallback) {
        if (options == null) return fallback;
        int value = options.getInt(key, fallback);
        return value > 0 ? value : fallback;
    }

    // ---------------------------------------------------------------------------------------------
    // Binding

    private static RemoteViews views(Context context, int layout, int root, WidgetLook look) {
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);
        background(views, root, pick(look, R.drawable.widget_background, R.drawable.widget_background_paper,
                R.drawable.widget_background_mint));
        return views;
    }

    private static int pick(WidgetLook look, int obsidian, int paper, int mint) {
        return look.id == WidgetLook.DAMDAST ? paper : look.id == WidgetLook.NIGHT_MINT ? mint : obsidian;
    }

    private static int button(WidgetLook look) {
        return pick(look, R.drawable.widget_button, R.drawable.widget_button_paper, R.drawable.widget_button_mint);
    }

    private static int row(WidgetLook look) {
        return pick(look, R.drawable.widget_row, R.drawable.widget_row_paper, R.drawable.widget_row);
    }

    private static void background(RemoteViews views, int id, int drawable) {
        views.setInt(id, "setBackgroundResource", drawable);
    }

    private static void icon(RemoteViews views, int id, int drawable, int color) {
        views.setImageViewResource(id, drawable);
        views.setInt(id, "setColorFilter", color);
    }

    private static void text(RemoteViews views, int id, CharSequence value, int color) {
        views.setTextViewText(id, value);
        views.setTextColor(id, color);
    }

    private static void mark(Context context, RemoteViews views, int id, WidgetLook look, long serverId, long imageRev,
            byte[] dots, int sizeDp) {
        background(views, id, pick(look, R.drawable.widget_tile, R.drawable.widget_tile_paper,
                R.drawable.widget_tile_mint));
        views.setImageViewBitmap(id, MarkBitmap.forServer(context, serverId, imageRev, dots, dpToPx(context, sizeDp)));
    }

    static RemoteViews renderServer(Context context, Snapshot snapshot, int widthDp, int heightDp, long now) {
        ServerView view = serverView(snapshot, widthDp, heightDp, now);
        WidgetLook look = snapshot == null ? WidgetLook.of(0) : snapshot.look;
        if (view.empty) return emptyViews(context, look, heightDp);
        boolean compact = LAYOUT_SERVER_COMPACT.equals(view.layout);
        boolean wide = LAYOUT_SERVER_WIDE.equals(view.layout);
        RemoteViews views = views(context, compact ? R.layout.widget_server_compact
                : wide ? R.layout.widget_server_wide : R.layout.widget_server_default, R.id.widget_server_root, look);
        String name = view.name.isEmpty() ? context.getString(R.string.widget_server_label) : view.name;
        String health = healthLabel(context, view.serverId, view.health);
        String counts = countsLabel(context, view.counts, compact);
        mark(context, views, R.id.widget_server_mark, look, view.serverId, view.imageRev, view.mark,
                compact ? 30 : wide ? 36 : 34);
        text(views, R.id.widget_server_name, name, look.title);
        icon(views, R.id.widget_server_health_dot, R.drawable.widget_health_ok, look.health(view.health));
        PendingIntent open = WidgetIntents.open(context, view.serverId, null, null);
        views.setOnClickPendingIntent(R.id.widget_server_root, open);
        views.setContentDescription(R.id.widget_server_root, sentence(context.getString(R.string.widget_open),
                name, view.host, themeLabel(context, view.theme), health, countsLabel(context, view.counts, true),
                updatedLabel(context, view.updatedClock)));
        boolean session = !view.inputSessionId.isEmpty();
        PendingIntent input = session ? WidgetIntents.open(context, view.serverId, view.inputSessionId, null) : open;
        String action = context.getString(session ? R.string.widget_open_session : R.string.widget_open);

        if (compact) {
            text(views, R.id.widget_server_compact_status, joined(context, health, counts),
                    view.showInput ? look.title : look.quiet);
            background(views, R.id.widget_server_compact_status_row, row(look));
            views.setOnClickPendingIntent(R.id.widget_server_compact_status_row, input);
            views.setContentDescription(R.id.widget_server_compact_status_row, sentence(action, health, counts));
            return views;
        }

        text(views, R.id.widget_server_health, health, look.quiet);
        text(views, R.id.widget_server_updated, updatedLabel(context, view.updatedClock), look.quiet);
        views.setViewVisibility(R.id.widget_server_host, view.showHost ? View.VISIBLE : View.GONE);
        if (view.showHost) {
            text(views, R.id.widget_server_host, joined(context, view.host, themeLabel(context, view.theme)), look.quiet);
        }
        views.setViewVisibility(R.id.widget_server_input_row, view.showInput ? View.VISIBLE : View.GONE);
        if (view.showInput) {
            boolean asks = view.counts.needsInput > 0;
            String needs = needsLabel(context, view.counts.needsYou());
            text(views, R.id.widget_server_input, needs, asks ? look.input : look.unread);
            icon(views, R.id.widget_server_input_dot, R.drawable.widget_dot_input, asks ? look.input : look.unread);
            background(views, R.id.widget_server_input_row, row(look));
            views.setOnClickPendingIntent(R.id.widget_server_input_row, input);
            views.setContentDescription(R.id.widget_server_input_row, sentence(action, needs));
        }
        views.setViewVisibility(R.id.widget_server_counts, counts.isEmpty() ? View.GONE : View.VISIBLE);
        text(views, R.id.widget_server_counts, counts, look.body);

        if (wide) {
            views.setViewVisibility(R.id.widget_server_add, view.showAdd ? View.VISIBLE : View.GONE);
            if (view.showAdd) {
                icon(views, R.id.widget_server_add, R.drawable.widget_ic_new, look.title);
                background(views, R.id.widget_server_add, button(look));
                views.setOnClickPendingIntent(R.id.widget_server_add,
                        WidgetIntents.newSession(context, view.serverId, null));
                views.setContentDescription(R.id.widget_server_add, context.getString(R.string.widget_plus_description));
            }
            text(views, R.id.widget_server_last, lastLabel(context, view), look.body);
        }
        return views;
    }

    private static String lastLabel(Context context, ServerView view) {
        if (!view.hasLast) return context.getString(R.string.widget_no_recent);
        String title = !view.lastTitle.isEmpty() ? view.lastTitle : view.hideTitles ? stateLabel(context, view.lastState)
                : context.getString(R.string.widget_untitled_session);
        return context.getString(R.string.widget_last_session, title);
    }

    static RemoteViews renderRecent(Context context, Snapshot snapshot, int widthDp, int heightDp, long now) {
        RecentView view = recentView(snapshot, widthDp, heightDp, now);
        WidgetLook look = snapshot == null ? WidgetLook.of(0) : snapshot.look;
        if (view.empty) return emptyViews(context, look, heightDp);
        RemoteViews views = views(context, R.layout.widget_recent, R.id.widget_recent_root, look);
        String name = view.name.isEmpty() ? context.getString(R.string.widget_server_label) : view.name;
        String health = healthLabel(context, view.serverId, view.health);
        String updated = updatedLabel(context, view.updatedClock);
        text(views, R.id.widget_recent_name, name, look.title);
        text(views, R.id.widget_recent_status,
                view.health == Health.OK && !WidgetSync.running(view.serverId) ? updated : health, look.quiet);
        icon(views, R.id.widget_recent_health_dot, R.drawable.widget_health_ok, look.health(view.health));
        mark(context, views, R.id.widget_recent_mark, look, view.serverId, view.imageRev, view.mark, 22);
        background(views, R.id.widget_recent_hairline,
                pick(look, R.drawable.widget_hairline, R.drawable.widget_hairline_paper, R.drawable.widget_hairline));
        views.setOnClickPendingIntent(R.id.widget_recent_root, WidgetIntents.open(context, view.serverId, null, null));
        views.setContentDescription(R.id.widget_recent_root, sentence(context.getString(R.string.widget_open), name,
                view.host, health, updated, view.noRows ? context.getString(R.string.widget_no_recent) : ""));
        views.setViewVisibility(R.id.widget_recent_refresh, view.opensNative ? View.VISIBLE : View.GONE);
        if (view.opensNative) {
            icon(views, R.id.widget_recent_refresh, R.drawable.ic_dsh_refresh, look.quiet);
            background(views, R.id.widget_recent_refresh, row(look));
            views.setOnClickPendingIntent(R.id.widget_recent_refresh, WidgetIntents.refresh(context, view.serverId));
            views.setContentDescription(R.id.widget_recent_refresh,
                    context.getString(R.string.widget_action_refresh_description));
        }

        int[] rowIds = { R.id.widget_recent_row_1, R.id.widget_recent_row_2, R.id.widget_recent_row_3,
                R.id.widget_recent_row_4, R.id.widget_recent_row_5, R.id.widget_recent_row_6 };
        int[] dotIds = { R.id.widget_recent_dot_1, R.id.widget_recent_dot_2, R.id.widget_recent_dot_3,
                R.id.widget_recent_dot_4, R.id.widget_recent_dot_5, R.id.widget_recent_dot_6 };
        int[] titleIds = { R.id.widget_recent_title_1, R.id.widget_recent_title_2, R.id.widget_recent_title_3,
                R.id.widget_recent_title_4, R.id.widget_recent_title_5, R.id.widget_recent_title_6 };
        int[] workspaceIds = { R.id.widget_recent_workspace_1, R.id.widget_recent_workspace_2,
                R.id.widget_recent_workspace_3, R.id.widget_recent_workspace_4, R.id.widget_recent_workspace_5,
                R.id.widget_recent_workspace_6 };
        int[] timeIds = { R.id.widget_recent_time_1, R.id.widget_recent_time_2, R.id.widget_recent_time_3,
                R.id.widget_recent_time_4, R.id.widget_recent_time_5, R.id.widget_recent_time_6 };
        views.setViewVisibility(R.id.widget_recent_rows, view.noRows ? View.GONE : View.VISIBLE);
        views.setViewVisibility(R.id.widget_recent_none, view.noRows ? View.VISIBLE : View.GONE);
        views.setTextColor(R.id.widget_recent_none, look.quiet);
        for (int i = 0; i < rowIds.length; i++) {
            if (i >= view.rows.size()) {
                views.setViewVisibility(rowIds[i], View.GONE);
                continue;
            }
            views.setViewVisibility(rowIds[i], View.VISIBLE);
            RecentRow row = view.rows.get(i);
            String state = stateLabel(context, row.state);
            String title = !row.title.isEmpty() ? row.title
                    : row.hideTitles ? state : context.getString(R.string.widget_untitled_session);
            String workspace = row.hideTitles ? state : row.workspace;
            boolean waits = row.state == State.INPUT || row.state == State.UNREAD || row.state == State.FAILED;
            icon(views, dotIds[i], stateDrawable(row.state), look.state(row.state));
            text(views, titleIds[i], title, waits ? look.title : look.body);
            text(views, workspaceIds[i], workspace, look.quiet);
            views.setViewVisibility(workspaceIds[i], workspace.isEmpty() ? View.GONE : View.VISIBLE);
            text(views, timeIds[i], row.time, look.quiet);
            background(views, rowIds[i], row(look));
            views.setOnClickPendingIntent(rowIds[i], WidgetIntents.open(context, view.serverId,
                    view.opensNative ? row.sessionId : null, null));
            views.setContentDescription(rowIds[i], sentence(
                    context.getString(view.opensNative ? R.string.widget_open_session : R.string.widget_open),
                    title, title.equals(state) ? "" : state, workspace.equals(state) ? "" : workspace, row.time));
        }
        return views;
    }

    static RemoteViews renderActions(Context context, Snapshot snapshot, int widthDp) {
        List<Action> actions = actions(snapshot, widthDp);
        WidgetLook look = snapshot == null ? WidgetLook.of(0) : snapshot.look;
        Server current = snapshot == null ? null : snapshot.currentServer();
        RemoteViews views = views(context, R.layout.widget_actions, R.id.widget_actions_root, look);
        int[] slots = { R.id.widget_actions_1, R.id.widget_actions_2, R.id.widget_actions_3, R.id.widget_actions_4 };
        int[] icons = { R.id.widget_actions_1_icon, R.id.widget_actions_2_icon, R.id.widget_actions_3_icon,
                R.id.widget_actions_4_icon };
        int[] labels = { R.id.widget_actions_1_label, R.id.widget_actions_2_label, R.id.widget_actions_3_label,
                R.id.widget_actions_4_label };
        for (int i = 0; i < slots.length; i++) {
            if (i >= actions.size()) {
                views.setViewVisibility(slots[i], View.GONE);
                continue;
            }
            Action action = actions.get(i);
            boolean signIn = WidgetIntents.ACTION_OPEN.equals(action.kind) && current != null
                    && current.health == Health.SIGNIN;
            views.setViewVisibility(slots[i], View.VISIBLE);
            background(views, slots[i], button(look));
            icon(views, icons[i], actionIcon(action.kind), look.title);
            text(views, labels[i], signIn ? context.getString(R.string.widget_action_sign_in)
                    : WidgetIntents.ACTION_REFRESH.equals(action.kind) && WidgetSync.running(action.serverId)
                            ? context.getString(R.string.widget_updating) : actionLabel(context, action.kind), look.title);
            views.setContentDescription(slots[i], sentence(actionDescription(context, action.kind),
                    action.serverId == 0 ? "" : current == null ? "" : current.name.isEmpty() ? current.host : current.name));
            views.setOnClickPendingIntent(slots[i], WidgetIntents.ACTION_REFRESH.equals(action.kind)
                    ? WidgetIntents.refresh(context, action.serverId)
                    : WidgetIntents.pending(context, action.kind, action.serverId, null, null));
        }
        return views;
    }

    /** No server is saved, or none was opened yet. A low widget has no room for the whale. */
    private static RemoteViews emptyViews(Context context, WidgetLook look, int heightDp) {
        RemoteViews views = views(context, R.layout.widget_empty, R.id.widget_empty_root, look);
        views.setViewVisibility(R.id.widget_empty_mark, heightDp < 100 ? View.GONE : View.VISIBLE);
        icon(views, R.id.widget_empty_mark, R.drawable.whale_white, look.title);
        views.setTextColor(R.id.widget_empty_title, look.title);
        views.setTextColor(R.id.widget_empty_hint, look.quiet);
        views.setOnClickPendingIntent(R.id.widget_empty_root, WidgetIntents.scan(context));
        views.setContentDescription(R.id.widget_empty_root, context.getString(R.string.widget_empty_description));
        return views;
    }

    private static int dpToPx(Context context, int dp) {
        float density = context.getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    private static String healthLabel(Context context, long serverId, Health health) {
        if (WidgetSync.running(serverId)) return context.getString(R.string.widget_updating);
        switch (health) {
            case OK:
                return context.getString(R.string.widget_health_online);
            case OFFLINE:
                return context.getString(R.string.widget_health_offline);
            case SIGNIN:
                return context.getString(R.string.widget_health_signin);
            case ERROR:
                return context.getString(R.string.widget_health_error);
            default:
                return context.getString(R.string.widget_health_unknown);
        }
    }

    /** The name of a theme that is not DSH's own. */
    private static String themeLabel(Context context, int theme) {
        return theme == 1 ? context.getString(R.string.widget_theme_claude)
                : theme == 2 ? context.getString(R.string.widget_theme_opencode) : "";
    }

    private static String stateLabel(Context context, State state) {
        switch (state) {
            case INPUT:
                return context.getString(R.string.widget_state_input);
            case RUNNING:
                return context.getString(R.string.widget_state_running);
            case UNREAD:
                return context.getString(R.string.widget_state_unread);
            case FAILED:
                return context.getString(R.string.widget_state_failed);
            default:
                return context.getString(R.string.widget_state_idle);
        }
    }

    private static int stateDrawable(State state) {
        switch (state) {
            case INPUT:
                return R.drawable.widget_dot_input;
            case RUNNING:
                return R.drawable.widget_dot_running;
            case UNREAD:
                return R.drawable.widget_dot_unread;
            case FAILED:
                return R.drawable.widget_dot_failed;
            default:
                return R.drawable.widget_dot_idle;
        }
    }

    private static String actionLabel(Context context, String kind) {
        switch (kind) {
            case WidgetIntents.ACTION_NEW: return context.getString(R.string.widget_action_new);
            case WidgetIntents.ACTION_REFRESH: return context.getString(R.string.widget_action_refresh);
            case WidgetIntents.ACTION_OPEN: return context.getString(R.string.widget_open);
            default: return context.getString(R.string.widget_action_scan);
        }
    }

    private static String actionDescription(Context context, String kind) {
        switch (kind) {
            case WidgetIntents.ACTION_NEW: return context.getString(R.string.widget_action_new_description);
            case WidgetIntents.ACTION_REFRESH: return context.getString(R.string.widget_action_refresh_description);
            case WidgetIntents.ACTION_OPEN: return context.getString(R.string.widget_open);
            default: return context.getString(R.string.widget_action_scan_description);
        }
    }

    private static int actionIcon(String kind) {
        switch (kind) {
            case WidgetIntents.ACTION_NEW: return R.drawable.widget_ic_new;
            case WidgetIntents.ACTION_REFRESH: return R.drawable.ic_dsh_refresh;
            case WidgetIntents.ACTION_OPEN: return R.drawable.ic_dsh_globe;
            default: return R.drawable.widget_ic_scan;
        }
    }

    private static String needsLabel(Context context, int count) {
        return context.getResources().getQuantityString(R.plurals.widget_needs_you, count, count);
    }

    /** The counts that are not zero. {@code all} includes the ones that wait for the user. */
    private static String countsLabel(Context context, Counts counts, boolean all) {
        return joined(context,
                all && counts.needsYou() > 0 ? needsLabel(context, counts.needsYou()) : "",
                counts.running > 0 ? context.getString(R.string.widget_running, counts.running) : "",
                counts.failed > 0 ? context.getString(R.string.widget_failed, counts.failed) : "",
                counts.idle > 0 ? context.getString(R.string.widget_idle, counts.idle) : "");
    }

    private static String joined(Context context, String... parts) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (out.length() > 0) out.append(context.getString(R.string.widget_separator));
            out.append(part);
        }
        return out.toString();
    }

    /** What a screen reader says: the parts that are there, and what a tap does. */
    static String sentence(String action, String... parts) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (out.length() > 0) out.append(", ");
            out.append(part);
        }
        return out.length() == 0 ? action : out.append(". ").append(action).toString();
    }

    private static String updatedLabel(Context context, String clock) {
        if (clock == null || clock.isEmpty()) return context.getString(R.string.widget_not_updated);
        return context.getString(R.string.widget_updated, clock);
    }

    // ---------------------------------------------------------------------------------------------
    // Minimal JSON reader (org.json is a stub on the host JVM)

    private static final class JsonObject {
        final Map<String, Object> values = new LinkedHashMap<>();

        Object get(String key) {
            return values.get(key);
        }
    }

    private static final class JsonArray {
        final List<Object> values = new ArrayList<>();
    }

    private static final class JsonReader {
        private final String text;
        private int position;
        private int depth;

        JsonReader(String text) {
            this.text = text;
        }

        Object parse() {
            skipSpace();
            Object value = readValue();
            skipSpace();
            if (position != text.length()) throw fail();
            return value;
        }

        private Object readValue() {
            skipSpace();
            if (position >= text.length()) throw fail();
            char c = text.charAt(position);
            if (c == '{') return readObject();
            if (c == '[') return readArray();
            if (c == '"') return readString();
            if (c == 't') {
                expectWord("true");
                return Boolean.TRUE;
            }
            if (c == 'f') {
                expectWord("false");
                return Boolean.FALSE;
            }
            if (c == 'n') {
                expectWord("null");
                return null;
            }
            if (c == '-' || (c >= '0' && c <= '9')) return readNumber();
            throw fail();
        }

        private JsonObject readObject() {
            depth++;
            if (depth > MAX_JSON_DEPTH) throw fail();
            position++;
            JsonObject object = new JsonObject();
            skipSpace();
            if (peek('}')) {
                position++;
                depth--;
                return object;
            }
            while (true) {
                skipSpace();
                if (!peek('"')) throw fail();
                String key = readString();
                skipSpace();
                if (!peek(':')) throw fail();
                position++;
                object.values.put(key, readValue());
                skipSpace();
                if (peek(',')) {
                    position++;
                    continue;
                }
                if (peek('}')) {
                    position++;
                    depth--;
                    return object;
                }
                throw fail();
            }
        }

        private JsonArray readArray() {
            depth++;
            if (depth > MAX_JSON_DEPTH) throw fail();
            position++;
            JsonArray array = new JsonArray();
            skipSpace();
            if (peek(']')) {
                position++;
                depth--;
                return array;
            }
            while (true) {
                array.values.add(readValue());
                skipSpace();
                if (peek(',')) {
                    position++;
                    continue;
                }
                if (peek(']')) {
                    position++;
                    depth--;
                    return array;
                }
                throw fail();
            }
        }

        private String readString() {
            position++;
            StringBuilder out = new StringBuilder();
            while (position < text.length()) {
                char c = text.charAt(position++);
                if (c == '"') return out.toString();
                if (c < 0x20) throw fail();
                if (c == '\\') {
                    if (position >= text.length()) throw fail();
                    char escaped = text.charAt(position++);
                    switch (escaped) {
                        case '"':
                            out.append('"');
                            break;
                        case '\\':
                            out.append('\\');
                            break;
                        case '/':
                            out.append('/');
                            break;
                        case 'b':
                            out.append('\b');
                            break;
                        case 'f':
                            out.append('\f');
                            break;
                        case 'n':
                            out.append('\n');
                            break;
                        case 'r':
                            out.append('\r');
                            break;
                        case 't':
                            out.append('\t');
                            break;
                        case 'u':
                            int code = 0;
                            for (int i = 0; i < 4; i++) {
                                if (position >= text.length()) throw fail();
                                int digit = Character.digit(text.charAt(position++), 16);
                                if (digit < 0) throw fail();
                                code = (code << 4) | digit;
                            }
                            out.append((char) code);
                            break;
                        default:
                            throw fail();
                    }
                } else {
                    out.append(c);
                }
            }
            throw fail();
        }

        private Object readNumber() {
            int start = position;
            if (peek('-')) position++;
            if (position >= text.length()) throw fail();
            char c = text.charAt(position);
            if (c == '0') {
                position++;
            } else if (c >= '1' && c <= '9') {
                while (position < text.length() && isDigit(text.charAt(position))) position++;
            } else {
                throw fail();
            }
            boolean integral = true;
            if (position < text.length() && text.charAt(position) == '.') {
                integral = false;
                position++;
                if (position >= text.length() || !isDigit(text.charAt(position))) throw fail();
                while (position < text.length() && isDigit(text.charAt(position))) position++;
            }
            if (position < text.length() && (text.charAt(position) == 'e' || text.charAt(position) == 'E')) {
                integral = false;
                position++;
                if (position < text.length() && (text.charAt(position) == '+' || text.charAt(position) == '-')) {
                    position++;
                }
                if (position >= text.length() || !isDigit(text.charAt(position))) throw fail();
                while (position < text.length() && isDigit(text.charAt(position))) position++;
            }
            String token = text.substring(start, position);
            if (integral) {
                try {
                    return Long.valueOf(Long.parseLong(token));
                } catch (NumberFormatException tooLarge) {
                    return Double.valueOf(Double.parseDouble(token));
                }
            }
            return Double.valueOf(Double.parseDouble(token));
        }

        private void expectWord(String word) {
            if (!text.startsWith(word, position)) throw fail();
            position += word.length();
        }

        private void skipSpace() {
            while (position < text.length()) {
                char c = text.charAt(position);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') position++;
                else break;
            }
        }

        private boolean peek(char c) {
            return position < text.length() && text.charAt(position) == c;
        }

        private static boolean isDigit(char c) {
            return c >= '0' && c <= '9';
        }

        private IllegalArgumentException fail() {
            return new IllegalArgumentException("invalid JSON at " + position);
        }
    }

    private static long asLong(Object value, long fallback) {
        if (value instanceof Number) return ((Number) value).longValue();
        return fallback;
    }

    private static boolean asBoolean(Object value, boolean fallback) {
        if (value instanceof Boolean) return ((Boolean) value).booleanValue();
        return fallback;
    }

    private static String asString(Object value) {
        return value instanceof String ? (String) value : "";
    }

    private static int nonNegativeInt(Object value) {
        long number = asLong(value, 0);
        if (number <= 0) return 0;
        if (number > Integer.MAX_VALUE) return Integer.MAX_VALUE;
        return (int) number;
    }

    private static String clean(String value, int max) {
        if (value == null || value.isEmpty()) return "";
        StringBuilder out = new StringBuilder(Math.min(value.length(), max));
        for (int i = 0; i < value.length() && out.length() < max; i++) {
            char c = value.charAt(i);
            out.append(c < 0x20 || c == 0x7F ? ' ' : c);
        }
        return out.toString();
    }
}
