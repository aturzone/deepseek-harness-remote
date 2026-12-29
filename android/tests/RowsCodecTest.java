package ir.aturzone.dshremote;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

/** Host-JVM tests for the rows page v1 encoder and its byte-exact fixture. */
final class RowsCodecTest {
    private static int checks;
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    private static final long NOW = 1798554720000L; // 2026-12-29 14:32:00 UTC

    public static void main(String[] arguments) throws Exception {
        fixtureBuildsByteForByte();
        timeLabels();
        freshnessLabels();
        filtersAndSearch();
        layoutAndPaging();
        queries();
        System.out.println(checks + " checks passed");
    }

    private static SessionMerge.Workspace workspace(String id, String title, String path, int pos, String updated) {
        SessionMerge.Workspace workspace = new SessionMerge.Workspace(id, title, path, pos, updated);
        return workspace;
    }

    private static SessionMerge.Session session(String id, String workspaceId, int position, String title, long updatedAt) {
        SessionMerge.Session session = new SessionMerge.Session(id);
        session.workspaceId = workspaceId;
        session.position = position;
        session.title = title;
        session.updatedAt = updatedAt;
        return session;
    }

    private static RowsCodec.Input fixtureInput() {
        RowsCodec.Input input = new RowsCodec.Input();
        input.serverId = 3;
        input.generation = 7;
        input.syncState = "offline";
        input.fetchedAt = 1798552920000L; // 14:02 UTC
        input.workspaces = Arrays.asList(
                workspace("w1", "deepseek-harness", "/home/u/deepseek-harness", 0, "2026-12-29T14:00:00Z"),
                workspace("w2", "dsh-remote", "/home/u/dsh-remote", 1, "2026-12-28T10:00:00Z"),
                workspace("w3", "empty", "/empty", 2, "2026-12-20T10:00:00Z"));

        SessionMerge.Session s1 = session("s1", "w1", 0, "Fix login redirect", NOW);
        s1.running = true;
        SessionMerge.Session s2 = session("s2", "w1", 1, "Drawer\tlayout\nspec", 1798554000000L);
        s2.pendingInput = "approval";
        s2.blank = true;
        s2.manualUnread = true;
        SessionMerge.Session s3 = session("s3", "w1", 2, "\u06af\u0632\u0627\u0631\u0634 \u0627\u0646\u062a\u0634\u0627\u0631", 1798552920000L);
        s3.completedTurn = 3;
        s3.readTurn = 2;
        SessionMerge.Session s4 = session("s4", "w1", 3, "Failed turn", 1798452000000L);
        s4.completedTurn = 1;
        s4.readTurn = 1;
        s4.failed = true;
        SessionMerge.Session s5 = session("s5", "w1", 4, "Release notes", 1798189200000L);
        s5.blank = true;
        SessionMerge.Session s6 = session("s6", "w1", 5, "Old manual unread", 1797062400000L);
        s6.manualUnread = true;
        SessionMerge.Session s7 = session("s7", "w2", 0, "Pinned work", 1798016400000L); // Dec 23 09:00 UTC
        s7.pinned = true;
        s7.running = true;
        SessionMerge.Session s8 = session("s8", "w2", 1, "Collapsed row", 1797757200000L); // Dec 20 09:00 UTC
        SessionMerge.Session s9 = session("s9", null, 0, "Ungrouped item", 1797148800000L); // Dec 13 08:00 UTC
        SessionMerge.Session s10 = session("s10", "w1", 6, "Archived item", NOW);
        s10.archived = true;
        input.sessions = Arrays.asList(s1, s2, s3, s4, s5, s6, s7, s8, s9, s10);
        return input;
    }

