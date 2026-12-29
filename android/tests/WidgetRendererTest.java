package ir.aturzone.dshremote;

import ir.aturzone.dshremote.WidgetRenderer.Action;
import ir.aturzone.dshremote.WidgetRenderer.Counts;
import ir.aturzone.dshremote.WidgetRenderer.Health;
import ir.aturzone.dshremote.WidgetRenderer.RecentView;
import ir.aturzone.dshremote.WidgetRenderer.ServerView;
import ir.aturzone.dshremote.WidgetRenderer.Snapshot;
import ir.aturzone.dshremote.WidgetRenderer.State;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/** Host-JVM tests for snapshot parsing, widget view models, sizing and link validation. */
final class WidgetRendererTest {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    private static final long NOW = utc(2026, 12, 29, 14, 32);
    private static int checks;

    public static void main(String[] arguments) {
        TimeZone original = TimeZone.getDefault();
        TimeZone.setDefault(UTC);
        try {
            parse();
            statePriority();
            timeLabels();
            serverView();
            recentView();
            actions();
            links();
        } finally {
            TimeZone.setDefault(original);
        }
        System.out.println(checks + " checks passed");
    }

    private static void parse() {
        String json = snapshot(false, false, 3, NOW,
                server(3, "Workstation", "dsh.example.com", 2, "ok", NOW, 2, 3, 1, "s-1",
                        recent("s-1", "Fix login redirect", "api", NOW - 30_000, "input"),
                        recent("s-2", "Drawer spec", "dsh", NOW - 100_000, "running")));
        Snapshot snapshot = WidgetRenderer.parseSnapshot(json);
        equal(Snapshot.EMPTY.schema, snapshot.schema);
        equal(1, snapshot.schema);
        equal(NOW, snapshot.generatedAt);
        no(snapshot.hideTitles);
        no(snapshot.voiceReady);
        equal(3L, snapshot.current);
        equal(1, snapshot.servers.size());
        WidgetRenderer.Server server = snapshot.servers.get(0);
        equal(3L, server.id);
        equal("Workstation", server.name);
        equal("dsh.example.com", server.host);
        equal(2L, server.imageRev);
        equal(Health.OK, server.health);
        equal(NOW, server.lastOkAt);
        equal(2, server.counts.running);
        equal(3, server.counts.unread);
        equal(1, server.counts.needsInput);
        equal("s-1", server.firstInputSessionId);
        equal(2, server.recent.size());
        equal("Fix login redirect", server.recent.get(0).title);
        equal("api", server.recent.get(0).workspace);
        equal(State.INPUT, server.recent.get(0).state);
        equal(State.RUNNING, server.recent.get(1).state);
        equal(server, snapshot.currentServer());

        Snapshot flags = Snapshot.parse(snapshot(true, true, 3, NOW, server(3, "A", "h", 0, "offline", 0, 0, 0, 0, "",
                recent("s", "T", "W", 0, "failed"))));
        yes(flags.hideTitles);
        yes(flags.voiceReady);
        equal(Health.OFFLINE, flags.servers.get(0).health);
        equal(State.FAILED, flags.servers.get(0).recent.get(0).state);

        // Limits: at most 4 servers and 8 recent rows.
        StringBuilder manyServers = new StringBuilder();
        for (int i = 1; i <= 5; i++) {
            if (i > 1) manyServers.append(',');
            manyServers.append(server(i, "S" + i, "h" + i, 0, "ok", 0, 0, 0, 0, ""));
        }
        equal(4, Snapshot.parse(snapshot(false, false, 1, 1, manyServers.toString())).servers.size());
        StringBuilder manyRecent = new StringBuilder();
        for (int i = 1; i <= 9; i++) {
            if (i > 1) manyRecent.append(',');
            manyRecent.append(recent("s" + i, "T" + i, "W", i, "idle"));
        }
        equal(8, Snapshot.parse(snapshot(false, false, 1, 1,
                server(1, "A", "h", 0, "ok", 0, 0, 0, 0, "", manyRecent.toString()))).servers.get(0).recent.size());

        // Malformed or unsupported input is an empty snapshot, not an exception.
        for (String bad : new String[] {null, "", " ", "{", "[]", "null", "true",
                "{\"schema\":2,\"servers\":[]}", "{\"schema\":1,\"servers\":[]} trailing",
                "{\"schema\":1,\"servers\":[}"}) {
            Snapshot empty = WidgetRenderer.parseSnapshot(bad);
            yes(empty.servers.isEmpty());
            equal(null, empty.currentServer());
        }
        Snapshot noSchema = Snapshot.parse("{\"servers\":[]}");
        yes(noSchema.servers.isEmpty());

        // Unknown health and state fall back safely; negative counts become zero; strings are cleaned.
        String weird = "{\"schema\":1,\"generatedAt\":-5,\"current\":-2,"
                + "\"servers\":[{\"id\":7,\"name\":\"A\\u00e9\",\"host\":\"h\",\"health\":\"what\","
                + "\"counts\":{\"running\":-1,\"unread\":\"x\",\"needsInput\":9999999999},"
                + "\"recent\":[{\"sessionId\":\"s1\",\"title\":\"Fix \\\"login\\\"\\nline\",\"state\":\"weird\"},"
                + "{\"sessionId\":\"s2\",\"title\":\"" + "x".repeat(600) + "\"}]}]}";
        Snapshot cleaned = WidgetRenderer.parseSnapshot(weird);
        equal(0L, cleaned.generatedAt);
        equal(0L, cleaned.current);
        WidgetRenderer.Server odd = cleaned.servers.get(0);
        equal(Health.UNKNOWN, odd.health);
        equal("A\u00e9", odd.name);
        equal(0, odd.counts.running);
        equal(0, odd.counts.unread);
        equal(Integer.MAX_VALUE, odd.counts.needsInput);
        equal(State.IDLE, odd.recent.get(0).state);
        equal("Fix \"login\" line", odd.recent.get(0).title);
        equal(512, odd.recent.get(1).title.length());
        Snapshot derived = Snapshot.parse("{\"schema\":1,\"current\":1,\"servers\":[{\"id\":1,"
                + "\"recent\":[{\"sessionId\":\"s\",\"pendingInput\":true,\"running\":true}]}]}");
        equal(State.INPUT, derived.servers.get(0).recent.get(0).state);

        // Invalid server ids are skipped; escaped Unicode survives.
        Snapshot skipped = Snapshot.parse("{\"schema\":1,\"servers\":[{\"id\":0},{\"id\":4,\"name\":\"\\u0633\\u0631\\u0648\\u0631\"}]}");
        equal(1, skipped.servers.size());
        equal(4L, skipped.servers.get(0).id);
        equal("\u0633\u0631\u0648\u0631", skipped.servers.get(0).name);
        equal(0, Snapshot.EMPTY.servers.size());
    }

