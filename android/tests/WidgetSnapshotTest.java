package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Host-JVM tests for the pure widget snapshot builder, parser, hash and debounce helpers. */
final class WidgetSnapshotTest {
    private static int checks;

    public static void main(String[] arguments) {
        buildAndLimits();
        privacyAndSanitizing();
        parsing();
        hashAndDebounce();
        members();
        groups();
        plan();
        System.out.println(checks + " checks passed");
    }

    private static WidgetSnapshot.SessionData row(String id, String title, String workspaceId,
            String workspaceTitle, long updatedAt, String state) {
        WidgetSnapshot.SessionData row = new WidgetSnapshot.SessionData();
        row.id = id;
        row.title = title;
        row.workspaceId = workspaceId;
        row.workspaceTitle = workspaceTitle;
        row.updatedAt = updatedAt;
        if ("input".equals(state)) row.pendingInput = "approval";
        else if ("running".equals(state)) row.running = true;
        else if ("unread".equals(state)) row.manualUnread = true;
        else if ("failed".equals(state)) row.failed = true;
        return row;
    }

    private static WidgetSnapshot.ServerData server(long id, String name, String base, int running, int unread,
            int input, String firstInput, WidgetSnapshot.SessionData... rows) {
        return new WidgetSnapshot.ServerData(id, name, base, id * 10, "ok", 1000 + id, running, unread, input,
                firstInput, Arrays.asList(rows));
    }

    private static void buildAndLimits() {
        List<WidgetSnapshot.ServerData> servers = new ArrayList<>();
        servers.add(server(1, "One", "https://one.example/", 0, 1, 0, "", row("s1", "T1", "w1", "api", 10, "idle")));
        servers.add(server(2, "Two", "https://two.example/", 1, 0, 1, "s2",
                row("s2", "T2", "w2", "dsh", 20, "input"), row("s3", "T3", "w2", "dsh", 30, "running")));
        servers.add(server(3, "Three", "https://three.example/", 0, 0, 0, ""));
        servers.add(server(4, "Four", "https://four.example/", 0, 0, 0, "",
                row("s4", "T4", "w4", "docs", 40, "unread")));
        servers.add(server(5, "Five", "https://five.example/", 0, 0, 0, ""));
        WidgetSnapshot.Data data = new WidgetSnapshot.Data(4, servers);
        String json = WidgetSnapshot.build(data, true, true, 5000L);
        Map<?, ?> top = Json.map(Json.parse(json));
        equal(1L, top.get("schema"));
        equal(5000L, top.get("generatedAt"));
        equal(Boolean.TRUE, top.get("hideTitles"));
        equal(Boolean.TRUE, top.get("voiceReady"));
        equal(4L, top.get("current"));
        List<?> out = Json.list(top.get("servers"));
        equal(4, out.size());
        // Active server leads, then Book order; only four servers are written.
        equal(4L, Json.map(out.get(0)).get("id"));
        equal(1L, Json.map(out.get(1)).get("id"));
        equal(2L, Json.map(out.get(2)).get("id"));
        equal(3L, Json.map(out.get(3)).get("id"));
        no(json.contains("\"id\":5"));

        Map<?, ?> two = Json.map(out.get(2));
        equal("Two", two.get("name"));
        equal("two.example", two.get("host"));
        equal(20L, two.get("imageRev"));
        equal("ok", two.get("health"));
        equal(1002L, two.get("lastOkAt"));
        Map<?, ?> counts = Json.map(two.get("counts"));
        equal(1L, counts.get("running"));
        equal(0L, counts.get("unread"));
        equal(1L, counts.get("needsInput"));
        equal("s2", two.get("firstInputSessionId"));
        List<?> recent = Json.list(two.get("recent"));
        equal(2, recent.size());
        equal("input", Json.map(recent.get(0)).get("state"));
        equal("running", Json.map(recent.get(1)).get("state"));
        equal("dsh", Json.map(recent.get(0)).get("workspace"));
        equal("input", Json.map(Json.list(Json.map(out.get(2)).get("recent")).get(0)).get("state"));
        equal("unread", Json.map(Json.list(Json.map(out.get(0)).get("recent")).get(0)).get("state"));

        // At most eight recent rows; invalid and duplicate ids and archived rows are skipped.
        List<WidgetSnapshot.SessionData> many = new ArrayList<>();
        for (int i = 0; i < 12; i++) many.add(row("r" + i, "Row " + i, "w", "Workspace", i, "idle"));
        WidgetSnapshot.SessionData archived = row("arch", "Archived", "w", "W", 99, "idle");
        archived.archived = true;
        many.add(archived);
        many.add(row("bad/id", "Bad", "w", "W", 100, "idle"));
        many.add(row("r0", "Duplicate", "w", "W", 101, "idle"));
        String capped = WidgetSnapshot.build(new WidgetSnapshot.Data(1,
                Arrays.asList(server(1, "A", "https://a.example/", 0, 0, 0, "", many.toArray(
                        new WidgetSnapshot.SessionData[0])))), false, false, 1L);
        List<?> recentCapped = Json.list(Json.map(Json.list(Json.map(Json.parse(capped)).get("servers")).get(0))
                .get("recent"));
        equal(8, recentCapped.size());
        equal("r0", Json.map(recentCapped.get(0)).get("sessionId"));
        equal("r7", Json.map(recentCapped.get(7)).get("sessionId"));
        no(capped.contains("Archived"));
        no(capped.contains("bad/id"));
        no(capped.contains("Duplicate"));

        // Empty data still has schema 1 fields and empty arrays.
        Map<?, ?> empty = Json.map(Json.parse(WidgetSnapshot.build(WidgetSnapshot.Data.empty(), false, false, 0)));
        equal(1L, empty.get("schema"));
        equal(0L, empty.get("generatedAt"));
        equal(Boolean.FALSE, empty.get("hideTitles"));
        equal(Boolean.FALSE, empty.get("voiceReady"));
        equal(0L, empty.get("current"));
        equal(0, Json.list(empty.get("servers")).size());
        Map<?, ?> fromNull = Json.map(Json.parse(WidgetSnapshot.build((WidgetSnapshot.Data) null, false, true, 42)));
        equal(Boolean.TRUE, fromNull.get("voiceReady"));
        equal(42L, fromNull.get("generatedAt"));

        // Missing current server falls back to current 0 and keeps input order.
        String noCurrent = WidgetSnapshot.build(new WidgetSnapshot.Data(99,
                Arrays.asList(server(2, "B", "https://b.example/", 0, 0, 0, ""),
                        server(1, "A", "https://a.example/", 0, 0, 0, ""))), false, false, 2L);
        Map<?, ?> topNoCurrent = Json.map(Json.parse(noCurrent));
        equal(0L, topNoCurrent.get("current"));
        equal(2L, Json.map(Json.list(topNoCurrent.get("servers")).get(0)).get("id"));
        equal(1L, Json.map(Json.list(topNoCurrent.get("servers")).get(1)).get("id"));
    }

