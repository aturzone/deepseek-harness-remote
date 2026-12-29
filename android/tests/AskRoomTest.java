package ir.aturzone.dshremote;

import static ir.aturzone.dshremote.FakeDshServer.object;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Host-JVM tests for approvals and questions: DSH frames, the pages for the screen and the payloads of the answers. */
public final class AskRoomTest {
    private static final TestCases t = new TestCases();

    public static void main(String[] args) {
        t.run("an approval and its payload", AskRoomTest::approval);
        t.run("the exact command", AskRoomTest::command);
        t.run("questions and their payload", AskRoomTest::questions);
        t.run("answers that are not complete", AskRoomTest::incomplete);
        t.run("a question that can be remembered", AskRoomTest::remember);
        t.run("requests that can't be shown", AskRoomTest::blocked);
        t.run("one answer for each request", AskRoomTest::once);
        t.run("duplicate, late and foreign frames", AskRoomTest::stale);
        t.run("over a lost connection", AskRoomTest::resync);
        t.run("many requests", AskRoomTest::many);
        t.finish();
    }

    static Map<String, Object> approval(String id, String session, String callId) {
        return object("type", "waterfall", "event", "approval/request", "eventId", id, "agentId", session,
                "request", object("toolName", "bash", "callId", callId, "reason", "writes files"));
    }

    static Map<String, Object> question(String id, String session, Object... questions) {
        return object("type", "waterfall", "event", "user-questions/request", "eventId", id, "agentId", session,
                "request", object("questions", Arrays.asList(questions)));
    }

    private static Map<String, Object> option(String label) { return object("label", label, "description", "About " + label); }

    private static final Map<String, Object> COLOR = object("id", "q1", "question", "Which color?", "header", "Color",
            "options", Arrays.asList(option("Red (Recommended)"), option("Blue")));
    private static final Map<String, Object> PARTS = object("id", "q2", "question", "Which parts?", "multiSelect", true,
            "options", Arrays.asList(option("Top"), option("Side"), option("Back")));

    private static AskRoom opened() {
        AskRoom room = new AskRoom(3);
        room.open("s1");
        room.ready(room.subscribe());
        return room;
    }

    /** The number of the running subscription, which starts at 1 for {@link #opened}. */
    private static int ticket(AskRoom room) {
        for (int i = 0; i < 100; i++) if (room.current(i)) return i;
        throw new AssertionError("no subscription");
    }

    private static AskRoom with(Map<String, Object> frame) {
        AskRoom room = opened();
        room.add(ticket(room), DshAsks.ask(frame));
        return room;
    }

    private static String page(AskRoom room) { return room.take(callId -> null); }

    private static String payload(Map<String, Object> frame, String answer) {
        Ask ask = DshAsks.ask(frame);
        Ask.Reply reply = ask.read(answer);
        return reply == null ? null : Json.write(DshAsks.outcome(ask, reply));
    }

    private static void approval() {
        AskRoom room = with(approval("e1", "s1", "c1"));
        t.equal(page(room), "Q1\t3\ts1\ton\t99\t\nK\te1\ta\to\t99\t\tbash\twrites files\t\t\nC\ty\nC\tn\n", "page");
        t.equal(page(room), null, "nothing new");
        t.equal(payload(approval("e1", "s1", "c1"), "y"), "{\"kind\":\"result\",\"value\":\"allowed-once\"}", "allow");
        t.equal(payload(approval("e1", "s1", "c1"), "n"), "{\"kind\":\"result\",\"value\":\"rejected\"}", "deny");
        for (String wrong : new String[] {"", "Y", "N", "d", "r", "yes", "y\n", "y\nn", " y"}) {
            t.equal(payload(approval("e1", "s1", "c1"), wrong), null, "not offered: " + wrong);
        }
        Map<String, Object> frame = approval("e1", "s1", "c1");
        frame.put("request", object("toolName", "bash", "reason", "raw", "displayReason", object("en", "Needs the network", "zh", "x")));
        t.equal(DshAsks.ask(frame).reason, "Needs the network", "the text for users");
    }