    private static void statePriority() {
        equal(State.INPUT, WidgetRenderer.deriveState(true, true, true, true));
        equal(State.RUNNING, WidgetRenderer.deriveState(false, true, true, true));
        equal(State.UNREAD, WidgetRenderer.deriveState(false, false, true, true));
        equal(State.FAILED, WidgetRenderer.deriveState(false, false, false, true));
        equal(State.IDLE, WidgetRenderer.deriveState(false, false, false, false));
        equal(State.INPUT, State.values()[0]);
        equal(State.RUNNING, State.values()[1]);
        equal(State.UNREAD, State.values()[2]);
        equal(State.FAILED, State.values()[3]);
        equal(State.IDLE, State.values()[4]);
        equal(State.INPUT, State.parse("input"));
        equal(State.RUNNING, State.parse("running"));
        equal(State.UNREAD, State.parse("unread"));
        equal(State.FAILED, State.parse("failed"));
        equal(State.IDLE, State.parse("idle"));
        equal(State.IDLE, State.parse("bogus"));
        equal(Health.OK, Health.parse("ok"));
        equal(Health.OFFLINE, Health.parse("offline"));
        equal(Health.SIGNIN, Health.parse("signin"));
        equal(Health.ERROR, Health.parse("error"));
        equal(Health.UNKNOWN, Health.parse("unknown"));
    }