    private static void fixtureBuildsByteForByte() throws Exception {
        Set<String> expanded = new LinkedHashSet<>();
        expanded.add("w1");
        RowsCodec.Query query = new RowsCodec.Query("all", "", 0, 200, expanded, null);
        String actual = RowsCodec.build(fixtureInput(), query, NOW, UTC);
        String expected = ""
                + "V1\t3\t7\toffline\tOffline \u00b7 updated 14:02\t9\t0\t2\t3\t1\n"
                + "G\tPinned\n"
                + "S\ts7\tw2\tr\tp\tWed\tPinned work\tdsh-remote\n"
                + "W\tw1\tdeepseek-harness\t6\t1\n"
                + "S\ts1\tw1\tr\t-\tnow\tFix login redirect\t\n"
                + "S\ts2\tw1\ti\tbm\t14:20\tDrawer layout spec\tNeeds approval\n"
                + "S\ts3\tw1\tu\t-\t14:02\t\u06af\u0632\u0627\u0631\u0634 \u0627\u0646\u062a\u0634\u0627\u0631\t\n"
                + "S\ts4\tw1\tf\t-\tMon\tFailed turn\tFailed\n"
                + "S\ts5\tw1\t-\tb\tFri\tRelease notes\t\n"
                + "M\tw1\t1\n"
                + "W\tw2\tdsh-remote\t1\t0\n"
                + "M\tw2\t1\n"
                + "W\tw3\tempty\t0\t0\n"
                + "G\tUngrouped\n"
                + "S\ts9\t\t-\t-\t13 Dec\tUngrouped item\t\n";
        equal(expected, actual);

        byte[] actualBytes = actual.getBytes(StandardCharsets.UTF_8);
        for (String candidate : new String[] {
                "android/tests/fixtures/rows_page_v1.txt", "../android/tests/fixtures/rows_page_v1.txt",
                "tests/fixtures/rows_page_v1.txt"}) {
            File fixture = new File(candidate);
            if (!fixture.isFile()) continue;
            byte[] expectedBytes = Files.readAllBytes(fixture.toPath());
            yes(Arrays.equals(expectedBytes, actualBytes));
            boolean sawExpected = true;
            for (String part : new String[] {"G\tPinned", "W\tw1", "S\ts9\t\t-\t-\t13 Dec", "M\tw1\t1",
                    "\u06af\u0632\u0627\u0631\u0634"}) {
                if (!actual.contains(part)) sawExpected = false;
            }
            yes(sawExpected);
            return;
        }
        throw new AssertionError("fixture android/tests/fixtures/rows_page_v1.txt is missing");
    }

    private static void timeLabels() {
        equal("", RowsCodec.timeLabel(0, NOW, UTC));
        equal("now", RowsCodec.timeLabel(NOW, NOW, UTC));
        equal("now", RowsCodec.timeLabel(NOW - 59_000L, NOW, UTC));
        equal("14:31", RowsCodec.timeLabel(NOW - 60_000L, NOW, UTC));
        equal("09:05", RowsCodec.timeLabel(utc(2026, 12, 29, 9, 5), NOW, UTC));
        equal("Mon", RowsCodec.timeLabel(utc(2026, 12, 28, 10, 0), NOW, UTC));
        equal("Fri", RowsCodec.timeLabel(utc(2026, 12, 25, 9, 0), NOW, UTC));
        equal("Wed", RowsCodec.timeLabel(utc(2026, 12, 23, 9, 0), NOW, UTC));
        equal("22 Dec", RowsCodec.timeLabel(utc(2026, 12, 22, 9, 0), NOW, UTC));
        equal("12 Dec", RowsCodec.timeLabel(utc(2026, 12, 12, 8, 0), NOW, UTC));
        // Future timestamps (clock skew) read as now rather than a negative age.
        equal("now", RowsCodec.timeLabel(NOW + 30_000L, NOW, UTC));
        // Time zone changes the wall clock and calendar day.
        TimeZone tokyo = TimeZone.getTimeZone("Asia/Tokyo");
        equal("19:05", RowsCodec.timeLabel(utc(2026, 12, 29, 10, 5), utc(2026, 12, 29, 10, 32), tokyo));
        equal("now", RowsCodec.timeLabel(utc(2026, 12, 29, 14, 0), utc(2026, 12, 29, 14, 0), tokyo));
    }

