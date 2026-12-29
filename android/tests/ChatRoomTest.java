package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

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
        t.finish();
    }

    private static ChatDecode.Entry row(String id, int kind, String text) { return ChatDecode.Entry.of(id, kind, 1, text); }

    private static ChatDecode.View view(boolean running, ChatDecode.Entry... rows) {
        return new ChatDecode.View(Arrays.asList(rows), running, false, Collections.emptySet());
    }

    private static ChatRoom opened(ChatDecode.View first) {
        ChatRoom room = new ChatRoom(3);
        room.open("s1");
        room.update(room.subscribe(), first);
        return room;
    }

    private static void changes() {
        ChatRoom room = new ChatRoom(3);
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
        t.check(room.add("s1", "Do it", "r1") && !room.add("s1", "Do it", "r1"), "an id counts once");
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
        for (String id : new String[] {"r1", "r2", "r3"}) room.add("s1", id, id);
        room.held(room.next());
        room.held(room.next());
        room.update(room.subscribe(), new ChatDecode.View(new ArrayList<>(), false, false,
                new HashSet<>(Collections.singletonList("r2"))));
        String page = room.take();
        t.check(!page.contains("R\tr1") && page.contains("R\tr2\tu\tq") && page.contains("R\tr3\tu\tp"),
                "only what the server holds or never had");
    }

    private static void stale() {
        ChatRoom room = new ChatRoom(3);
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
}