    private static void privacyAndSanitizing() {
        WidgetSnapshot.SessionData longRow = row("ok", repeat('x', 700), "w", "Space", 5, "idle");
        String base = "https://secret.example:8443/private/path?token=TOPSECRET#frag";
        WidgetSnapshot.ServerData data = server(7, repeat('n', 200), base, 0, 0, 0, "bad/id", longRow,
                row("évil/id", "Hidden", "w", "W", 1, "idle"));
        String json = WidgetSnapshot.build(new WidgetSnapshot.Data(7, Arrays.asList(data)), false, false, 1L);
        yes(json.contains("\"host\":\"secret.example\""));
        no(json.contains("TOPSECRET"));
        no(json.contains("private"));
        no(json.contains("pass"));
        no(json.contains("http://"));
        no(json.contains("https://"));
        no(json.contains("8443"));
        // The mark is that of the address without the login link, as in the app.
        yes(json.contains("\"mark\":\"" + MarkBitmap.code(base) + "\""));
        equal(128, ((String) Json.map(Json.list(Json.map(Json.parse(json)).get("servers")).get(0)).get("name")).length());
        Map<?, ?> server = Json.map(Json.list(Json.map(Json.parse(json)).get("servers")).get(0));
        equal("", server.get("firstInputSessionId"));
        List<?> recent = Json.list(server.get("recent"));
        equal(1, recent.size());
        equal(512, ((String) Json.map(recent.get(0)).get("title")).length());
        equal("Space", Json.map(recent.get(0)).get("workspace"));

        // Unknown health becomes unknown; negative counts become zero; invalid base has empty host.
        WidgetSnapshot.SessionData noWorkspace = row("s", "T", "w9", "", 7, "failed");
        WidgetSnapshot.ServerData weird = new WidgetSnapshot.ServerData(8, null, "not a url", -2, "weird", -1,
                -3, 5, -9, "bad/id", Arrays.asList(noWorkspace));
        String weirdJson = WidgetSnapshot.build(new WidgetSnapshot.Data(8, Arrays.asList(weird)), false, false, 1L);
        Map<?, ?> weirdServer = Json.map(Json.list(Json.map(Json.parse(weirdJson)).get("servers")).get(0));
        equal("", weirdServer.get("host"));
        equal("unknown", weirdServer.get("health"));
        equal(0L, weirdServer.get("imageRev"));
        equal(0L, weirdServer.get("lastOkAt"));
        Map<?, ?> weirdCounts = Json.map(weirdServer.get("counts"));
        equal(0L, weirdCounts.get("running"));
        equal(5L, weirdCounts.get("unread"));
        equal(0L, weirdCounts.get("needsInput"));
        equal("w9", Json.map(Json.list(weirdServer.get("recent")).get(0)).get("workspace"));
        equal("failed", Json.map(Json.list(weirdServer.get("recent")).get(0)).get("state"));
    }