    private static void freshnessLabels() {
        equal("", RowsCodec.freshnessLabel("live", NOW, NOW, UTC));
        equal("Sign in again", RowsCodec.freshnessLabel("unauthorized", NOW, NOW, UTC));
        equal("Couldn't refresh", RowsCodec.freshnessLabel("error", NOW, NOW, UTC));
        equal("Offline \u00b7 updated 14:02", RowsCodec.freshnessLabel("offline", 1798552920000L, NOW, UTC));
        equal("Offline", RowsCodec.freshnessLabel("offline", 0, NOW, UTC));
        equal("Updated 14:02", RowsCodec.freshnessLabel("connecting", 1798552920000L, NOW, UTC));
        equal("Connecting", RowsCodec.freshnessLabel("connecting", 0, NOW, UTC));
        equal("Updated 14:02", RowsCodec.freshnessLabel("", 1798552920000L, NOW, UTC));
    }

    private static void filtersAndSearch() {
        RowsCodec.Input input = new RowsCodec.Input();
        input.serverId = 1;
        input.generation = 1;
        input.syncState = "live";
        input.workspaces = Arrays.asList(workspace("w1", "API", "/srv/api", 0, "u"));
        SessionMerge.Session a = session("a", "w1", 0, "Fix login", NOW - 1000);
        a.running = true;
        SessionMerge.Session b = session("b", "w1", 1, "Unread thing", NOW - 2000);
        b.manualUnread = true;
        SessionMerge.Session c = session("c", "w1", 2, "Needs question", NOW - 3000);
        c.pendingInput = "question";
        c.completedTurn = 1;
        c.readTurn = 0;
        SessionMerge.Session d = session("d", "w1", 3, "Failed build", NOW - 4000);
        d.failed = true;
        SessionMerge.Session e = session("e", "w1", 4, "Pinned item", NOW - 5000);
        e.pinned = true;
        SessionMerge.Session f = session("f", "w1", 5, "Archived API", NOW - 6000);
        f.archived = true;
        SessionMerge.Session g = session("g", "w1", 6, "Search path", NOW - 7000);
        g.cwd = "/srv/SecretProject";
        input.sessions = Arrays.asList(a, b, c, d, e, f, g);
        Set<String> expanded = new LinkedHashSet<>(Arrays.asList("w1"));
        RowsCodec.Query base = new RowsCodec.Query("all", "", 0, 200, expanded, expanded);
        String page = RowsCodec.build(input, base, NOW, UTC);
        yes(page.startsWith("V1\t1\t1\tlive\t\t6\t0\t1\t2\t1\n"));
        yes(page.contains("G\tPinned\nS\te\tw1\t-\tp\tnow\tPinned item\tAPI\n"));
        yes(page.contains("S\ta\tw1\tr\t-\tnow\tFix login\t"));
        yes(page.contains("S\tb\tw1\tu\tm\tnow\tUnread thing\t"));
        yes(page.contains("S\tc\tw1\ti\t-\tnow\tNeeds question\tNeeds answer\n"));
        yes(page.contains("S\td\tw1\tf\t-\tnow\tFailed build\tFailed\n"));
        no(page.contains("S\tf\t"));

        equal(1, countOccurrences(RowsCodec.build(input,
                base.withFilter("running"), NOW, UTC), "\nS\t"));
        equal(2, countOccurrences(RowsCodec.build(input,
                base.withFilter("unread"), NOW, UTC), "\nS\t"));
        equal(1, countOccurrences(RowsCodec.build(input,
                base.withFilter("input"), NOW, UTC), "\nS\t"));
        equal(1, countOccurrences(RowsCodec.build(input,
                base.withFilter("failed"), NOW, UTC), "\nS\t"));
        equal(1, countOccurrences(RowsCodec.build(input,
                base.withFilter("pinned"), NOW, UTC), "\nS\t"));
        String archivedPage = RowsCodec.build(input, base.withFilter("archived"), NOW, UTC);
        equal(1, countOccurrences(archivedPage, "\nS\t"));
        yes(archivedPage.contains("S\tf\tw1\t-\ta\tnow\tArchived API\t"));
        // Search matches title, workspace title/path and cwd, case-insensitively.
        equal(1, countOccurrences(RowsCodec.build(input, base.withSearch("LOGIN"), NOW, UTC), "\nS\t"));
        equal(1, countOccurrences(RowsCodec.build(input, base.withSearch("secretproject"), NOW, UTC), "\nS\t"));
        equal(6, countOccurrences(RowsCodec.build(input, base.withSearch("srv/api"), NOW, UTC), "\nS\t"));
        equal(0, countOccurrences(RowsCodec.build(input, base.withSearch("nothing"), NOW, UTC), "\nS\t"));
        // Header chip counts ignore the current filter/search and archived rows.
        String runningFiltered = RowsCodec.build(input, base.withFilter("running").withSearch("login"), NOW, UTC);
        yes(runningFiltered.startsWith("V1\t1\t1\tlive\t\t1\t0\t1\t2\t1\n"));
    }