    private static void timeLabels() {
        equal("Updated 14:32", WidgetRenderer.freshness(NOW, NOW, UTC));
        equal("Updated Mon 14:32", WidgetRenderer.freshness(utc(2026, 12, 28, 14, 32), NOW, UTC));
        equal("", WidgetRenderer.freshness(0, NOW, UTC));
        equal("14:32", WidgetRenderer.clockLabel(NOW, NOW, UTC));
        equal("", WidgetRenderer.clockLabel(0, NOW, UTC));
        equal("now", WidgetRenderer.shortTime(NOW - 30_000, NOW, UTC));
        equal("09:05", WidgetRenderer.shortTime(utc(2026, 12, 29, 9, 5), NOW, UTC));
        equal("Mon", WidgetRenderer.shortTime(utc(2026, 12, 28, 9, 5), NOW, UTC));
        equal("12 Nov", WidgetRenderer.shortTime(utc(2026, 11, 12, 9, 5), NOW, UTC));
        equal("", WidgetRenderer.shortTime(0, NOW, UTC));
    }

    private static void serverView() {
        String json = snapshot(false, false, 3, NOW,
                server(3, "Workstation", "dsh.example.com", 2, "ok", NOW, 2, 3, 1, "s-1",
                        recent("s-1", "Fix login redirect", "api", NOW - 30_000, "input")));
        Snapshot snapshot = Snapshot.parse(json);
        ServerView normal = WidgetRenderer.serverView(snapshot, 110, 110, NOW);
        no(normal.empty);
        equal(WidgetRenderer.LAYOUT_SERVER_DEFAULT, normal.layout);
        equal(3L, normal.serverId);
        equal("Workstation", normal.name);
        equal("dsh.example.com", normal.host);
        equal(2L, normal.imageRev);
        equal(Health.OK, normal.health);
        equal(2, normal.counts.running);
        equal(3, normal.counts.unread);
        equal(1, normal.counts.needsInput);
        yes(normal.showInput);
        equal("s-1", normal.inputSessionId);
        equal(NOW, normal.updatedAt);
        equal("14:32", normal.updatedClock);
        no(normal.showLast);
        yes(normal.hasLast);
        equal("Fix login redirect", normal.lastTitle);
        equal(State.INPUT, normal.lastState);
        no(normal.hideTitles);

        ServerView compact = WidgetRenderer.serverView(snapshot, 250, 40, NOW);
        equal(WidgetRenderer.LAYOUT_SERVER_COMPACT, compact.layout);
        no(compact.showLast);
        ServerView wide = WidgetRenderer.serverView(snapshot, 250, 110, NOW);
        equal(WidgetRenderer.LAYOUT_SERVER_WIDE, wide.layout);
        yes(wide.showLast);
        equal("Fix login redirect", wide.lastTitle);
        ServerView threeColumns = WidgetRenderer.serverView(snapshot, 180, 110, NOW);
        equal(WidgetRenderer.LAYOUT_SERVER_DEFAULT, threeColumns.layout);

        ServerView hidden = WidgetRenderer.serverView(Snapshot.parse(snapshot(true, false, 3, NOW,
                server(3, "Workstation", "dsh.example.com", 0, "ok", NOW, 0, 0, 0, "s-1",
                        recent("s-1", "Secret session title", "api", NOW, "idle")))), 250, 110, NOW);
        yes(hidden.hideTitles);
        equal("api", hidden.lastTitle);
        no(hidden.lastTitle.contains("Secret"));
        no(hidden.showInput);
        equal("", hidden.inputSessionId);

        ServerView invalidInput = WidgetRenderer.serverView(Snapshot.parse(snapshot(false, false, 3, NOW,
                server(3, "W", "h", 0, "ok", NOW, 0, 0, 2, "bad id/slash",
                        recent("s-1", "T", "W", NOW, "input")))), 110, 110, NOW);
        yes(invalidInput.showInput);
        equal("", invalidInput.inputSessionId);

        ServerView unnamed = WidgetRenderer.serverView(Snapshot.parse(snapshot(false, false, 3, 0,
                server(3, "", "host.example", 0, "unknown", 0, 0, 0, 0, "", ""))), 110, 110, NOW);
        equal("host.example", unnamed.name);
        equal(Health.UNKNOWN, unnamed.health);
        equal("", unnamed.updatedClock);

        ServerView lastOk = WidgetRenderer.serverView(Snapshot.parse(snapshot(false, false, 3, 0,
                server(3, "W", "h", 0, "offline", NOW, 0, 0, 0, "", ""))), 110, 110, NOW);
        equal(NOW, lastOk.updatedAt);
        equal("14:32", lastOk.updatedClock);
        equal(Health.OFFLINE, lastOk.health);

        ServerView missingCurrent = WidgetRenderer.serverView(Snapshot.parse(snapshot(false, false, 9, NOW,
                server(3, "W", "h", 0, "ok", NOW, 0, 0, 0, "", ""))), 110, 110, NOW);
        yes(missingCurrent.empty);
        equal(WidgetRenderer.LAYOUT_EMPTY, missingCurrent.layout);
        equal(Health.UNKNOWN, missingCurrent.health);
        yes(WidgetRenderer.serverView(null, 110, 110, NOW).empty);
        yes(WidgetRenderer.serverView(Snapshot.EMPTY, 110, 110, NOW).empty);
    }

