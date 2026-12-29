package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/** Host-JVM tests for what is told after the user left the app, and in which words. */
public final class HarnessNoticesTest {
    private static final TestCases t = new TestCases();

    public static void main(String[] args) {
        t.run("a run that ends", HarnessNoticesTest::ends);
        t.run("a session that waits", HarnessNoticesTest::waits);
        t.run("requests that waited already", HarnessNoticesTest::left);
        t.run("nothing old", HarnessNoticesTest::old);
        t.run("nothing twice", HarnessNoticesTest::twice);
        t.run("answered or read elsewhere", HarnessNoticesTest::elsewhere);
        t.run("child and unknown sessions", HarnessNoticesTest::others);
        t.run("not too many", HarnessNoticesTest::many);
        t.run("words and privacy", HarnessNoticesTest::words);
        t.finish();
    }

    private static SessionMerge.Batch list(SessionMerge.SessionItem... items) {
        SessionMerge.Batch batch = new SessionMerge.Batch(3);
        batch.sessions = new SessionMerge.SessionsUpdate();
        batch.sessions.mode = SessionMerge.SESSION_FULL;
        batch.sessions.items = Arrays.asList(items);
        return batch;
    }

    private static SessionMerge.SessionItem session(String id, String title, boolean running) {
        SessionMerge.SessionItem item = new SessionMerge.SessionItem();
        item.id = id;
        item.hasTitle = true;
        item.title = title;
        item.hasRunning = true;
        item.running = running;
        return item;
    }

    private static SessionMerge.Batch status(String mode, String id, long completed, long read, boolean failed) {
        SessionMerge.StatusItem item = new SessionMerge.StatusItem();
        item.id = id;
        item.completedTurn = completed;
        item.readTurn = read;
        item.failed = failed;
        SessionMerge.Batch batch = new SessionMerge.Batch(3);
        batch.status = new SessionMerge.StatusUpdate();
        batch.status.mode = mode;
        batch.status.items = Collections.singletonList(item);
        return batch;
    }

    private static SessionMerge.Batch changed(String id, long completed, long read, boolean failed) {
        return status(SessionMerge.STATUS_CHANGED, id, completed, read, failed);
    }

    private static SessionMerge.Batch state(String id) {
        SessionMerge.Batch batch = new SessionMerge.Batch(3);
        batch.state = new SessionMerge.StateUpdate();
        batch.state.id = id;
        return batch;
    }

    private static SessionMerge.Batch running(String id, boolean running) {
        SessionMerge.Batch batch = state(id);
        batch.state.hasRunning = true;
        batch.state.running = running;
        return batch;
    }

    private static SessionMerge.Batch pending(String id, String... input) {
        SessionMerge.Batch batch = state(id);
        batch.state.hasPendingInput = true;
        batch.state.pendingInput = Arrays.asList(input);
        return batch;
    }

    private static boolean add(HarnessNotices notices, SessionMerge.Batch... batches) {
        return notices.batches(Arrays.asList(batches));
    }

    /** Knows the running sessions s1 and s2, and the app is hidden. */
    private static HarnessNotices hidden() {
        HarnessNotices notices = new HarnessNotices(new HashSet<>());
        add(notices, list(session("s1", "Fix it", true), session("s2", "", true)),
                status(SessionMerge.STATUS_BASELINE, "s1", 4, 4, false));
        t.check(!notices.hide(Collections.emptyList()), "nothing waits");
        return notices;
    }

    private static String told(HarnessNotices notices) {
        List<String> out = new ArrayList<>();
        for (HarnessNotices.Notice notice : notices.take()) out.add(notice.session + " " + notice.kind + " " + notice.input);
        return String.join(",", out).trim();
    }

    private static void ends() {
        HarnessNotices notices = hidden();
        t.check(add(notices, running("s1", false)), "stopped");
        add(notices, changed("s1", 5, 4, false));
        t.equal(told(notices), "s1 FINISHED", "one notification for both changes");
        t.check(add(notices, changed("s2", 1, 0, true)), "failed");
        t.equal(told(notices), "s2 FAILED", "failure");
    }

    private static void waits() {
        HarnessNotices notices = hidden();
        t.check(add(notices, pending("s1", "approval")), "waits");
        t.equal(told(notices), "s1 NEEDS approval", "approval");
        t.check(add(notices, pending("s2", "question"), running("s2", false)), "waits and stands still");
        t.equal(told(notices), "s2 NEEDS question", "the question counts more than the stop");
    }

