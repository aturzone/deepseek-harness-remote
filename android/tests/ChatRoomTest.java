package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import ir.aturzone.dshremote.TestCases.Kept;

/** Host-JVM tests for the pages that the native session screen gets. */
public final class ChatRoomTest {
    private static final TestCases t = new TestCases();

    public static void main(String[] args) {
        t.run("a page and its changes", ChatRoomTest::changes);
        t.run("text is escaped", ChatRoomTest::escapes);
        t.run("messages until the server has them", ChatRoomTest::prompts);
        t.run("a held message that is gone", ChatRoomTest::settled);
        t.run("an earlier subscription", ChatRoomTest::stale);
        t.run("a transcript in memory", ChatRoomTest::kept);
        t.run("a long transcript", ChatRoomTest::bounded);
        t.run("messages over a restart", ChatRoomTest::restart);
        t.run("a message that may have arrived", ChatRoomTest::doubt);
        t.run("messages without a connection", ChatRoomTest::offline);
        t.run("edit and remove", ChatRoomTest::edit);
        t.run("a saved transcript", ChatRoomTest::saved);
        t.run("before the saved transcript is read", ChatRoomTest::looking);
        t.run("transcripts to save", ChatRoomTest::unsaved);
        t.finish();
    }

    private static ChatDecode.Entry row(String id, int kind, String text) { return ChatDecode.Entry.of(id, kind, 1, text); }

    private static ChatDecode.View view(boolean running, ChatDecode.Entry... rows) {
        return new ChatDecode.View(Arrays.asList(rows), running, false, Collections.emptySet());
    }

    private static ChatRoom opened(ChatDecode.View first) {
        ChatRoom room = new ChatRoom(3, new Kept());
        room.open("s1");
        room.update(room.subscribe(), first);
        return room;
    }

    private static void changes() {
        ChatRoom room = new ChatRoom(3, new Kept());
        t.equal(room.take(), null, "no session");
        t.check(room.open("s1"), "new");
        t.equal(room.take(), "C1\t3\ts1\twait\t99\t\t0\n", "loading");
        int ticket = room.subscribe();
        room.update(ticket, view(true, row("1", ChatDecode.USER, "Hi"), row("s0", ChatDecode.ASSISTANT, "He")));
        t.equal(room.take(), "C1\t3\ts1\tlive\t99\tr\t0\nR\t1\tu\t\t\tHi\t\nR\ts0\ta\t\t\tHe\t\n", "whole page");
        t.equal(room.take(), null, "nothing new");
        room.update(ticket, view(true, row("1", ChatDecode.USER, "Hi"), row("s0", ChatDecode.ASSISTANT, "Hello")));
        t.equal(room.take(), "C1\t3\ts1\tlive\t99\tr\t1\nA\ts0\tllo\n", "only the new letters");
        room.update(ticket, view(false, row("1", ChatDecode.USER, "Hi")));
        t.equal(room.take(), "C1\t3\ts1\tlive\t99\t\t1\n", "rows at the end go away");
        t.check(!room.open("s1"), "still followed");
        t.check(room.take().contains("\t0\nR\t1\tu"), "opening again sends the whole page");
        room.fail(ticket, HarnessFailure.REJECTED);
        t.equal(room.take(), "C1\t3\ts1\tfailed\t20\t\t1\n", "failure");
        t.check(room.close("s1") && !room.close("s1"), "closed once");
        t.equal(room.take(), null, "nothing after closing");
    }

    private static void escapes() {
        ChatRoom room = opened(view(false, row("1", ChatDecode.USER, "a\tb\\n\nc\r" + (char) 1)));
        t.check(room.take().endsWith("\ta\\tb\\\\n\\nc\t\n"), "tab, backslash, newline and controls");
    }