    private static void command() {
        ChatDecode.State state = new ChatDecode.State();
        ChatDecode.apply(state, Json.parse("{\"type\":\"event\",\"event\":{\"type\":\"tool/call\",\"seq\":3,\"data\":{\"callId\":\"c1\","
                + "\"name\":\"bash\",\"arguments\":{\"command\":\"rm -r x\\n\\u202Els\",\"cwd\":\"/a\\ncommand: no\"}}}}"));
        ChatDecode.Input input = state.view().inputs.get("c1");
        t.equal(input.command, "rm -r x\n\\u202Els", "a hidden character is visible");
        t.equal(input.rest, "cwd: \"/a\\ncommand: no\"", "a value can't look like a field");
        t.check(!input.cut, "complete");
        AskRoom room = with(approval("e1", "s1", "c1"));
        t.check(room.take(state.view().inputs::get).contains("\te1\ta\to\t99\ti\tbash\twrites files\trm -r x\\n\\\\u202Els\tcwd: "), "on the page");
        String longText = TestCases.repeat('x', ChatDecode.MAX_COMMAND + 1);
        input = ChatDecode.Input.of(object("command", longText));
        t.check(input.cut && input.command.length() == ChatDecode.MAX_COMMAND + 1, "cut, and it says so");
        t.equal(ChatDecode.Input.of("{\"path\":\"/b\"}").rest, "path: \"/b\"", "arguments as text");
        ChatDecode.apply(state, Json.parse("{\"type\":\"event\",\"event\":{\"type\":\"tool/result\",\"seq\":4,\"data\":{\"message\":{\"toolCallId\":\"c1\"}}}}"));
        t.check(!state.view().inputs.containsKey("c1"), "forgotten with the result");
    }

    private static void questions() {
        Map<String, Object> frame = question("e2", "s1", COLOR, PARTS);
        AskRoom room = with(frame);
        String page = page(room);
        t.check(page.contains("K\te2\tq\to\t99\td\t") && page.contains("U\tf\tColor\tWhich color?\t\nO\ta\tRed\tAbout Red (Recommended)\n")
                && page.contains("U\tmf\t\tWhich parts?\t\nO\t\tTop\t"), "page: " + page);
        t.equal(payload(frame, "r\n0\t\n2,0\t"), "{\"kind\":\"result\",\"value\":{\"answers\":[{\"id\":\"q1\",\"selected\":[\"Red\"]},"
                + "{\"id\":\"q2\",\"selected\":[\"Back\",\"Top\"]}]}}", "the mark is not part of the answer");
        t.equal(payload(frame, "r\n\t Green\\nor \\\\ grey \n1\tand more"), "{\"kind\":\"result\",\"value\":{\"answers\":["
                + "{\"id\":\"q1\",\"selected\":[],\"custom\":\"Green\\nor \\\\ grey\"},"
                + "{\"id\":\"q2\",\"selected\":[\"Side\"],\"custom\":\"and more\"}]}}", "free text");
        t.equal(payload(frame, "d"), "{\"kind\":\"rejected\",\"error\":{\"name\":\"UserQuestionError\",\"code\":\"ASK_CANCELLED\","
                + "\"message\":\"the user cancelled ask_user_question\"}}", "no answer");
        Map<String, Object> twins = object("id", "q", "question", "?", "options", Arrays.asList(option("A (recommended)"), option("A")));
        t.equal(payload(question("e3", "s1", twins), "r\n0\t"), "{\"kind\":\"result\",\"value\":{\"answers\":[{\"id\":\"q\","
                + "\"selected\":[\"A (recommended)\"]}]}}", "two options stay different");
        t.equal(payload(question("e4", "s1", object("id", "q", "question", "Why?")), "r\n\tBecause"),
                "{\"kind\":\"result\",\"value\":{\"answers\":[{\"id\":\"q\",\"selected\":[],\"custom\":\"Because\"}]}}", "only free text");
        Json.map(frame.get("request"));
        Map<String, Object> waits = question("e5", "s1", COLOR);
        waits.put("request", object("questions", Arrays.asList(COLOR), "wait", object("callId", "c1", "timed", true)));
        t.check(DshAsks.ask(waits).timed && payload(waits, "d") == null, "one that a tool call waits for can't be declined");
    }

