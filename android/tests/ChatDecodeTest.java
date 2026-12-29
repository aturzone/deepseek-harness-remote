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
                && s.entries().get(3).text.equals("a.txt") && s.entries().get(3).result.equals("file body")
                && !s.entries().get(3).streaming, "tool result merged");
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
        check(!ChatDecode.apply(s, Json.parse("{\"type\":\"assistant-stream\",\"frame\":{\"type\":\"end\",\"attemptId\":\"a2\",\"outcome\":{\"kind\":\"abandoned\"}}}")), "empty stream end");
        check(s.entries().get(s.entries().size() - 1).kind == ChatDecode.ERROR, "an empty answer has no row");
        thinking();
        toolCalls();
        resumed();
        window();
        ends();
        System.out.println(checks + " checks passed");
    }

    /** JSON with single quotes. */
    private static boolean feed(ChatDecode.State state, String json) {
        return ChatDecode.apply(state, Json.parse(json.replace('\'', '"')));
    }

    private static boolean event(ChatDecode.State state, String type, int seq, String data) {
        return feed(state, "{'type':'event','event':{'type':'" + type + "','seq':" + seq + ",'data':" + data + "}}");
    }

    private static boolean chunk(ChatDecode.State state, int index, String type, String text) {
        return feed(state, "{'type':'assistant-stream','frame':{'type':'chunk','attemptId':'a','index':" + index
                + ",'chunk':{'type':'" + type + "','text':'" + text + "'}}}");
    }

    private static ChatDecode.Entry last(ChatDecode.State state) { return state.entries().get(state.entries().size() - 1); }

    private static void thinking() {
        ChatDecode.State s = new ChatDecode.State();
        event(s, "turn/start", 1, "{'turn':1}");
        feed(s, "{'type':'assistant-stream','frame':{'type':'start','attemptId':'a'}}");
        check(s.entries().isEmpty(), "no empty row before the first word");
        chunk(s, 0, "reasoning-delta", "Hmm");
        check(last(s).kind == ChatDecode.THINKING && last(s).streaming, "thinking has a row of its own");
        String thought = last(s).id;
        chunk(s, 1, "text-delta", "Yes");
        check(s.entries().size() == 2 && last(s).kind == ChatDecode.ASSISTANT && last(s).text.equals("Yes"), "then the answer");
        check(!s.entries().get(0).streaming, "thinking is complete");
        String answer = last(s).id;
        check(!chunk(s, 1, "text-delta", "Yes"), "a chunk counts once");
        check(!feed(s, "{'type':'assistant-stream','frame':{'type':'end','attemptId':'a','outcome':"
                + "{'kind':'committed','eventType':'assistant/message','seq':2}}}"), "the text stays until it is saved");
        event(s, "assistant/message", 2, "{'message':{'content':[{'type':'reasoning','text':'Hmm.'},{'type':'text','text':'Yes.'}]}}");
        check(s.entries().size() == 2 && s.entries().get(0).id.equals(thought) && last(s).id.equals(answer), "ids stay");
        check(last(s).text.equals("Yes.") && !last(s).streaming && s.running, "saved, and the turn goes on");
        check(!chunk(s, 2, "text-delta", "late"), "a late chunk is ignored");
        feed(s, "{'type':'assistant-stream','frame':{'type':'start','attemptId':'a'}}");
        chunk(s, 0, "text-delta", "Bad try");
        check(feed(s, "{'type':'assistant-stream','frame':{'type':'end','attemptId':'a','outcome':{'kind':'abandoned'}}}")
                && last(s).text.equals("Yes."), "an abandoned answer goes away");
    }

    private static void toolCalls() {
        ChatDecode.State s = new ChatDecode.State();
        event(s, "turn/start", 1, "{'turn':1}");
        event(s, "assistant/message", 2, "{'message':{'content':[{'type':'tool-call','id':'c1','name':'bash',"
                + "'arguments':'{\\'command\\':\\'ls -l\\',\\'timeout\\':5}'}]}}");
        event(s, "tool/call", 3, "{'callId':'c1','name':'bash','arguments':'{\\'command\\':\\'ls -l\\'}'}");
        check(s.entries().size() == 1 && last(s).streaming, "one row for a call");
        check(last(s).text.equals("ls -l"), "the command says what it does");
        event(s, "tool/result", 4, "{'message':{'toolCallId':'c1','content':'no such file'},'error':{'code':'EXIT'}}");
        check(last(s).failed && !last(s).streaming && last(s).result.equals("no such file"), "failed result");
        event(s, "tool/call", 5, "{'callId':'c2','name':'odd','arguments':{'n':1}}");
        check(s.entries().size() == 2 && last(s).text.contains("1"), "other arguments as they are");
        event(s, "turn/end", 6, "{'turn':1,'reason':{'kind':'completed'}}");
        check(!s.entries().get(1).streaming, "no tool runs after its turn");
    }

    private static void resumed() {
        ChatDecode.State s = new ChatDecode.State();
        feed(s, "{'type':'snapshot','cursor':4,'hasMore':true,'records':[{'type':'event','event':{'type':'user/message',"
                + "'seq':1,'data':{'content':[{'type':'text','text':'Go'}],'source':{'kind':'user','rpcId':'r1'}}}}],"
                + "'projections':{'values':{'inbox':{'next-turn':[{'source':{'kind':'user','rpcId':'r2'}}],'next-step':[]}}},"
                + "'assistantStream':{'revision':3,'activeAttempt':{'attemptId':'a','nextIndex':2,'stream':["
                + "{'type':'text-chunks','time0':1,'index':0,'dt':[1],'texts':['Hel','lo']}]}}}");
        check(s.running && last(s).text.equals("Hello") && last(s).streaming, "joins an answer that is on its way");
        check(!chunk(s, 1, "text-delta", "lo") && chunk(s, 2, "text-delta", "!") && last(s).text.equals("Hello!"), "goes on");
        ChatDecode.View view = s.view();
        check(view.entries.get(0).request.equals("r1") && view.queued.contains("r2") && view.more, "requests and window");
        chunk(s, 3, "text-delta", "!");
        check(view.entries.get(1).text.equals("Hello!"), "a view does not change");
    }

    private static void window() {
        ChatDecode.State s = new ChatDecode.State();
        feed(s, "{'type':'snapshot','cursor':4,'records':[{'type':'event','event':{'type':'tool/call','seq':3,"
                + "'data':{'callId':'c','name':'bash','arguments':''}}}]}");
        check(s.running && last(s).streaming, "a window inside a long turn");
        for (int i = 10; i < 10 + ChatDecode.MAX_ENTRIES + 5; i++) {
            event(s, "user/message", i, "{'content':[{'type':'text','text':'m" + i + "'}],'source':{'kind':'user'}}");
        }
        check(s.entries().size() == ChatDecode.MAX_ENTRIES && s.view().more, "bounded");
        check(!feed(s, "{'type':'event','event':{'type':'tool/result','seq':900,'surfaceOp':{'op':'replace','startSeq':3,"
                + "'endSeq':3},'data':{'message':{'toolCallId':'c','content':'pruned'}}}}"), "pruning keeps the rows");
        String cut = ChatDecode.cut("a" + new String(Character.toChars(0x1F600)) + "b", 2);
        check(!Character.isHighSurrogate(cut.charAt(1)), "no half of a surrogate pair");
    }

    private static void ends() {
        ChatDecode.State s = new ChatDecode.State();
        event(s, "turn/start", 1, "{'turn':1}");
        event(s, "turn/end", 2, "{'turn':1,'reason':{'kind':'aborted','reason':{'kind':'user'}}}");
        check(!s.running && last(s).kind == ChatDecode.NOTE && last(s).text.equals("Stopped"), "stopped");
        event(s, "turn/end", 3, "{'turn':2,'reason':{'kind':'error','error':{'message':'No credit','code':'HTTP_402'}}}");
        check(last(s).kind == ChatDecode.ERROR && last(s).text.equals("No credit"), "failed turn");
        check(!event(s, "user/message", 4, "{'content':'hidden','source':{'kind':'compaction'}}"), "only words of the user");
    }
}