    private static void recentView() {
        String json = snapshot(false, false, 3, NOW,
                server(3, "Workstation", "dsh.example.com", 2, "ok", NOW, 1, 2, 0, "s-1",
                        recent("s-1", "Fix login redirect", "api", NOW - 30_000, "input"),
                        recent("s-2", "Drawer spec", "dsh", NOW - 120_000, "running"),
                        recent("s-3", "Release notes", "docs", utc(2026, 12, 29, 9, 0), "unread"),
                        recent("s-4", "Failed turn", "api", NOW - 200_000, "failed"),
                        recent("s-5", "Idle session", "dsh", NOW - 300_000, "idle")));
        Snapshot snapshot = Snapshot.parse(json);
        RecentView normal = WidgetRenderer.recentView(snapshot, 250, 110, NOW);
        no(normal.empty);
        no(normal.noRows);
        equal(3, normal.rows.size());
        equal(3L, normal.serverId);
        equal("Workstation", normal.name);
        equal("dsh.example.com", normal.host);
        equal(2L, normal.imageRev);
        equal(Health.OK, normal.health);
        equal("14:32", normal.updatedClock);
        equal("s-1", normal.rows.get(0).sessionId);
        equal("Fix login redirect", normal.rows.get(0).title);
        equal("api", normal.rows.get(0).workspace);
        equal("now", normal.rows.get(0).time);
        equal(State.INPUT, normal.rows.get(0).state);
        equal(WidgetRenderer.State.RUNNING, normal.rows.get(1).state);
        equal("09:00", normal.rows.get(2).time);
        equal(State.UNREAD, normal.rows.get(2).state);

        equal(3, WidgetRenderer.recentRowLimit(110));
        equal(4, WidgetRenderer.recentRowLimit(150));
        equal(5, WidgetRenderer.recentRowLimit(200));
        equal(6, WidgetRenderer.recentRowLimit(250));
        equal(3, WidgetRenderer.recentView(snapshot, 180, 110, NOW).rows.size());
        equal(4, WidgetRenderer.recentView(snapshot, 250, 150, NOW).rows.size());
        equal(5, WidgetRenderer.recentView(snapshot, 320, 200, NOW).rows.size());
        equal(5, WidgetRenderer.recentView(snapshot, 320, 250, NOW).rows.size());

        Snapshot two = Snapshot.parse(snapshot(false, false, 3, NOW,
                server(3, "W", "h", 0, "ok", NOW, 0, 0, 0, "",
                        recent("s-1", "One", "w", NOW, "idle"),
                        recent("s-2", "Two", "w", NOW, "idle"))));
        RecentView fewer = WidgetRenderer.recentView(two, 320, 250, NOW);
        equal(2, fewer.rows.size());
        no(fewer.noRows);

        Snapshot invalidRows = Snapshot.parse(snapshot(false, false, 3, NOW,
                server(3, "W", "h", 0, "ok", NOW, 0, 0, 0, "",
                        recent("bad id/slash", "Hidden", "w", NOW, "idle"),
                        recent("", "Empty", "w", NOW, "idle"),
                        recent("s-ok", "Shown", "w", NOW, "idle"))));
        RecentView filtered = WidgetRenderer.recentView(invalidRows, 250, 110, NOW);
        equal(1, filtered.rows.size());
        equal("s-ok", filtered.rows.get(0).sessionId);

        Snapshot noRows = Snapshot.parse(snapshot(false, false, 3, NOW,
                server(3, "W", "h", 0, "ok", NOW, 0, 0, 0, "")));
        RecentView emptyRows = WidgetRenderer.recentView(noRows, 250, 110, NOW);
        no(emptyRows.empty);
        yes(emptyRows.noRows);
        equal(0, emptyRows.rows.size());

        Snapshot hidden = Snapshot.parse(snapshot(true, false, 3, NOW,
                server(3, "W", "h", 0, "ok", NOW, 0, 0, 0, "",
                        recent("s-1", "Secret title", "api", NOW, "unread"))));
        RecentView hiddenRows = WidgetRenderer.recentView(hidden, 250, 110, NOW);
        equal("api", hiddenRows.rows.get(0).title);
        equal("", hiddenRows.rows.get(0).workspace);
        yes(hiddenRows.rows.get(0).hideTitles);
        no(hiddenRows.rows.get(0).title.contains("Secret"));

        Snapshot offline = Snapshot.parse(snapshot(false, false, 3, NOW,
                server(3, "W", "h", 0, "offline", NOW, 0, 0, 0, "",
                        recent("s-1", "Still here", "api", NOW, "idle"))));
        RecentView offlineRows = WidgetRenderer.recentView(offline, 250, 110, NOW);
        no(offlineRows.empty);
        equal(Health.OFFLINE, offlineRows.health);
        equal(1, offlineRows.rows.size());

        RecentView empty = WidgetRenderer.recentView(Snapshot.EMPTY, 250, 110, NOW);
        yes(empty.empty);
        equal(0, empty.rows.size());
        no(empty.noRows);
        yes(WidgetRenderer.recentView(null, 250, 110, NOW).empty);
    }

