package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;

/** Host-JVM tests for the native Home page. */
public final class HomePageTest {
    private static final TestCases t = new TestCases();
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    private static final long NOW = 1_798_554_720_000L; // 2026-12-29 14:32 UTC

    public static void main(String[] args) {
        t.run("groups", HomePageTest::groups);
        t.run("hidden sessions", HomePageTest::hidden);
        t.run("folding", HomePageTest::folding);
        t.run("limits", HomePageTest::limits);
        t.run("empty server", HomePageTest::empty);
        t.finish();
    }

    private static SessionMerge.Session session(String id, String workspace, String title, long age) {
        SessionMerge.Session session = new SessionMerge.Session(id);
        session.workspaceId = workspace;
        session.title = title;
        session.updatedAt = NOW - age;
        return session;
    }

    private static RowsCodec.Input input(SessionMerge.Session... sessions) {
        RowsCodec.Input input = new RowsCodec.Input();
        input.serverId = 3;
        input.generation = 7;
        input.syncState = "live";
        input.fetchedAt = NOW;
        input.workspaces = Arrays.asList(new SessionMerge.Workspace("w2", "", "/home/u/remote/", 1, ""),
                new SessionMerge.Workspace("w1", "Harness", "/home/u/harness", 0, ""));
        input.sessions = Arrays.asList(sessions);
        return input;
    }

    private static String page(RowsCodec.Input input, String view) {
        return HomePage.build(input, HomePage.View.parse(view), NOW, UTC);
    }

    private static List<String> lines(String page, String tag) {
        List<String> out = new ArrayList<>();
        for (String line : page.split("\n")) if (line.startsWith(tag + "\t")) out.add(line);
        return out;
    }

    private static void groups() {
        SessionMerge.Session asks = session("ask", "w1", "Deploy\tnow", 3_600_000);
        asks.pendingInput = "approval";
        asks.running = true;
        SessionMerge.Session failed = session("bad", "w2", "Broken", 7_200_000);
        failed.failed = true;
        failed.completedTurn = 2;
        SessionMerge.Session done = session("done", "w1", "Done", 60_000);
        done.completedTurn = 2;
        SessionMerge.Session runs = session("run", null, "Build", 0);
        runs.running = true;
        SessionMerge.Session pin = session("pin", "w1", "Notes", 90_000_000);
        pin.pinned = true;
        SessionMerge.Session read = session("read", "w1", "Old failure", 3_600_000);
        read.failed = true;
        SessionMerge.Session idle = session("idle", "w1", "", 60_000);
        SessionMerge.Session loose = session("loose", "gone", "Loose", 60_000);
        t.equal(page(input(loose, idle, read, pin, runs, done, failed, asks), ""), String.join("\n",
                "V1\t3\t7\tlive\t14:32\t8\t0\t1\t2\t1",
                "G\tNeeds you",
                "S\task\tw1\ti\t-\t13:32\tDeploy now\tNeeds approval · Harness",
                "S\tbad\tw2\tf\t-\t12:32\tBroken\tFailed · remote",
                "S\tdone\tw1\tu\t-\t14:31\tDone\tFinished · Harness",
                "G\tRunning",
                "S\trun\t\tr\t-\tnow\tBuild\tRunning",
                "G\tPinned",
                "S\tpin\tw1\t-\tp\tMon\tNotes\tHarness",
                "W\tw1\tHarness\t5\t1",
                "S\tidle\tw1\t-\t-\t14:31\tUntitled session\t",
                "S\tread\tw1\tf\t-\t13:32\tOld failure\tFailed",
                "W\tw2\tremote\t1\t1",
                "G\tUngrouped",
                "S\tloose\tgone\t-\t-\t14:31\tLoose\t",
                ""), "page");
    }

    private static void hidden() {
        SessionMerge.Session archived = session("a", "w1", "A", 0);
        archived.archived = true;
        SessionMerge.Session child = session("b", "w1", "B", 0);
        child.origin = "subagent";
        child.running = true;
        SessionMerge.Session blank = session("c", "w1", "", 0);
        blank.blank = true;
        SessionMerge.Session unknown = new SessionMerge.Session("d");
        unknown.workspaceId = "w1";
        SessionMerge.Session working = session("e", "w1", "", 0);
        working.blank = true;
        working.running = true;
        List<String> rows = lines(page(input(archived, child, blank, unknown, working), ""), "S");
        t.equal(rows, Arrays.asList("S\te\tw1\tr\tb\tnow\tNew session\tRunning · Harness"), "rows");
    }

    private static SessionMerge.Session[] many(int count, String workspace) {
        SessionMerge.Session[] out = new SessionMerge.Session[count];
        for (int i = 0; i < count; i++) out[i] = session("s" + i, workspace, "T" + i, i * 60_000L);
        return out;
    }

    private static void folding() {
        RowsCodec.Input input = input(many(8, "w1"));
        String page = page(input, "");
        t.equal(lines(page, "S").size(), 5, "newest sessions");
        t.equal(lines(page, "M"), Arrays.asList("M\tw1\t3"), "rest");
        t.equal(lines(page(input, "w1!"), "S").size(), 8, "all");
        page = page(input, "w1,bad id,,w2");
        t.equal(lines(page, "W"), Arrays.asList("W\tw1\tHarness\t8\t0", "W\tw2\tremote\t0\t0"), "folded");
        t.equal(lines(page, "S").size() + lines(page, "M").size(), 0, "no rows");
    }

    private static void limits() {
        SessionMerge.Session[] waiting = many(300, "w1");
        for (SessionMerge.Session session : waiting) session.manualUnread = true;
        String page = page(input(waiting), "w1!");
        t.equal(lines(page, "S").size(), HomePage.MAX_NEEDS + HomePage.MAX_WORKSPACE, "rows");
        t.equal(lines(page, "M"), Arrays.asList("M\tw1\t220"), "the rest is counted");
        t.check(lines(page(input(many(500, "gone")), ""), "S").size() == HomePage.MAX_ROWS, "page limit");
    }

    private static void empty() {
        RowsCodec.Input input = new RowsCodec.Input();
        input.serverId = 4;
        t.equal(page(input, null), "V1\t4\t0\t\t\t0\t0\t0\t0\t0\n", "never listed");
    }
}