    private static void layoutAndPaging() {
        RowsCodec.Input input = new RowsCodec.Input();
        input.serverId = 9;
        input.generation = 2;
        input.syncState = "live";
        input.workspaces = Arrays.asList(workspace("w1", "One", "/one", 0, "u"),
                workspace("w2", "Two", "/two", 1, "u"));
        List<SessionMerge.Session> sessions = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            sessions.add(session("w1s" + i, "w1", i, "W1 " + i, NOW - (i + 1) * 1000L));
        }
        sessions.add(session("w2s0", "w2", 0, "W2 0", NOW - 50_000L));
        input.sessions = sessions;

        // Collapsed workspaces show no sessions, report hidden counts, and omit empty groups while filtering.
        RowsCodec.Query collapsed = new RowsCodec.Query("all", "", 0, 200, null, null);
        String page = RowsCodec.build(input, collapsed, NOW, UTC);
        yes(page.contains("W\tw1\tOne\t6\t0\nM\tw1\t6\n"));
        yes(page.contains("W\tw2\tTwo\t1\t0\nM\tw2\t1\n"));
        equal(0, countOccurrences(page, "\nS\t"));

        // Expanded workspace shows five rows then an overflow count, and '!' shows all.
        RowsCodec.Query expanded = new RowsCodec.Query("all", "", 0, 200,
                new LinkedHashSet<>(Arrays.asList("w1")), null);
        page = RowsCodec.build(input, expanded, NOW, UTC);
        yes(page.contains("W\tw1\tOne\t6\t1\n"));
        equal(5, countOccurrences(page, "\nS\t"));
        yes(page.contains("M\tw1\t1\n"));
        RowsCodec.Query expandedAll = new RowsCodec.Query("all", "", 0, 200,
                new LinkedHashSet<>(Arrays.asList("w1")), new LinkedHashSet<>(Arrays.asList("w1")));
        page = RowsCodec.build(input, expandedAll, NOW, UTC);
        equal(6, countOccurrences(page, "\nS\t"));
        no(page.contains("M\tw1\t"));

        // Offset and limit apply to session rows across groups; header echoes the offset.
        RowsCodec.Query paged = new RowsCodec.Query("all", "", 2, 3, null, null);
        input.workspaces = Arrays.asList(workspace("w1", "One", "/one", 0, "u"));
        List<SessionMerge.Session> flat = new ArrayList<>();
        for (int i = 0; i < 5; i++) flat.add(session("s" + i, "w1", i, "S " + i, NOW - i * 1000L));
        input.sessions = flat;
        RowsCodec.Query allExpanded = new RowsCodec.Query("all", "", 2, 3,
                new LinkedHashSet<>(Arrays.asList("w1")), new LinkedHashSet<>(Arrays.asList("w1")));
        page = RowsCodec.build(input, allExpanded, NOW, UTC);
        yes(page.startsWith("V1\t9\t2\tlive\t\t5\t2\t0\t0\t0\n"));
        equal(3, countOccurrences(page, "\nS\t"));
        yes(page.contains("S\ts2\t"));
        yes(page.contains("S\ts3\t"));
        yes(page.contains("S\ts4\t"));
        yes(page.contains("M\tw1\t2\n"));

