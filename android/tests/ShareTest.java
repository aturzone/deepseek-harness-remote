package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

/** Host-JVM tests for a shared text: what is read, how long it waits, and which sessions can take it. */
public final class ShareTest {
    private static final TestCases t = new TestCases();
    private static final long NOW = 1_798_554_720_000L; // 2026-12-29 14:32 UTC
    /** One character of two code units. */
    private static final String WAVE = new String(Character.toChars(0x1F44B));

    public static void main(String[] args) {
        t.run("types", ShareTest::types);
        t.run("text", ShareTest::text);
        t.run("limits", ShareTest::limits);
        t.run("arrivals", ShareTest::arrivals);
        t.run("saved arrivals", ShareTest::restored);
        t.run("sessions", ShareTest::targets);
        t.run("many sessions", ShareTest::many);
        t.finish();
    }

    private static SharedText plain(String text) { return SharedText.parse("text/plain", text); }

    private static void types() {
        for (String type : new String[] {"text/plain", "TEXT/Plain", "text/plain; charset=utf-8", " text/plain "}) {
            t.check(SharedText.parse(type, "a") != null, type);
        }
        for (String type : new String[] {null, "", "text/html", "image/png", "*/*", "text/plain2", "application/json;text/plain"}) {
            t.check(SharedText.parse(type, "a") == null, "refuses " + type);
        }
    }

    private static void text() {
        for (String nothing : new String[] {null, "", "  \n\t ", "" + (char) 0 + (char) 7}) {
            t.check(plain(nothing) == null, "nothing to share");
        }
        t.equal(plain("  https://example.com/a?b=c\n").text, "https://example.com/a?b=c", "trimmed");
        t.equal(plain("a\r\nb\rc\n\td").text, "a\nb\nc\n\td", "line ends");
        for (int control : new int[] {0, 7, 27, 127, 155}) t.equal(plain("a" + (char) control + "b").text, "ab", "control " + control);
        t.equal(plain("سلام " + WAVE).text, "سلام " + WAVE, "other scripts");
        // Styled text of another app is a CharSequence.
        t.equal(SharedText.parse("text/plain", new StringBuilder("built")).text, "built", "any CharSequence");
        t.equal(plain("a\nb").eventText(), "3\n0\na\nb", "event");
        t.equal(plain(WAVE).eventText(), "1\n0\n" + WAVE, "characters, not code units");
    }

    private static void limits() {
        String exact = TestCases.repeat('a', SharedText.MAX);
        t.check(!plain(exact).cut && plain(exact).text.equals(exact), "exactly the limit");
        t.check(!plain(exact + "\n\n").cut, "space at the end does not count");
        SharedText longer = plain(exact + "b");
        t.check(longer.cut && longer.text.equals(exact), "one more is cut");
        SharedText huge = plain(TestCases.repeat('a', SharedText.MAX * 50));
        t.check(huge.cut && huge.text.length() == SharedText.MAX, "huge");
        t.check(huge.eventText().startsWith(SharedText.MAX + "\n1\naaa"), "told as cut");
        t.equal(huge.eventText().length(), (SharedText.MAX + "\n1\n").length() + SharedText.PREVIEW, "short preview");
        SharedText wave = plain(TestCases.repeat('a', SharedText.MAX - 1) + WAVE);
        t.check(wave.cut && !Character.isSurrogate(wave.text.charAt(wave.text.length() - 1)), "no half character");
    }