    private static void prompts() {
        ChatRoom room = opened(view(false));
        room.take();
        t.check(room.add("s1", "Do it", "r1", 0) && !room.add("s1", "Do it", "r1", 0), "an id counts once");
        t.equal(room.take(), "C1\t3\ts1\tlive\t99\t\t0\nR\tr1\tu\tp\t\tDo it\t\n", "on the screen at once");
        ChatRoom.Prompt prompt = room.next();
        room.refused(prompt, HarnessFailure.REJECTED);
        t.check(room.take().contains("R\tr1\tu\tx\t20\tDo it"), "refused text stays");
        t.equal(room.next(), null, "waits for the user");
        t.check(room.again("r1") && !room.again("r1"), "again");
        t.equal(room.next().request, "r1", "same id");
        room.held(prompt);
        t.check(room.take().contains("R\tr1\tu\tq\t\tDo it"), "held");
        ChatDecode.State state = new ChatDecode.State();
        ChatDecode.apply(state, Json.parse("{\"type\":\"event\",\"event\":{\"type\":\"user/message\",\"seq\":4,\"data\":"
                + "{\"content\":\"Do it\",\"source\":{\"kind\":\"user\",\"rpcId\":\"r1\"}}}}"));
        room.update(room.subscribe(), state.view());
        String page = room.take();
        t.check(page.split("\n").length == 2 && page.contains("\tu\t\t\tDo it\t") && !page.contains("r1"),
                "one row when the server has it");
    }

    private static void settled() {
        ChatRoom room = opened(view(false));
        for (String id : new String[] {"r1", "r2", "r3"}) room.add("s1", id, id, 0);
        room.held(room.next());
        room.held(room.next());
        room.update(room.subscribe(), new ChatDecode.View(new ArrayList<>(), false, false,
                new HashSet<>(Collections.singletonList("r2"))));
        String page = room.take();
        t.check(!page.contains("R\tr1") && page.contains("R\tr2\tu\tq") && page.contains("R\tr3\tu\tp"),
                "only what the server holds or never had");
    }

    private static void stale() {
        ChatRoom room = new ChatRoom(3, new Kept());
        room.open("s1");
        int old = room.subscribe();
        room.open("s2");
        t.check(!room.update(old, view(true, row("1", ChatDecode.USER, "s1"))), "rows of another session");
        t.check(!room.fail(old, HarnessFailure.SERVER) && !room.current(old), "failure of another session");
        t.equal(room.take(), "C1\t3\ts2\twait\t99\t\t0\n", "empty");
        t.check(!room.stopping("s1", true), "stop of another session");
    }

    private static void kept() {
        ChatRoom room = opened(view(true, row("1", ChatDecode.USER, "Hi")));
        t.check(room.stopping("s1", true), "stopping");
        t.check(room.take().contains("\tlive\t99\trs\t"), "shown");
        t.check(room.pause(), "connection lost");
        t.equal(room.take(), "C1\t3\ts1\twait\t99\tr\t1\n", "rows stay");
        room.open("s2");
        room.take();
        room.open("s1");
        t.check(room.take().contains("R\t1\tu\t\t\tHi"), "rows of before while it loads");
    }

    private static void bounded() {
        List<ChatDecode.Entry> rows = new ArrayList<>();
        for (int i = 0; i < 200; i++) rows.add(row("e" + i, ChatDecode.USER, "m" + i));
        ChatRoom room = opened(new ChatDecode.View(rows, false, false, Collections.emptySet()));
        String page = room.take();
        t.equal(page.split("\n").length - 1, ChatRoom.MAX_ROWS / 2, "rows");
        t.check(page.contains("\tm\t0\n") && page.contains("R\te199\t"), "the newest, with a mark");
        rows.add(row("e200", ChatDecode.USER, "m200"));
        room.update(room.subscribe(), new ChatDecode.View(rows, false, false, Collections.emptySet()));
        t.equal(room.take().split("\n").length - 1, 1, "the window does not move with every row");
        room = opened(view(false, row("1", ChatDecode.ASSISTANT, String.join("", Collections.nCopies(20_000, "x")))));
        page = room.take();
        t.check(page.contains("R\t1\ta\tc\t") && page.length() < ChatRoom.MAX_ROW_TEXT + 100, "one long row is cut");
    }