        // Hard cap of 200 session rows per page even with a larger limit request.
        List<SessionMerge.Session> many = new ArrayList<>();
        for (int i = 0; i < 250; i++) many.add(session("x" + i, "w1", i, "T" + i, NOW - i * 1000L));
        input.sessions = many;
        RowsCodec.Query huge = new RowsCodec.Query("all", "", 0, 500,
                new LinkedHashSet<>(Arrays.asList("w1")), new LinkedHashSet<>(Arrays.asList("w1")));
        page = RowsCodec.build(input, huge, NOW, UTC);
        yes(page.startsWith("V1\t9\t2\tlive\t\t250\t0\t0\t0\t0\n"));
        equal(RowsCodec.MAX_ROWS, countOccurrences(page, "\nS\t"));
        yes(page.contains("M\tw1\t50\n"));

        // Cleaning replaces tabs, carriage returns and line feeds in every value.
        SessionMerge.Session dirty = session("dirty", null, 0, "a\tb\nc\rd", NOW);
        dirty.completedTurn = 1;
        dirty.readTurn = 0;
        input.workspaces = Arrays.asList(workspace("w1", "T\tx\nY", "/p", 0, "u"));
        input.sessions = Arrays.asList(dirty);
        String dirtyPage = RowsCodec.build(input,
                new RowsCodec.Query("all", "", 0, 200, new LinkedHashSet<>(Arrays.asList("w1")), null), NOW, UTC);
        yes(dirtyPage.contains("W\tw1\tT x Y\t0\t1\n"));
        yes(dirtyPage.contains("S\tdirty\t\tu\t-\tnow\ta b c d\t\n"));
        yes(dirtyPage.contains("G\tUngrouped\n"));
    }

    private static void queries() {
        RowsCodec.Query defaults = RowsCodec.Query.defaults();
        equal("all\t\t0\t200\t", defaults.format());
        RowsCodec.Query parsed = RowsCodec.Query.parse("running\tlogin\t10\t25\tw1,w2!");
        equal("running", parsed.filter);
        equal("login", parsed.search);
        equal(10, parsed.offset);
        equal(25, parsed.limit);
        yes(parsed.expanded.contains("w1"));
        yes(parsed.expanded.contains("w2"));
        yes(parsed.expandedAll.contains("w2"));
        no(parsed.expandedAll.contains("w1"));
        equal("running\tlogin\t10\t25\tw1,w2!", parsed.format());
        RowsCodec.Query round = RowsCodec.Query.parse(parsed.format());
        equal(parsed.format(), round.format());

        RowsCodec.Query weird = RowsCodec.Query.parse("needs-input\tq\t-5\t999\tbad id,,w1");
        equal("input", weird.filter);
        equal(0, weird.offset);
        equal(200, weird.limit);
        equal(1, weird.expanded.size());
        equal("all", RowsCodec.Query.parse("unknown\t\t\t\t").filter);
        equal(0, RowsCodec.Query.parse(null).offset);
        equal(200, RowsCodec.Query.parse(null).limit);
        equal("input", RowsCodec.normalizeFilter("needsinput"));
    }

    private static long utc(int year, int month, int day, int hour, int minute) {
        java.util.Calendar calendar = java.util.Calendar.getInstance(UTC);
        calendar.clear();
        calendar.set(year, month - 1, day, hour, minute, 0);
        return calendar.getTimeInMillis();
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }
        return count;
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