    private static void arrivals() {
        Arrivals arrivals = new Arrivals();
        t.equal(arrivals.takeLink(), "", "nothing");
        t.check(arrivals.tellShare() == null && arrivals.takeShare() == null, "nothing shared");
        arrivals.link("open\n1\ns1\n");
        t.equal(arrivals.takeLink(), "open\n1\ns1\n", "link");
        t.equal(arrivals.takeLink(), "", "a link is told once");

        SharedText first = plain("first");
        arrivals.share(first);
        t.check(arrivals.tellShare() == first, "shared text");
        t.check(arrivals.tellShare() == null, "told once");
        t.check(arrivals.waiting() == first, "but kept until the user chose");
        SharedText second = plain("second");
        arrivals.share(second);
        t.check(arrivals.tellShare() == second, "a new text replaces it");
        t.check(arrivals.takeShare() == second && arrivals.takeShare() == null, "goes to one session");

        // While the app is locked nothing is told, and the newest wins.
        arrivals.link("new\n1\n\n");
        arrivals.share(first);
        t.check(arrivals.takeLink().isEmpty() && arrivals.tellShare() == first, "the text came after the link");
        arrivals.endShare();
        arrivals.share(first);
        arrivals.link("new\n1\n\n");
        t.check(arrivals.tellShare() == null && !arrivals.takeLink().isEmpty(), "the link came after the text");
        arrivals.share(second);
        arrivals.endShare();
        t.check(arrivals.waiting() == null && arrivals.tellShare() == null, "closed by the user");
    }

    private static void restored() {
        SharedText cut = SharedText.restore("text", true);
        t.check(cut.cut && cut.eventText().equals("4\n1\ntext"), "restored");
        t.check(SharedText.restore(null, false) == null && SharedText.restore("", false) == null, "nothing saved");
        Arrivals next = new Arrivals();
        next.share(cut);
        t.check(next.tellShare() == cut, "a new Activity tells it again");
    }

    private static SessionMerge.Session session(String id, String workspace, String title, long age) {
        SessionMerge.Session session = new SessionMerge.Session(id);
        session.workspaceId = workspace;
        session.title = title;
        session.updatedAt = NOW - age;
        return session;
    }

    private static RowsCodec.Input server(long id, SessionMerge.Session... sessions) {
        RowsCodec.Input input = new RowsCodec.Input();
        input.serverId = id;
        input.workspaces = Collections.singletonList(new SessionMerge.Workspace("w1", "Harness", "/home/u/harness", 0, ""));
        input.sessions = Arrays.asList(sessions);
        return input;
    }

    private static String build(RowsCodec.Input... servers) {
        return ShareTargets.build(Arrays.asList(servers), NOW, TimeZone.getTimeZone("UTC"));
    }

    private static void targets() {
        t.equal(build(), "", "no server");
        t.equal(build(server(1)), "", "no session");
        SessionMerge.Session asks = session("asks", "w1", "Deploy\tnow", 7_200_000);
        asks.pendingInput = "approval";
        SessionMerge.Session archived = session("old", "w1", "Old", 1);
        archived.archived = true;
        SessionMerge.Session agent = session("agent", "w1", "Helper", 1);
        agent.origin = "subagent";
        String rows = build(server(2, session("b", "w9", "", 3_600_000)), server(1, asks, archived, agent, session("a", "w1", "Notes", 0)));
        // DSH hides a session without a title only when it knows nothing else about it.
        t.equal(rows, "2\tb\tw9\t-\t13:32\tUntitled session\t\n"
                + "1\ta\tw1\t-\tnow\tNotes\tHarness\n"
                + "1\tasks\tw1\ti\t12:32\tDeploy now\tNeeds approval · Harness\n", "servers in their order, newest session first");
    }

    private static void many() {
        RowsCodec.Input[] servers = new RowsCodec.Input[20];
        for (int i = 0; i < servers.length; i++) {
            SessionMerge.Session[] sessions = new SessionMerge.Session[100];
            for (int j = 0; j < sessions.length; j++) sessions[j] = session("s" + j, "w1", "T" + j, j * 1000L);
            servers[i] = server(i + 1, sessions);
        }
        t.equal(build(servers[0]).split("\n").length, ShareTargets.MAX_ROWS, "one server");
        t.equal(build(servers[0], servers[1]).split("\n").length, ShareTargets.MAX_ROWS, "two share the rows");
        List<String> lines = new ArrayList<>(Arrays.asList(build(servers).split("\n")));
        t.equal(lines.size(), servers.length * ShareTargets.LEAST_ROWS, "each server has some");
        t.check(lines.get(0).startsWith("1\ts0\t") && lines.get(5).startsWith("2\ts0\t"), "its newest");
    }
}