    private static final long NOW = 10 * ChatRoom.OLD_MS;

    /** A server that shows the message with this id in the transcript. */
    private static ChatDecode.View shows(String request) {
        ChatDecode.State state = new ChatDecode.State();
        ChatDecode.apply(state, Json.parse("{\"type\":\"event\",\"event\":{\"type\":\"user/message\",\"seq\":4,\"data\":"
                + "{\"content\":\"Do it\",\"source\":{\"kind\":\"user\",\"rpcId\":\"" + request + "\"}}}}"));
        return state.view();
    }

    private static void restart() {
        Kept kept = new Kept();
        ChatRoom room = new ChatRoom(3, kept);
        for (String id : new String[] {"r1", "r2", "r3", "r4"}) room.add("s1", "Text " + id, id, NOW);
        room.held(room.next());
        room.refused(room.next(), HarnessFailure.REJECTED);
        room.next();
        t.equal(kept.states(), "[r1:1, r2:2, r3:0, r4:0]", "every change is saved");

        // The process ends here, and the next one starts with what was saved.
        room = new ChatRoom(3, kept);
        room.add("s1", "New", "r5", NOW);
        room.restore(new ArrayList<>(kept.rows.values()), NOW + 1);
        room.open("s1");
        String page = room.take();
        t.check(page.contains("R\tr1\tu\tq\t\tText r1") && page.contains("R\tr2\tu\tx\t20\tText r2")
                && page.contains("R\tr3\tu\tpw\t") && page.contains("R\tr4\tu\tpw\t") && page.contains("R\tr5\tu\tpwn\t"), "all are back");
        ChatRoom.Prompt next = room.next();
        t.equal(next.request + next.text, "r3Text r3", "the same id goes out again, the oldest first");
        room.held(next);
        t.equal(room.next().request, "r4", "then the next one");
        room.update(room.subscribe(), shows("r4"));
        t.equal(kept.states(), "[r2:2, r5:0]", "what the transcript has, or the server had, is not kept");
        room.held(next);
        room.refused(next, HarnessFailure.SERVER);
        t.equal(kept.states(), "[r2:2, r5:0]", "a late answer brings nothing back");

        room = new ChatRoom(3, kept);
        room.restore(new ArrayList<>(kept.rows.values()), NOW + ChatRoom.OLD_MS + 1);
        t.equal(room.next(), null, "an old message waits for the user");
        room.open("s1");
        t.check(room.take().contains("R\tr5\tu\txu\t4\tNew"), "and is not confirmed");
        t.check(room.again("r5"), "again");
        t.equal(room.next().request, "r5", "with the same id");
    }

    private static void doubt() {
        Kept kept = new Kept();
        ChatRoom room = new ChatRoom(3, kept);
        room.open("s1");
        room.add("s1", "Go", "r1", NOW);
        ChatRoom.Prompt prompt = room.next();
        t.check(!room.remove("r1") && room.edit("r1") == null, "not while it goes out");
        t.equal(room.tried(prompt, HarnessFailure.TIMEOUT), 1, "tries are counted");
        t.equal(kept.rows.get("r1").tries, 1, "and saved");
        t.equal(room.edit("r1"), null, "no second message with a new id");
        room.refused(room.next(), HarnessFailure.REJECTED);
        t.check(room.take().contains("R\tr1\tu\txu\t20\tGo"), "an earlier try may have arrived");
        t.equal(kept.states(), "[r1:3]", "also after a restart");
        t.equal(room.edit("r1"), null, "still not");
        t.check(room.remove("r1") && !room.remove("r1"), "but it can be removed");
        t.equal(kept.states(), "[]", "also from the Store");
    }

    private static void offline() {
        ChatRoom room = new ChatRoom(3, new Kept());
        room.open("s1");
        room.add("s1", "Go", "r1", NOW);
        t.check(room.take().contains("R\tr1\tu\tpwn\t\tGo"), "waits for the connection");
        ChatRoom.Prompt prompt = room.next();
        t.check(room.take().contains("R\tr1\tu\tp\t\tGo"), "on its way");
        room.tried(prompt, HarnessFailure.CONNECT);
        t.check(room.take().contains("R\tr1\tu\tpw\t\tGo"), "waits again, after a try");
    }