    private static void actions() {
        Snapshot voiceOff = Snapshot.parse(snapshot(false, false, 3, NOW,
                server(3, "W", "h", 0, "ok", NOW, 0, 0, 0, "")));
        List<Action> off = WidgetRenderer.actions(voiceOff, 250);
        equal(3, off.size());
        equal(WidgetIntents.ACTION_NEW, off.get(0).kind);
        equal(WidgetIntents.ACTION_SEARCH, off.get(1).kind);
        equal(WidgetIntents.ACTION_SCAN, off.get(2).kind);
        yes(off.get(0).tokenRequired);
        no(off.get(1).tokenRequired);
        no(off.get(2).tokenRequired);
        equal(3L, off.get(0).serverId);
        equal(3L, off.get(1).serverId);
        equal(0L, off.get(2).serverId);

        Snapshot voiceOn = Snapshot.parse(snapshot(false, true, 3, NOW,
                server(3, "W", "h", 0, "ok", NOW, 0, 0, 0, "")));
        List<Action> on = WidgetRenderer.actions(voiceOn, 250);
        equal(4, on.size());
        equal(WidgetIntents.ACTION_NEW, on.get(0).kind);
        equal(WidgetIntents.ACTION_SEARCH, on.get(1).kind);
        equal(WidgetIntents.ACTION_DICTATE, on.get(2).kind);
        equal(WidgetIntents.ACTION_SCAN, on.get(3).kind);
        yes(on.get(2).tokenRequired);
        equal(3L, on.get(2).serverId);

        equal(2, WidgetRenderer.actions(voiceOn, 110).size());
        equal(WidgetIntents.ACTION_NEW, WidgetRenderer.actions(voiceOn, 110).get(0).kind);
        equal(WidgetIntents.ACTION_SCAN, WidgetRenderer.actions(voiceOn, 110).get(1).kind);
        equal(2, WidgetRenderer.actions(voiceOff, 110).size());
        equal(3, WidgetRenderer.actions(voiceOn, 180).size());
        equal(WidgetIntents.ACTION_SCAN, WidgetRenderer.actions(voiceOn, 180).get(2).kind);
        equal(3, WidgetRenderer.actions(voiceOff, 180).size());

        Snapshot noServer = Snapshot.parse(snapshot(false, true, 9, NOW,
                server(3, "W", "h", 0, "ok", NOW, 0, 0, 0, "")));
        List<Action> orphan = WidgetRenderer.actions(noServer, 250);
        equal(0L, orphan.get(0).serverId);
        equal(0L, orphan.get(1).serverId);
        equal(0L, orphan.get(2).serverId);
        equal(3, WidgetRenderer.actions(null, 250).size());
    }