    private static void parsing() {
        WidgetSnapshot.Parsed empty = WidgetSnapshot.parse(null);
        equal(1, empty.schema);
        equal(0, empty.servers.size());
        equal(0, WidgetSnapshot.parse("{bad").servers.size());
        equal(0, WidgetSnapshot.parse("{\"schema\":2,\"servers\":[]}").servers.size());
        equal(0, WidgetSnapshot.parse("{\"schema\":1,\"servers\":[]} trailing").servers.size());

        String json = WidgetSnapshot.build(new WidgetSnapshot.Data(2,
                Arrays.asList(server(1, "A", "https://a.example/", 0, 0, 0, "",
                                row("s1", "Title", "w1", "api", 11, "idle")),
                        server(2, "B", "https://b.example/", 2, 3, 1, "s2",
                                row("s2", "T2", "w2", "dsh", 22, "input")))),
                true, true, 1234L);
        WidgetSnapshot.Parsed parsed = WidgetSnapshot.parse(json);
        equal(1, parsed.schema);
        equal(1234L, parsed.generatedAt);
        yes(parsed.hideTitles);
        yes(parsed.voiceReady);
        equal(2L, parsed.current);
        equal(2, parsed.servers.size());
        WidgetSnapshot.ServerData first = parsed.servers.get(0);
        equal(2L, first.id);
        equal("B", first.name);
        equal("b.example", first.base);
        equal(2, first.runningCount);
        equal(3, first.unreadCount);
        equal(1, first.needsInputCount);
        equal("s2", first.firstInputSessionId);
        equal(1, first.recent.size());
        equal("input", first.recent.get(0).stateName());
        equal("T2", first.recent.get(0).title);
        equal("dsh", first.recent.get(0).workspaceTitle);
        equal(22L, first.recent.get(0).updatedAt);

        String weird = "{\"schema\":1,\"generatedAt\":-5,\"current\":-2,\"servers\":["
                + "{\"id\":0},{\"id\":3,\"name\":\"\\u0633\\u0631\\u0648\\u0631\",\"host\":\"h\","
                + "\"counts\":{\"running\":-1,\"unread\":\"x\",\"needsInput\":9999999999},"
                + "\"firstInputSessionId\":\"bad/id\",\"recent\":["
                + "{\"sessionId\":\"bad id\",\"state\":\"input\"},"
                + "{\"sessionId\":\"ok\",\"title\":\"" + repeat('a', 600) + "\",\"state\":\"weird\"}]}]}";
        WidgetSnapshot.Parsed cleaned = WidgetSnapshot.parse(weird);
        equal(0L, cleaned.generatedAt);
        equal(0L, cleaned.current);
        equal(1, cleaned.servers.size());
        WidgetSnapshot.ServerData s = cleaned.servers.get(0);
        equal(3L, s.id);
        equal("\u0633\u0631\u0648\u0631", s.name);
        equal(0, s.runningCount);
        equal(0, s.unreadCount);
        equal(Integer.MAX_VALUE, s.needsInputCount);
        equal("", s.firstInputSessionId);
        equal(1, s.recent.size());
        equal("ok", s.recent.get(0).id);
        equal(512, s.recent.get(0).title.length());
        equal("idle", s.recent.get(0).stateName());
    }