    private static void edit() {
        Kept kept = new Kept();
        ChatRoom room = new ChatRoom(3, kept);
        room.open("s1");
        String text = String.join("", Collections.nCopies(ChatRoom.MAX_ROW_TEXT + 5, "x"));
        room.add("s1", text, "r1", NOW);
        room.add("s1", "Two", "r2", NOW);
        ChatRoom.Prompt taken = room.edit("r1");
        t.check(taken != null && taken.text.equals(text) && taken.session.equals("s1"), "the whole text, never tried");
        t.equal(kept.states(), "[r2:0]", "it is a draft now");
        room.refused(room.next(), HarnessFailure.REJECTED);
        t.equal(room.edit("r2").text, "Two", "after a clear refusal");
        t.check(room.next() == null && !room.again("r2"), "it can't go out any more");
        room.add("s1", "Three", "r3", NOW);
        room.held(room.next());
        t.check(!room.remove("r3") && room.edit("r3") == null, "the server has it");
    }

    private static void saved() {
        ChatDecode.View last = view(false, row("1", ChatDecode.USER, "Hi"));
        ChatRoom room = new ChatRoom(3, new Kept());
        t.check(!room.saved("s1", last), "no session");
        room.open("s1");
        t.check(!room.saved("s2", last) && !room.saved("s1", null), "another session, or none");
        t.check(room.saved("s1", last), "shown at once");
        t.equal(room.take(), "C1\t3\ts1\twait\t99\tk\t0\nR\t1\tu\t\t\tHi\t\n", "marked");
        int ticket = room.subscribe();
        room.fail(ticket, HarnessFailure.SERVER);
        t.equal(room.take(), "C1\t3\ts1\tfailed\t19\tk\t1\n", "still there after a failure");
        room.update(room.subscribe(), view(false, row("9", ChatDecode.USER, "New")));
        t.equal(room.take(), "C1\t3\ts1\tlive\t99\t\t0\nR\t9\tu\t\t\tNew\t\n", "the server replaces it");
        t.check(!room.saved("s1", last), "too late");
        room.pause();
        t.check(!room.saved("s1", last), "older than what is shown");
        room.open("s2");
        t.equal(room.take(), "C1\t3\ts2\twait\t99\t\t0\n", "nothing of it in the next session");
    }

    private static void looking() {
        ChatRoom room = new ChatRoom(3, new Kept());
        room.open("s1");
        room.look("s1");
        t.equal(room.take(), null, "not known yet whether there are rows");
        t.check(!room.saved("s2", null), "another session");
        t.equal(room.take(), null, "still not known");
        t.check(room.saved("s1", null), "there are none");
        t.equal(room.take(), "C1\t3\ts1\twait\t99\t\t0\n", "loading");

        room.open("s2");
        room.look("s2");
        room.update(room.subscribe(), view(false, row("9", ChatDecode.USER, "New")));
        t.check(room.take().contains("live"), "the server was faster");
        t.check(room.saved("s2", view(false, row("1", ChatDecode.USER, "Old"))), "the answer is late");
        t.equal(room.take(), null, "and changes nothing");

        room.open("s3");
        room.look("s3");
        room.close("s3");
        room.open("s3");
        t.check(room.take() != null, "closing ends the wait");
    }

    private static void unsaved() {
        ChatRoom room = opened(view(false, row("1", ChatDecode.USER, "Hi")));
        room.open("s2");
        room.update(room.subscribe(), view(false));
        t.equal(room.unsaved().keySet().toString(), "[s1]", "also after leaving, but not an empty one");
        t.check(room.unsaved().isEmpty(), "once");
        room.open("s3");
        room.saved("s3", view(false, row("1", ChatDecode.USER, "Hi")));
        t.check(room.unsaved().isEmpty(), "what came from the Store does not go back");
    }
}