    private static void incomplete() {
        Map<String, Object> frame = question("e2", "s1", COLOR, PARTS);
        for (String wrong : new String[] {"r", "r\n0\t", "r\n0\t\n\t", "r\n0\t\n\t  ", "r\n0,1\t\n0\t", "r\n0\tx\n0\t", "r\n2\t\n0\t",
                "r\n0\t\n0,0\t", "r\n0\t\n-1\t", "r\n0\t\nx\t", "r\n0\n0", "r\n0\t\n0\t\n0\t", "y",
                "r\n0\t\n\t" + TestCases.repeat('x', Ask.MAX_CUSTOM + 1)}) {
            t.equal(payload(frame, wrong), null, "refused: " + wrong.substring(0, Math.min(20, wrong.length())));
        }
    }

    private static Map<String, Object> permission(Object remember) {
        List<Object> options = new ArrayList<>();
        for (String label : new String[] {"Yes", "No", "Always", "Never"}) options.add(option(label));
        return question("e6", "s1", object("id", "p", "question", "Raw?", "detail", "raw", "options", options, "intent",
                object("kind", "approval", "approve", "Yes", "reject", "No", "remember", remember, "subject", object("name", "Mail"),
                        "display", object("question", object("en", "Send mail?"), "detail", object("en", "To Ada")))));
    }

    private static void remember() {
        Map<String, Object> frame = permission(object("approve", "Always", "reject", "Never"));
        String page = page(with(frame));
        t.check(page.contains("\ta\to\t99\t\tMail\tSend mail?\\nTo Ada\t\t\nC\ty\nC\tn\nC\tY\nC\tN\n") && !page.contains("\nU"), "an approval: " + page);
        String[] codes = {"y", "Yes", "n", "No", "Y", "Always", "N", "Never"};
        for (int i = 0; i < codes.length; i += 2) {
            t.equal(payload(frame, codes[i]), "{\"kind\":\"result\",\"value\":{\"answers\":[{\"id\":\"p\",\"selected\":[\""
                    + codes[i + 1] + "\"]}]}}", codes[i + 1]);
        }
        t.equal(payload(frame, "d"), null, "it has a No");
        Map<String, Object> plain = permission(null);
        t.check(payload(plain, "Y") == null && payload(plain, "y") != null, "always only when it is offered");
        t.equal(DshAsks.ask(permission(object("approve", "Always", "reject", "Gone"))).kind, Ask.QUESTIONS, "labels that do not exist");
    }

    private static void blocked() {
        List<Object> nine = new ArrayList<>(Collections.nCopies(Ask.MAX_QUESTIONS + 1, COLOR));
        for (Map<String, Object> frame : Arrays.asList(question("e1", "s1"), question("e1", "s1", nine.toArray()),
                question("e1", "s1", object("id", "q")), question("e1", "s1", object("id", "q", "question", "?", "options", "x")),
                question("e1", "s1", object("id", "q", "question", "?", "options", Arrays.asList(option("A"), option("A")))))) {
            Ask ask = DshAsks.ask(frame);
            t.check(ask.blocked && ask.read("r\n0\t") == null && ask.read("d") == null, "only in the web view");
        }
        t.check(page(with(question("e1", "s1"))).contains("K\te1\tq\to\t99\tb\t"), "marked");
        Map<String, Object> other = approval("e1", "s1", "c1");
        other.put("event", "something/new");
        t.equal(DshAsks.ask(other), null, "an unknown event");
        t.equal(DshAsks.ask(approval("e 1", "s1", "c1")), null, "an odd id");
        t.equal(DshAsks.ask(approval("e1", "../s", "c1")), null, "an odd session");
    }

    private static void once() {
        AskRoom room = with(approval("e1", "s1", "c1"));
        t.equal(room.answer("s1", "e1", "Y"), null, "not offered");
        t.equal(room.answer("s2", "e1", "y"), null, "another session");
        page(room);
        t.equal(room.waiting().get(0).id, "e1", "waits for the user");
        t.check(room.answer("s1", "e1", "y") != null, "taken");
        t.check(room.waiting().isEmpty(), "waits no more");
        t.check(page(room).contains("\te1\ta\ts\t"), "sending");
        t.equal(room.answer("s1", "e1", "y"), null, "not twice");
        t.equal(room.answer("s1", "e1", "n"), null, "and not another one");
        t.check(page(room) != null, "the screen gets an answer to a refused tap");
        t.check(room.sent("e1") && !room.sent("e1"), "sent");
        t.check(page(room).contains("\te1\ta\td\t"), "answered");
        t.equal(room.answer("s1", "e1", "n"), null, "closed");
        t.check(room.drop("e1") && !room.drop("e1"), "and gone");
        t.equal(page(room), "Q1\t3\ts1\ton\t99\t\n", "empty");
    }

