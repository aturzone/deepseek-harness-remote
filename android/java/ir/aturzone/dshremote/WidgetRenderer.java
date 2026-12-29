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
        UNREAD,
        FAILED,
        IDLE;

        static State parse(String value) {
            if ("input".equals(value)) return INPUT;
            if ("running".equals(value)) return RUNNING;
            if ("unread".equals(value)) return UNREAD;
            if ("failed".equals(value)) return FAILED;
            return IDLE;
        }
    }

    /** Row state in DSH attention order: input, running, unread, failed, idle. */
    static State deriveState(boolean needsInput, boolean running, boolean unread, boolean failed) {
        if (needsInput) return State.INPUT;
        if (running) return State.RUNNING;
        if (unread) return State.UNREAD;
        if (failed) return State.FAILED;
        return State.IDLE;
    }

    static final class Counts {
        static final Counts ZERO = new Counts(0, 0, 0);
        final int running;
        final int unread;
        final int needsInput;

        Counts(int running, int unread, int needsInput) {
            this.running = running;
            this.unread = unread;
            this.needsInput = needsInput;
        }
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

        Server(long id, String name, String host, long imageRev, Health health, long lastOkAt, Counts counts,
                String firstInputSessionId, List<Recent> recent) {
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
        static final Snapshot EMPTY = new Snapshot(SNAPSHOT_SCHEMA, 0, false, false, 0, Collections.emptyList());
        final int schema;
        final long generatedAt;
        final boolean hideTitles;
        final boolean voiceReady;
        final long current;
        final List<Server> servers;

        Snapshot(int schema, long generatedAt, boolean hideTitles, boolean voiceReady, long current,
                List<Server> servers) {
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
        final long imageRev;
        final Health health;
        final Counts counts;
        final boolean showInput;
        final String inputSessionId;
        final long updatedAt;
        final String updatedClock;
        final boolean showLast;
        final boolean hasLast;
        final String lastTitle;
        final State lastState;
        final boolean hideTitles;

        ServerView(boolean empty, String layout, long serverId, String name, String host, long imageRev, Health health,
                Counts counts, boolean showInput, String inputSessionId, long updatedAt, String updatedClock,
                boolean showLast, boolean hasLast, String lastTitle, State lastState, boolean hideTitles) {
            this.empty = empty;
            this.layout = layout;
            this.serverId = serverId;
            this.name = name;
            this.host = host;
            this.imageRev = imageRev;
            this.health = health;
            this.counts = counts;
            this.showInput = showInput;
            this.inputSessionId = inputSessionId;
            this.updatedAt = updatedAt;
            this.updatedClock = updatedClock;
            this.showLast = showLast;
            this.hasLast = hasLast;
            this.lastTitle = lastTitle;
            this.lastState = lastState;
            this.hideTitles = hideTitles;
        }

        static ServerView empty() {
            return new ServerView(true, LAYOUT_EMPTY, 0, "", "", 0, Health.UNKNOWN, Counts.ZERO, false, "", 0, "",
                    false, false, "", State.IDLE, false);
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

        RecentView(boolean empty, long serverId, String name, String host, long imageRev, Health health, long updatedAt,
                String updatedClock, List<RecentRow> rows, boolean noRows) {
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
            return new RecentView(true, 0, "", "", 0, Health.UNKNOWN, 0, "", Collections.emptyList(), false);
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
        return new Snapshot(SNAPSHOT_SCHEMA, generatedAt, hideTitles, voiceReady, current, servers);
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
                    nonNegativeInt(c.get("needsInput")));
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
        return new Server(id, name, host, imageRev, health, lastOkAt, counts, firstInput, recent);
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

    static ServerView serverView(Snapshot snapshot, int widthDp, int heightDp, long now) {
        Snapshot source = snapshot == null ? Snapshot.EMPTY : snapshot;
        Server server = source.currentServer();
        if (server == null) return ServerView.empty();
        String layout = serverLayout(widthDp, heightDp);
        String name = server.name.isEmpty() ? server.host : server.name;
        long updatedAt = source.generatedAt > 0 ? source.generatedAt : server.lastOkAt;
        String clock = clockLabel(updatedAt, now, null);
        boolean showInput = server.counts.needsInput > 0;
        String inputSession = showInput && WidgetIntents.validId(server.firstInputSessionId)
                ? server.firstInputSessionId : "";
        boolean showLast = LAYOUT_SERVER_WIDE.equals(layout);
        Recent last = server.recent.isEmpty() ? null : server.recent.get(0);
        boolean hasLast = last != null;
        String lastTitle = "";
        State lastState = State.IDLE;
        if (last != null) {
            lastState = last.state;
            lastTitle = source.hideTitles ? last.workspace : last.title;
        }
        return new ServerView(false, layout, server.id, name, server.host, server.imageRev, server.health,
                server.counts, showInput, inputSession, updatedAt, clock, showLast, hasLast, lastTitle, lastState,
                source.hideTitles);
    }

    static RecentView recentView(Snapshot snapshot, int widthDp, int heightDp, long now) {
        Snapshot source = snapshot == null ? Snapshot.EMPTY : snapshot;
        Server server = source.currentServer();
        if (server == null) return RecentView.empty();
        String name = server.name.isEmpty() ? server.host : server.name;
        long updatedAt = source.generatedAt > 0 ? source.generatedAt : server.lastOkAt;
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
        return new RecentView(false, server.id, name, server.host, server.imageRev, server.health, updatedAt, clock,
                rows, rows.isEmpty());
    }

    static List<Action> actions(Snapshot snapshot, int widthDp) {
        Snapshot source = snapshot == null ? Snapshot.EMPTY : snapshot;
        Server current = source.currentServer();
        long serverId = current == null ? 0 : current.id;
        List<Action> full = new ArrayList<>();
        full.add(new Action(WidgetIntents.ACTION_NEW, serverId));
        full.add(new Action(WidgetIntents.ACTION_SEARCH, serverId));
        if (source.voiceReady) full.add(new Action(WidgetIntents.ACTION_DICTATE, serverId));
        full.add(new Action(WidgetIntents.ACTION_SCAN, 0));
        if (widthDp < 150) return pick(full, WidgetIntents.ACTION_NEW, WidgetIntents.ACTION_SCAN);
        if (widthDp < 210) {
            return pick(full, WidgetIntents.ACTION_NEW, WidgetIntents.ACTION_SEARCH, WidgetIntents.ACTION_SCAN);
        }
        return full;
    }

    private static List<Action> pick(List<Action> actions, String... kinds) {
        List<Action> out = new ArrayList<>();
        for (String kind : kinds) {
            for (Action action : actions) {
                if (action.kind.equals(kind)) {
                    out.add(action);
                    break;
                }
            }
        }
        return out;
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
        if (difference >= 0 && difference < 5 * 60_000L) return "now";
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

    static RemoteViews render(Context context, int kind, Bundle options, Snapshot snapshot, long now) {
        if (kind == KIND_SERVER) {
            int width = option(options, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110);
            int height = option(options, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110);
            return renderServer(context, snapshot, width, height, now);
        }
        if (kind == KIND_RECENT) {
            int width = option(options, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250);
            int height = option(options, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110);
            return renderRecent(context, snapshot, width, height, now);
        }
        if (kind == KIND_ACTIONS) {
            int width = option(options, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250);
            int height = option(options, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40);
            return renderActions(context, snapshot, width, height, now);
        }
        return null;
    }

    private static int option(Bundle options, String key, int fallback) {
        if (options == null) return fallback;
        int value = options.getInt(key, fallback);
        return value > 0 ? value : fallback;
    }

    // ---------------------------------------------------------------------------------------------
    // Binding

    static RemoteViews renderServer(Context context, Snapshot snapshot, int widthDp, int heightDp, long now) {
        ServerView view = serverView(snapshot, widthDp, heightDp, now);
        if (view.empty) return emptyViews(context);
        int layout = LAYOUT_SERVER_COMPACT.equals(view.layout) ? R.layout.widget_server_compact
                : LAYOUT_SERVER_WIDE.equals(view.layout) ? R.layout.widget_server_wide
                        : R.layout.widget_server_default;
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);
        String name = view.name.isEmpty() ? context.getString(R.string.widget_server_label) : view.name;
        String healthLabel = healthLabel(context, view.health);
        String countsLabel = countsLabel(context, view.counts);
        String updatedLabel = updatedLabel(context, view.updatedClock);
        String markSource = view.host.isEmpty() ? Long.toString(view.serverId) : view.host;
        int markDp = LAYOUT_SERVER_COMPACT.equals(view.layout) ? 30
                : LAYOUT_SERVER_WIDE.equals(view.layout) ? 36 : 34;
        Bitmap mark = MarkBitmap.forServer(context, view.serverId, view.imageRev, markSource, dpToPx(context, markDp));
        views.setImageViewBitmap(R.id.widget_server_mark, mark);
        views.setTextViewText(R.id.widget_server_name, name);
        views.setImageViewResource(R.id.widget_server_health_dot, healthDrawable(view.health));
        PendingIntent rootIntent = WidgetIntents.open(context, view.serverId, null, null);
        views.setOnClickPendingIntent(R.id.widget_server_root, rootIntent);
        String rootDescription = description(context, name, view.health, view.counts,
                context.getString(R.string.widget_open));

        if (LAYOUT_SERVER_COMPACT.equals(view.layout)) {
            String status = countsLabel.isEmpty() ? healthLabel
                    : healthLabel + context.getString(R.string.widget_separator) + countsLabel;
            views.setTextViewText(R.id.widget_server_compact_status, status);
            views.setContentDescription(R.id.widget_server_root, rootDescription);
            PendingIntent statusIntent = !view.inputSessionId.isEmpty()
                    ? WidgetIntents.open(context, view.serverId, view.inputSessionId, null) : rootIntent;
            views.setOnClickPendingIntent(R.id.widget_server_compact_status_row, statusIntent);
            String statusAction = !view.inputSessionId.isEmpty()
                    ? context.getString(R.string.widget_open_session)
                    : context.getString(R.string.widget_open);
            String statusDescription = view.showInput
                    ? context.getString(R.string.widget_needs_input, view.counts.needsInput) + ". " + statusAction
                    : status + ". " + statusAction;
            views.setContentDescription(R.id.widget_server_compact_status_row, statusDescription);
            return views;
        }

        views.setTextViewText(R.id.widget_server_health, healthLabel);
        views.setContentDescription(R.id.widget_server_root, rootDescription);
        views.setTextViewText(R.id.widget_server_updated, updatedLabel);
        int inputVisibility = view.showInput ? View.VISIBLE : View.GONE;
        views.setViewVisibility(R.id.widget_server_input_row, inputVisibility);
        if (view.showInput) {
            String inputLabel = context.getString(R.string.widget_needs_input, view.counts.needsInput);
            views.setTextViewText(R.id.widget_server_input, inputLabel);
            PendingIntent inputIntent = !view.inputSessionId.isEmpty()
                    ? WidgetIntents.open(context, view.serverId, view.inputSessionId, null) : rootIntent;
            views.setOnClickPendingIntent(R.id.widget_server_input_row, inputIntent);
            String action = view.inputSessionId.isEmpty() ? context.getString(R.string.widget_open)
                    : context.getString(R.string.widget_open_session);
            views.setContentDescription(R.id.widget_server_input_row, inputLabel + ". " + action);
        }
        if (countsLabel.isEmpty()) {
            views.setViewVisibility(R.id.widget_server_counts, View.GONE);
        } else {
            views.setViewVisibility(R.id.widget_server_counts, View.VISIBLE);
            views.setTextViewText(R.id.widget_server_counts, countsLabel);
        }

        if (LAYOUT_SERVER_WIDE.equals(view.layout)) {
            views.setOnClickPendingIntent(R.id.widget_server_add,
                    WidgetIntents.newSession(context, view.serverId, null));
            views.setContentDescription(R.id.widget_server_add,
                    context.getString(R.string.widget_plus_description));
            String lastText;
            if (!view.hasLast) {
                lastText = context.getString(R.string.widget_no_recent);
            } else if (!view.lastTitle.isEmpty()) {
                lastText = context.getString(R.string.widget_last_session, view.lastTitle);
            } else if (view.hideTitles) {
                lastText = context.getString(R.string.widget_last_session, stateLabel(context, view.lastState));
            } else {
                lastText = context.getString(R.string.widget_last_session,
                        context.getString(R.string.widget_untitled_session));
            }
            views.setTextViewText(R.id.widget_server_last, lastText);
        }
        return views;
    }

    static RemoteViews renderRecent(Context context, Snapshot snapshot, int widthDp, int heightDp, long now) {
        RecentView view = recentView(snapshot, widthDp, heightDp, now);
        if (view.empty) return emptyViews(context);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_recent);
        String name = view.name.isEmpty() ? context.getString(R.string.widget_server_label) : view.name;
        String healthLabel = healthLabel(context, view.health);
        String updatedLabel = updatedLabel(context, view.updatedClock);
        String status = view.health == Health.OK
                ? updatedLabel : healthLabel + context.getString(R.string.widget_separator) + updatedLabel;
        views.setTextViewText(R.id.widget_recent_name, name);
        views.setTextViewText(R.id.widget_recent_status, status);
        views.setImageViewResource(R.id.widget_recent_health_dot, healthDrawable(view.health));
        String markSource = view.host.isEmpty() ? Long.toString(view.serverId) : view.host;
        Bitmap mark = MarkBitmap.forServer(context, view.serverId, view.imageRev, markSource, dpToPx(context, 22));
        views.setImageViewBitmap(R.id.widget_recent_mark, mark);
        PendingIntent rootIntent = WidgetIntents.open(context, view.serverId, null, null);
        views.setOnClickPendingIntent(R.id.widget_recent_root, rootIntent);
        StringBuilder rootDescription = new StringBuilder(name).append(", ").append(healthLabel);
        if (view.noRows) rootDescription.append(", ").append(context.getString(R.string.widget_no_recent));
        rootDescription.append(". ").append(context.getString(R.string.widget_open));
        views.setContentDescription(R.id.widget_recent_root, rootDescription.toString());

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
        String openSession = context.getString(R.string.widget_open_session);
        for (int i = 0; i < rowIds.length; i++) {
            if (i >= view.rows.size()) {
                views.setViewVisibility(rowIds[i], View.GONE);
                continue;
            }
            views.setViewVisibility(rowIds[i], View.VISIBLE);
            RecentRow row = view.rows.get(i);
            String stateLabel = stateLabel(context, row.state);
            String titleText;
            String workspaceText;
            if (row.hideTitles) {
                titleText = row.title.isEmpty() ? stateLabel : row.title;
                workspaceText = stateLabel;
            } else {
                titleText = row.title.isEmpty() ? context.getString(R.string.widget_untitled_session) : row.title;
                workspaceText = row.workspace;
            }
            views.setImageViewResource(dotIds[i], stateDrawable(row.state));
            views.setTextViewText(titleIds[i], titleText);
            views.setTextViewText(workspaceIds[i], workspaceText);
            views.setViewVisibility(workspaceIds[i], workspaceText.isEmpty() ? View.GONE : View.VISIBLE);
            views.setTextViewText(timeIds[i], row.time);
            views.setOnClickPendingIntent(rowIds[i],
                    WidgetIntents.open(context, view.serverId, row.sessionId, null));
            StringBuilder description = new StringBuilder(titleText);
            if (!row.hideTitles || !titleText.equals(stateLabel)) {
                description.append(", ").append(stateLabel);
            }
            if (!row.hideTitles && !workspaceText.isEmpty()) description.append(", ").append(workspaceText);
            if (!row.time.isEmpty()) description.append(", ").append(row.time);
            description.append(". ").append(openSession);
            views.setContentDescription(rowIds[i], description.toString());
        }
        return views;
    }

    static RemoteViews renderActions(Context context, Snapshot snapshot, int widthDp, int heightDp, long now) {
        List<Action> actions = actions(snapshot, widthDp);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_actions);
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
            views.setViewVisibility(slots[i], View.VISIBLE);
            views.setImageViewResource(icons[i], actionIcon(action.kind));
            views.setTextViewText(labels[i], actionLabel(context, action.kind));
            String description = actionDescription(context, action.kind);
            views.setContentDescription(slots[i], description);
            views.setOnClickPendingIntent(slots[i],
                    WidgetIntents.pending(context, action.kind, action.serverId, null, null));
        }
        return views;
    }

    private static RemoteViews emptyViews(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_empty);
        views.setOnClickPendingIntent(R.id.widget_empty_root, WidgetIntents.scan(context));
        views.setContentDescription(R.id.widget_empty_root,
                context.getString(R.string.widget_empty_description));
        return views;
    }

    private static int dpToPx(Context context, int dp) {
        float density = context.getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    private static String healthLabel(Context context, Health health) {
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

    private static int healthDrawable(Health health) {
        switch (health) {
            case OK:
                return R.drawable.widget_health_ok;
            case OFFLINE:
                return R.drawable.widget_health_offline;
            case SIGNIN:
                return R.drawable.widget_health_signin;
            case ERROR:
                return R.drawable.widget_health_error;
            default:
                return R.drawable.widget_health_unknown;
        }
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
        if (WidgetIntents.ACTION_NEW.equals(kind)) return context.getString(R.string.widget_action_new);
        if (WidgetIntents.ACTION_SEARCH.equals(kind)) return context.getString(R.string.widget_action_search);
        if (WidgetIntents.ACTION_DICTATE.equals(kind)) return context.getString(R.string.widget_action_dictate);
        return context.getString(R.string.widget_action_scan);
    }

    private static String actionDescription(Context context, String kind) {
        if (WidgetIntents.ACTION_NEW.equals(kind)) {
            return context.getString(R.string.widget_action_new_description);
        }
        if (WidgetIntents.ACTION_SEARCH.equals(kind)) {
            return context.getString(R.string.widget_action_search_description);
        }
        if (WidgetIntents.ACTION_DICTATE.equals(kind)) {
            return context.getString(R.string.widget_action_dictate_description);
        }
        return context.getString(R.string.widget_action_scan_description);
    }

    private static int actionIcon(String kind) {
        if (WidgetIntents.ACTION_NEW.equals(kind)) return R.drawable.widget_ic_new;
        if (WidgetIntents.ACTION_SEARCH.equals(kind)) return R.drawable.widget_ic_search;
        if (WidgetIntents.ACTION_DICTATE.equals(kind)) return R.drawable.widget_ic_dictate;
        return R.drawable.widget_ic_scan;
    }

    private static String countsLabel(Context context, Counts counts) {
        String separator = context.getString(R.string.widget_separator);
        StringBuilder out = new StringBuilder();
        if (counts.needsInput > 0) {
            out.append(context.getString(R.string.widget_needs_input, counts.needsInput));
        }
        if (counts.running > 0) {
            if (out.length() > 0) out.append(separator);
            out.append(context.getString(R.string.widget_running, counts.running));
        }
        if (counts.unread > 0) {
            if (out.length() > 0) out.append(separator);
            out.append(context.getString(R.string.widget_unread, counts.unread));
        }
        return out.toString();
    }

    private static String updatedLabel(Context context, String clock) {
        if (clock == null || clock.isEmpty()) return context.getString(R.string.widget_not_updated);
        return context.getString(R.string.widget_updated, clock);
    }

    private static String description(Context context, String name, Health health, Counts counts, String action) {
        StringBuilder out = new StringBuilder(name).append(", ").append(healthLabel(context, health));
        if (counts.needsInput > 0) {
            out.append(", ").append(context.getString(R.string.widget_needs_input, counts.needsInput));
        }
        if (counts.running > 0) {
            out.append(", ").append(context.getString(R.string.widget_running, counts.running));
        }
        if (counts.unread > 0) {
            out.append(", ").append(context.getString(R.string.widget_unread, counts.unread));
        }
        out.append(". ").append(action);
        return out.toString();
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
