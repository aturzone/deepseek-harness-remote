package ir.aturzone.dshremote;

import java.util.List;

/** Host-JVM tests for DSH session/follow transcript decoding. */
public final class ChatDecodeTest {
    private static int checks;
    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) {
        ChatDecode.State s = new ChatDecode.State();
        String snapshot = "{\"type\":\"snapshot\",\"cursor\":5,\"records\":["
                + "{\"type\":\"event\",\"event\":{\"type\":\"user/message\",\"seq\":1,\"data\":{\"role\":\"user\",\"content\":[{\"type\":\"text\",\"text\":\"Hello\"}],\"source\":{\"kind\":\"user\"}}}},"
                + "{\"type\":\"event\",\"event\":{\"type\":\"assistant/message\",\"seq\":2,\"data\":{\"message\":{\"content\":[{\"type\":\"reasoning\",\"text\":\"think\"},{\"type\":\"text\",\"text\":\"Hi there\"}]}}}},"
                + "{\"type\":\"event\",\"event\":{\"type\":\"tool/call\",\"seq\":3,\"data\":{\"callId\":\"c1\",\"name\":\"read_file\",\"arguments\":\"{\\\"path\\\":\\\"a.txt\\\"}\"}}},"
                + "{\"type\":\"event\",\"event\":{\"type\":\"tool/result\",\"seq\":4,\"data\":{\"message\":{\"toolCallId\":\"c1\",\"content\":[{\"type\":\"text\",\"text\":\"file body\"}]}}}},"
                + "{\"type\":\"event\",\"event\":{\"type\":\"turn/start\",\"seq\":5,\"data\":{\"turn\":1}}}"
                + "]}";
        check(ChatDecode.apply(s, Json.parse(snapshot)), "snapshot applied");
        check(s.entries().size() == 4, "snapshot entries");
        check(s.entries().get(0).kind == ChatDecode.USER && s.entries().get(0).text.equals("Hello"), "user text");
        check(s.entries().get(1).kind == ChatDecode.THINKING && s.entries().get(1).text.equals("think"), "thinking text");
        check(s.entries().get(2).kind == ChatDecode.ASSISTANT && s.entries().get(2).text.equals("Hi there"), "assistant text");
        check(s.entries().get(3).kind == ChatDecode.TOOL && s.entries().get(3).name.equals("read_file")
                && s.entries().get(3).text.contains("file body"), "tool result merged");
        check(s.running, "running after turn start");
        // live user event is ignored when seen, accepted when new
        check(!ChatDecode.apply(s, Json.parse("{\"type\":\"event\",\"event\":{\"type\":\"user/message\",\"seq\":1,\"data\":{\"source\":{\"kind\":\"user\"},\"content\":[{\"type\":\"text\",\"text\":\"dup\"}]}}}")), "duplicate seq ignored");
        check(ChatDecode.apply(s, Json.parse("{\"type\":\"event\",\"event\":{\"type\":\"user/message\",\"seq\":6,\"data\":{\"source\":{\"kind\":\"user\"},\"content\":[{\"type\":\"text\",\"text\":\"Next\"}]}}}")), "live user event");
        // streaming attempt
        check(ChatDecode.apply(s, Json.parse("{\"type\":\"assistant-stream\",\"frame\":{\"type\":\"start\",\"attemptId\":\"a1\"}}")), "stream start");
        check(ChatDecode.apply(s, Json.parse("{\"type\":\"assistant-stream\",\"frame\":{\"type\":\"chunk\",\"attemptId\":\"a1\",\"chunk\":{\"type\":\"text-delta\",\"text\":\"Hel\"}}}")), "delta 1");
        check(ChatDecode.apply(s, Json.parse("{\"type\":\"assistant-stream\",\"frame\":{\"type\":\"chunk\",\"attemptId\":\"a1\",\"chunk\":{\"type\":\"text-delta\",\"text\":\"lo\"}}}")), "delta 2");
        List<ChatDecode.Entry> list = s.entries();
        check(list.get(list.size() - 1).kind == ChatDecode.ASSISTANT && list.get(list.size() - 1).text.equals("Hello")
                && list.get(list.size() - 1).streaming, "stream appended");
        check(ChatDecode.apply(s, Json.parse("{\"type\":\"event\",\"event\":{\"type\":\"assistant/message\",\"seq\":7,\"data\":{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"Hello!\"}]}}}}")), "durable replaces stream");
        list = s.entries();
        check(list.get(list.size() - 1).text.equals("Hello!") && !list.get(list.size() - 1).streaming, "durable text");
        check(ChatDecode.apply(s, Json.parse("{\"type\":\"event\",\"event\":{\"type\":\"turn/end\",\"seq\":8,\"data\":{\"turn\":1}}}")), "turn end");
        check(!s.running, "not running after turn end");
        check(ChatDecode.apply(s, Json.parse("{\"type\":\"event\",\"event\":{\"type\":\"turn/error\",\"seq\":9,\"data\":{\"message\":\"boom\"}}}")), "error event");
        check(s.entries().get(s.entries().size() - 1).kind == ChatDecode.ERROR && s.entries().get(s.entries().size() - 1).text.equals("boom"), "error entry");
        check(!ChatDecode.apply(s, Json.parse("{\"type\":\"event\",\"event\":{\"type\":\"unknown/kind\",\"seq\":10,\"data\":{}}}")), "unknown event ignored");
        check(ChatDecode.apply(s, Json.parse("{\"type\":\"assistant-stream\",\"frame\":{\"type\":\"start\",\"attemptId\":\"a2\"}}")), "second stream start");
        check(ChatDecode.apply(s, Json.parse("{\"type\":\"assistant-stream\",\"frame\":{\"type\":\"end\",\"attemptId\":\"a2\",\"outcome\":{\"kind\":\"abandoned\"}}}")), "empty stream end");
        check(s.entries().get(s.entries().size() - 1).kind == ChatDecode.ERROR, "empty stream removed");
        System.out.println(checks + " checks passed");
    }
}
