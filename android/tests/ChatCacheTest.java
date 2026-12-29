package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Host-JVM tests for the saved text of a transcript. */
public final class ChatCacheTest {
    private static final TestCases t = new TestCases();

    public static void main(String[] args) {
        t.run("there and back", ChatCacheTest::roundTrip);
        t.run("limits", ChatCacheTest::limits);
        t.run("damaged text", ChatCacheTest::damaged);
        t.finish();
    }

    private static ChatDecode.View view(List<ChatDecode.Entry> rows, boolean running) {
        return new ChatDecode.View(rows, running, false, Collections.singleton("r9"));
    }

    private static void roundTrip() {
        ChatDecode.State state = new ChatDecode.State();
        for (String event : new String[] {
                "\"user/message\",\"seq\":1,\"data\":{\"content\":\"Tab\\tand \\\"quote\\\" سلام\",\"source\":{\"kind\":\"user\",\"rpcId\":\"r1\"}}",
                "\"turn/start\",\"seq\":2,\"data\":{\"turn\":1}",
                "\"tool/call\",\"seq\":3,\"data\":{\"callId\":\"c1\",\"name\":\"bash\",\"arguments\":{\"command\":\"ls\"}}"}) {
            ChatDecode.apply(state, Json.parse("{\"type\":\"event\",\"event\":{\"type\":" + event + "}}"));
        }
        ChatDecode.View before = state.view();
        ChatDecode.View after = ChatCache.decode(ChatCache.encode(before));
        t.check(!after.running && !after.more && after.queued.isEmpty() && after.inputs.isEmpty(), "at rest");
        ChatDecode.Entry said = after.entries.get(0);
        t.equal(said.text, before.entries.get(0).text, "text");
        t.equal(said.request + said.kind + said.seq + said.id, "r1" + ChatDecode.USER + "1" + before.entries.get(0).id, "fields");
        for (ChatDecode.Entry entry : after.entries) t.check(!entry.streaming, "nothing that is not finished");
    }

    private static void limits() {
        List<ChatDecode.Entry> rows = new ArrayList<>();
        for (int i = 0; i < 300; i++) rows.add(ChatDecode.Entry.of("e" + i, ChatDecode.USER, i, "m" + i));
        ChatDecode.View after = ChatCache.decode(ChatCache.encode(view(rows, true)));
        t.equal(after.entries.size(), ChatCache.MAX_ENTRIES, "entries");
        t.check(after.more && after.entries.get(ChatCache.MAX_ENTRIES - 1).id.equals("e299"), "the newest, with a mark");
        rows.clear();
        for (int i = 0; i < 40; i++) rows.add(ChatDecode.Entry.of("e" + i, ChatDecode.USER, i, TestCases.repeat('x', 30_000)));
        String text = ChatCache.encode(view(rows, false));
        after = ChatCache.decode(text);
        t.check(text.length() < ChatCache.MAX_CHARS + 2_000, "characters");
        t.equal(after.entries.size(), ChatCache.MAX_CHARS / (ChatRoom.MAX_ROW_TEXT + 1), "whole entries");
        t.check(after.entries.get(0).text.length() == ChatRoom.MAX_ROW_TEXT + 1, "one long entry");
    }

    private static void damaged() {
        for (String text : Arrays.asList(null, "", "{", "[]", "{\"v\":2,\"entries\":[]}", "{\"v\":1}", "{\"v\":1,\"entries\":[3]}",
                "{\"v\":1,\"entries\":[{\"k\":1}]}")) {
            t.equal(ChatCache.decode(text), null, "ignored: " + text);
        }
        ChatDecode.View odd = ChatCache.decode("{\"v\":1,\"entries\":[{\"i\":\"a\"}],\"extra\":1}");
        t.equal(odd.entries.get(0).text, "", "missing fields are empty");
    }
}