    private static void left() {
        HashSet<String> asked = new HashSet<>();
        HarnessNotices notices = new HarnessNotices(asked);
        add(notices, list(session("s1", "Fix it", true)));
        Ask ask = DshAsks.ask(AskRoomTest.approval("e1", "s1", "c1"));
        t.check(notices.hide(Collections.singletonList(ask)), "left while it waits");
        t.equal(told(notices), "s1 NEEDS approval", "told");
        notices.show();
        t.check(!notices.hide(Collections.singletonList(ask)), "not told again when it is left again");
        // DSH sends open requests again on a new connection.
        HarnessNotices next = new HarnessNotices(asked);
        add(next, list(session("s1", "Fix it", true)));
        t.check(!next.hide(Collections.singletonList(ask)), "nor after a new connection");
    }

    private static void old() {
        HarnessNotices notices = new HarnessNotices(new HashSet<>());
        add(notices, list(session("s1", "Fix it", true)));
        t.check(!add(notices, running("s1", false), changed("s1", 5, 4, false), pending("s1", "approval")), "in the app");
        notices.hide(Collections.emptyList());
        t.check(!add(notices, list(session("s1", "Fix it", false)), status(SessionMerge.STATUS_BASELINE, "s1", 9, 4, true),
                pending("s1", "approval")), "a new baseline is the state of before");
        t.equal(told(notices), "", "nothing");
        add(notices, running("s1", true), running("s1", false));
        notices.show();
        t.equal(told(notices), "", "the user was faster");
    }

    private static void twice() {
        HarnessNotices notices = hidden();
        add(notices, changed("s1", 5, 4, false));
        t.equal(told(notices), "s1 FINISHED", "first");
        add(notices, changed("s1", 6, 4, false));
        t.equal(told(notices), "", "not for each turn");
        add(notices, pending("s1", "approval"));
        t.equal(told(notices), "s1 NEEDS approval", "another kind");
        notices.show();
        notices.hide(Collections.emptyList());
        add(notices, changed("s1", 7, 4, false));
        t.equal(told(notices), "s1 FINISHED", "again after the user was here");
    }

    private static void elsewhere() {
        HarnessNotices notices = hidden();
        add(notices, pending("s1", "approval"), pending("s1"));
        t.equal(told(notices), "", "answered on the computer");
        add(notices, changed("s1", 5, 5, false));
        t.equal(told(notices), "", "read on the computer");
        add(notices, running("s2", false), running("s2", true));
        t.equal(told(notices), "", "runs again");
    }

    private static void others() {
        HarnessNotices notices = hidden();
        SessionMerge.SessionItem child = session("c1", "Part", true);
        child.hasParentId = true;
        child.parentId = "s1";
        add(notices, list(session("s1", "Fix it", true), child));
        add(notices, running("c1", false));
        t.check(!add(notices, running("x", false), changed("x", 2, 0, false), pending("x", "approval")), "not in the list");
        t.equal(told(notices), "", "neither");
    }

    private static void many() {
        HarnessNotices notices = new HarnessNotices(new HashSet<>());
        SessionMerge.SessionItem[] items = new SessionMerge.SessionItem[20];
        for (int i = 0; i < items.length; i++) items[i] = session("s" + i, "", true);
        add(notices, list(items));
        notices.hide(Collections.emptyList());
        for (int i = 0; i < items.length; i++) add(notices, running("s" + i, false));
        t.equal(notices.take().size(), HarnessNotices.MAX_TOLD, "bounded");
        add(notices, pending("s0", "approval"), pending("s19", "approval"));
        t.equal(told(notices), "s0 NEEDS approval", "only sessions that have one already");
    }

    private static void words() {
        HarnessNotices notices = hidden();
        add(notices, pending("s1", "approval"));
        HarnessNotices.Notice notice = notices.take().get(0);
        t.equal(notice.title(false), "Fix it", "title");
        t.equal(notice.title(true), "A session needs you", "without the title");
        t.equal(notice.text(), "Waits for your approval", "text");
        add(notices, changed("s1", 5, 4, true), changed("s2", 1, 0, false));
        List<HarnessNotices.Notice> ended = notices.take();
        t.equal(ended.get(0).title(true) + "|" + ended.get(0).text(), "A session failed|The last run failed", "failure");
        t.equal(ended.get(1).title(false) + "|" + ended.get(1).text(), "A session has finished|The run has finished", "no title");
        // The title opens the session: the link of the notification has only ids.
        t.equal(Links.uri(Links.Action.OPEN, 3, "s1", ""), "dshremote://open?server=3&session=s1", "tap");
        t.equal(Links.uri(Links.Action.OPEN, 3, "", ""), "dshremote://open?server=3", "tap on the group");
    }
}