    private static void links() {
        for (String id : new String[] {"s-1", "a.b_c:d", "A", "x".repeat(128), "0"}) {
            yes(WidgetIntents.validId(id));
        }
        for (String id : new String[] {null, "", "a b", "a/b", "a&b", "a?b", "a#b", "a=b", "é",
                "x".repeat(129), "a\nb"}) {
            no(WidgetIntents.validId(id));
        }
        for (String action : new String[] {"open", "new", "search", "dictate", "scan"}) {
            yes(WidgetIntents.validAction(action));
        }
        no(WidgetIntents.validAction(null));
        no(WidgetIntents.validAction("delete"));
        yes(WidgetIntents.tokenRequired("new"));
        yes(WidgetIntents.tokenRequired("dictate"));
        no(WidgetIntents.tokenRequired("open"));
        no(WidgetIntents.tokenRequired("search"));
        no(WidgetIntents.tokenRequired("scan"));

        equal("dshremote://open?server=3&session=s-1&ws=w1",
                WidgetIntents.uriString("open", 3, "s-1", "w1"));
        equal("dshremote://open?server=3&ws=w1",
                WidgetIntents.uriString("open", 3, "bad id/slash", "w1"));
        equal("dshremote://open?session=s-1",
                WidgetIntents.uriString("open", 0, "s-1", null));
        equal("dshremote://new?server=3&ws=w1", WidgetIntents.uriString("new", 3, null, "w1"));
        equal("dshremote://search?server=3", WidgetIntents.uriString("search", 3, null, null));
        equal("dshremote://dictate?server=3", WidgetIntents.uriString("dictate", 3, null, null));
        equal("dshremote://scan", WidgetIntents.uriString("scan", 0, null, null));
        Set<String> unique = new HashSet<>();
        for (String action : new String[] {"open", "new", "search", "dictate", "scan"}) {
            unique.add(WidgetIntents.uriString(action, 3, "s-1", "w1"));
        }
        equal(5, unique.size());
        try {
            WidgetIntents.uriString("unknown", 3, null, null);
            throw new AssertionError("unknown action was accepted");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    private static long utc(int year, int month, int day, int hour, int minute) {
        Calendar calendar = Calendar.getInstance(UTC, Locale.US);
        calendar.clear();
        calendar.set(year, month - 1, day, hour, minute, 0);
        return calendar.getTimeInMillis();
    }

    private static String snapshot(boolean hideTitles, boolean voiceReady, long current, long generatedAt,
            String... servers) {
        return "{\"schema\":1,\"generatedAt\":" + generatedAt + ",\"hideTitles\":" + hideTitles
                + ",\"voiceReady\":" + voiceReady + ",\"current\":" + current + ",\"servers\":[" + join(servers) + "]}";
    }

    private static String server(long id, String name, String host, long imageRev, String health, long lastOkAt,
            int running, int unread, int needsInput, String firstInput, String... recent) {
        return "{\"id\":" + id + ",\"name\":" + quote(name) + ",\"host\":" + quote(host)
                + ",\"imageRev\":" + imageRev + ",\"health\":" + quote(health) + ",\"lastOkAt\":" + lastOkAt
                + ",\"counts\":{\"running\":" + running + ",\"unread\":" + unread + ",\"needsInput\":" + needsInput
                + "},\"firstInputSessionId\":" + quote(firstInput) + ",\"recent\":[" + join(recent) + "]}";
    }

    private static String recent(String id, String title, String workspace, long updatedAt, String state) {
        return "{\"sessionId\":" + quote(id) + ",\"title\":" + quote(title) + ",\"workspace\":" + quote(workspace)
                + ",\"updatedAt\":" + updatedAt + ",\"state\":" + quote(state) + "}";
    }

    private static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static String join(String[] values) {
        List<String> list = new ArrayList<>();
        for (String value : values) list.add(value);
        return String.join(",", list);
    }

    private static void equal(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected " + expected + " but got " + actual);
        }
        checks++;
    }

    private static void yes(boolean value) {
        equal(true, value);
    }

    private static void no(boolean value) {
        equal(false, value);
    }
}