    private static void hashAndDebounce() {
        WidgetSnapshot.Data data = new WidgetSnapshot.Data(1,
                Arrays.asList(server(1, "A", "https://a.example/", 0, 0, 0, "",
                        row("s1", "Title", "w", "W", 1, "idle"))));
        String first = WidgetSnapshot.build(data, false, false, 1000L);
        String second = WidgetSnapshot.build(data, false, false, 9000L);
        yes(!first.equals(second));
        equal(WidgetSnapshot.hash(first), WidgetSnapshot.hash(second));
        equal(WidgetSnapshot.hash(first), WidgetSnapshot.hash(first));
        yes(WidgetSnapshot.hash(first).matches("[0-9a-f]{64}"));
        String changed = WidgetSnapshot.build(new WidgetSnapshot.Data(1,
                Arrays.asList(server(1, "A", "https://a.example/", 0, 0, 0, "",
                        row("s1", "Changed", "w", "W", 1, "idle")))), false, false, 1000L);
        yes(!WidgetSnapshot.hash(first).equals(WidgetSnapshot.hash(changed)));
        equal("", WidgetSnapshot.hash(null));
        yes(WidgetSnapshot.hash("not json").length() == 64);

        WidgetSnapshot.Debounce debounce = new WidgetSnapshot.Debounce();
        no(debounce.isPending());
        no(debounce.due(1000));
        equal(-1L, debounce.dueAt());
        equal(0L, debounce.remainingMs(1000));
        debounce.onChange(1000);
        yes(debounce.isPending());
        equal(3000L, debounce.dueAt());
        no(debounce.due(2999));
        equal(1L, debounce.remainingMs(2999));
        yes(debounce.due(3000));
        debounce.onChange(4000);
        equal(6000L, debounce.dueAt());
        debounce.reset();
        no(debounce.isPending());
        debounce.onChange(0);
        yes(debounce.isPending());
        yes(debounce.due(WidgetSnapshot.REBUILD_DEBOUNCE_MS));

        WidgetSnapshot.UpdateGate gate = new WidgetSnapshot.UpdateGate();
        no(gate.hasUpdated());
        no(gate.shouldUpdate("", 1000, true));
        no(gate.shouldUpdate(null, 1000, true));
        yes(gate.shouldUpdate("h1", 1000, false));
        gate.markUpdated("h1", 1000);
        yes(gate.hasUpdated());
        equal("h1", gate.lastHash());
        no(gate.shouldUpdate("h1", 50_000, true));
        no(gate.shouldUpdate("h2", 1000 + WidgetSnapshot.UPDATE_MIN_INTERVAL_MS - 1, false));
        yes(gate.shouldUpdate("h2", 1000 + WidgetSnapshot.UPDATE_MIN_INTERVAL_MS, false));
        yes(gate.shouldUpdate("h2", 1001, true));
        equal("h1", gate.lastHash());
        gate.markUpdated("h2", 2000);
        equal("h2", gate.lastHash());
    }

    private static void members() {
        WidgetSnapshot.Tally tally = new WidgetSnapshot.Tally();
        tally.add(row("s1", "T1", "w", "W", 30, "failed"));
        tally.add(row("s2", "T2", "w", "W", 20, "idle"));
        WidgetSnapshot.ServerData server = tally.server(1, "A", "https://a.example/", 0, "ok", 9, true, 2);
        String json = WidgetSnapshot.build(new WidgetSnapshot.Data(1, Arrays.asList(server,
                server(2, "B", "https://b.example/", 0, 0, 0, "")), 1), false, false, 1L);
        WidgetSnapshot.Parsed parsed = WidgetSnapshot.parse(json);
        equal(1, parsed.look);
        WidgetSnapshot.ServerData first = parsed.servers.get(0);
        equal(1, first.failedCount);
        equal(1, first.idleCount);
        yes(first.opensNative);
        equal(2, first.theme);
        no(parsed.servers.get(1).opensNative);
        equal(0, parsed.servers.get(1).theme);
        equal(0, WidgetSnapshot.parse(json.replace("\"look\":1", "\"look\":3")).look);
        // Another look is another picture.
        yes(!WidgetSnapshot.hash(json).equals(WidgetSnapshot.hash(json.replace("\"look\":1", "\"look\":2"))));
    }

