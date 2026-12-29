package ir.aturzone.dshremote;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Host-JVM tests for opening, dispatching and cancelling a DSH session/follow stream. */
public final class DshSessionStreamTest {
    private static int checks;
    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) throws Exception {
        List<String> sent = new ArrayList<>();
        List<String> events = new ArrayList<>();
        DshClient.Listener listener = new DshClient.Listener() {
            public void onStreamItem(String endpoint, Object value) { events.add("item:" + endpoint); }
            public void onStreamError(String endpoint, String code, String message) { events.add("err:" + endpoint + ":" + code); }
            public void onStreamEnd(String endpoint) { events.add("end:" + endpoint); }
        };
        DshClient client = new DshClient(null, listener, new DshClient.Transport() {
            public void connect() throws IOException { }
            public boolean sendText(String text) { sent.add(text); return true; }
            public void close() { }
        });
        client.connect();
        client.socketOpen();
        String sid = client.openSession("s1");
        check(sid != null, "session stream id");
        String frame = sent.get(sent.size() - 1);
        check(frame.contains("\"endpoint\":\"session/follow\""), "endpoint");
        check(frame.contains("\"type\":\"open\""), "open type");
        check(frame.contains("\"kind\":\"session\""), "address kind");
        check(frame.contains("\"sessionId\":\"s1\""), "address session");
        check(frame.contains("\"maxMessages\":60") && frame.contains("\"minMessages\":20")
                && frame.contains("\"minTurns\":2"), "history window");
        check(frame.contains("\"activate\":true") && frame.contains("\"assistantStream\":true"), "flags");
        check(client.openSession("") == null && client.openSession(null) == null, "bad ids refused");
        client.socketText("{\"type\":\"item\",\"streamId\":\"" + sid + "\",\"value\":{\"type\":\"snapshot\",\"records\":[]}}");
        client.socketText("{\"type\":\"item\",\"streamId\":\"" + sid + "\",\"value\":{\"type\":\"assistant-stream\",\"frame\":{\"type\":\"chunk\",\"index\":0,\"chunk\":{\"type\":\"text-delta\",\"text\":\"hi\"}}}}");
        check(events.size() == 2 && events.get(0).equals("item:session/follow") && events.get(1).equals("item:session/follow"), "session frames dispatched");
        client.closeSession(sid);
        String cancel = sent.get(sent.size() - 1);
        check(cancel.contains("\"type\":\"cancel\"") && cancel.contains(sid), "cancel sent");
        String sid2 = client.openSession("s2");
        client.socketText("{\"type\":\"error\",\"streamId\":\"" + sid2 + "\",\"error\":{\"code\":\"session/not-found\",\"message\":\"gone\"}}");
        check(events.contains("err:session/follow:session/not-found"), "error dispatched");
        client.close();
        check(!client.isOpen(), "closed");
        System.out.println(checks + " checks passed");
    }
}