    private static void stale() {
        AskRoom room = opened();
        int ticket = ticket(room);
        Ask ask = DshAsks.ask(approval("e1", "s1", "c1"));
        t.check(!room.add(ticket - 1, ask), "an earlier subscription");
        t.check(!room.add(ticket, DshAsks.ask(approval("e9", "s2", "c1"))), "another session");
        t.check(room.add(ticket, ask) && !room.add(ticket, ask), "a duplicate");
        t.check(!room.end(ticket, "e9") && !room.end(ticket - 1, "e1"), "unknown ends");
        t.check(room.answer("s1", "e1", "y") != null, "answering");
        t.check(room.end(ticket, "e1") && !room.end(ticket, "e1"), "another client was faster");
        t.check(!room.sending("e1") && !room.sent("e1"), "so this answer does not count");
        t.check(page(room).contains("\te1\ta\te\t"), "ended");
        t.check(!room.add(ticket, ask) && page(room) == null, "a late copy does not open it again");
        t.equal(room.answer("s1", "e1", "y"), null, "no answer after the end");
        room.open("s2");
        t.equal(page(room), "Q1\t3\ts2\toff\t99\t\n", "nothing of it in the next session");
        t.check(!room.current(ticket), "its subscription is void");
        room.close("s1");
        t.check(page(room) == null, "not the open one");
        room.close("s2");
        t.equal(page(room), null, "closed");
    }

    private static void resync() {
        AskRoom room = opened();
        int first = ticket(room);
        for (String id : new String[] {"e1", "e2", "e3"}) room.add(first, DshAsks.ask(approval(id, "s1", "c")));
        room.answer("s1", "e1", "y");
        room.answer("s1", "e2", "y");
        room.unsure("e2", HarnessFailure.TIMEOUT);
        t.check(room.pause() && !room.pause(), "lost");
        t.check(!room.sending("e1"), "an answer that has not gone out stays back");
        t.equal(room.answer("s1", "e3", "y"), null, "nothing can be answered now");
        t.check(page(room).startsWith("Q1\t3\ts1\toff\t99\t\nK\te1\ta\tc\t99"), "checking");
        int next = room.subscribe();
        room.ready(next);
        room.add(next, DshAsks.ask(approval("e2", "s1", "c")));
        t.equal(room.settle(first), Collections.emptyList(), "an earlier check");
        t.equal(room.settle(next), Arrays.asList("e1", "e3"), "what the server does not name has ended");
        t.check(page(room).contains("\te2\ta\to\t4\t"), "the answer did not arrive, so it is open again");
        t.check(room.answer("s1", "e2", "n") != null, "and can be answered");
        t.check(room.fail(next, HarnessFailure.REJECTED) && page(room).startsWith("Q1\t3\ts1\tfailed\t20\t"), "no more updates");
    }

    private static void many() {
        AskRoom room = opened();
        int ticket = ticket(room);
        for (int i = 0; i <= AskRoom.MAX_ASKS; i++) room.add(ticket, DshAsks.ask(approval("e" + i, "s1", "c")));
        String page = page(room);
        t.check(page.startsWith("Q1\t3\ts1\ton\t99\tm\n") && room.crowded(), "more than shown");
        t.check(!page.contains("e" + AskRoom.MAX_ASKS + "\t"), "the first ones");
        room = opened();
        ticket = ticket(room);
        String big = TestCases.repeat('x', Ask.MAX_DETAIL);
        for (int i = 0; i < 12; i++) room.add(ticket, DshAsks.ask(question("e" + i, "s1", object("id", "q", "question", "?", "detail", big))));
        page = page(room);
        t.check(page.length() < AskRoom.MAX_PAGE_TEXT + 200 && page.contains("\t99\tm\n"), "one page is bounded");
    }
}