    /** The groups and the hidden rows of the native Home page. */
    private static void groups() {
        WidgetSnapshot.Tally tally = new WidgetSnapshot.Tally();
        WidgetSnapshot.SessionData agent = row("agent", "Agent", "w", "W", 90, "running");
        agent.origin = "subagent";
        WidgetSnapshot.SessionData archived = row("archived", "Archived", "w", "W", 80, "input");
        archived.archived = true;
        WidgetSnapshot.SessionData blank = row("blank", "", "w", "W", 70, "idle");
        blank.blank = true;
        WidgetSnapshot.SessionData busyBlank = row("busy", "", "w", "W", 60, "running");
        busyBlank.blank = true;
        WidgetSnapshot.SessionData unknown = row("unknown", "", "w", "W", 0, "idle");
        WidgetSnapshot.SessionData failedUnread = row("failed", "F", "w", "W", 50, "failed");
        failedUnread.manualUnread = true;
        for (WidgetSnapshot.SessionData row : Arrays.asList(agent, archived, blank, busyBlank, unknown, failedUnread,
                row("in1", "I", "w", "W", 40, "input"), row("in2", "I", "w", "W", 30, "input"),
                row("done", "D", "w", "W", 20, "unread"), row("idle", "X", "w", "W", 10, "idle"))) {
            tally.add(row);
        }
        equal(2, tally.input);
        equal(1, tally.running);
        equal(1, tally.failed);
        equal(1, tally.done);
        equal(1, tally.idle);
        equal("in1", tally.firstInput);
        List<String> ids = new ArrayList<>();
        for (WidgetSnapshot.SessionData row : tally.recent) ids.add(row.id);
        equal(Arrays.asList("busy", "failed", "in1", "in2", "done", "idle"), ids);
        for (int i = 0; i < 20; i++) tally.add(row("more" + i, "M", "w", "W", 5, "idle"));
        equal(21, tally.idle);
        equal(WidgetSnapshot.MAX_RECENT, tally.recent.size());
    }

    private static void plan() {
        WidgetSnapshot.UpdateGate gate = new WidgetSnapshot.UpdateGate();
        equal(0L, gate.remainingMs(5));
        WidgetSnapshot.Plan plan = new WidgetSnapshot.Plan();
        equal(-1L, plan.delayMs(1000, gate));
        plan.change(1000, false);
        no(plan.immediate());
        equal(2000L, plan.delayMs(1000, gate));
        // A steady stream of changes is shown after ten seconds.
        for (long at = 2000; at <= 10_000; at += 1000) plan.change(at, false);
        equal(1000L, plan.delayMs(10_000, gate));
        equal(0L, plan.delayMs(12_000, gate));
        plan.done();
        equal(-1L, plan.delayMs(12_000, gate));
        gate.markUpdated("h", 12_000);
        plan.change(13_000, false);
        equal(29_000L, plan.delayMs(13_000, gate));
        // A change that the user waits for does not wait for the gate, and later changes do not delay it.
        plan.change(13_100, true);
        plan.change(13_200, false);
        yes(plan.immediate());
        equal(WidgetSnapshot.Plan.SOON_MS, plan.delayMs(13_200, gate));
        plan.done();
        no(plan.immediate());
    }

    private static String repeat(char c, int count) {
        StringBuilder out = new StringBuilder(count);
        for (int i = 0; i < count; i++) out.append(c);
        return out.toString();
    }

    private static void yes(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("expected true");
    }

    private static void no(boolean condition) {
        checks++;
        if (condition) throw new AssertionError("expected false");
    }

    private static void equal(Object expected, Object actual) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }

    private static void equal(long expected, long actual) {
        checks++;
        if (expected != actual) throw new AssertionError("expected " + expected + " but was " + actual);
    }

    private static void equal(int expected, int actual) {
        checks++;
        if (expected != actual) throw new AssertionError("expected " + expected + " but was " + actual);
    }
}
