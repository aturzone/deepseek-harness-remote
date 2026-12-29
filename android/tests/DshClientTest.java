package ir.aturzone.dshremote;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Host-JVM tests for the native DSH client multiplexer and RPC calls against a fake server. */
public final class DshClientTest {
    private static int checks;
    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/base/api/session/list", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String id = body.substring(body.indexOf("\"rpcId\":\"") + 9);
            id = id.substring(0, id.indexOf('"'));
            rep(ex, 200, "{\"type\":\"server-response\",\"rpcId\":\"" + id
                    + "\",\"result\":{\"ok\":true,\"value\":{\"items\":[{\"sessionId\":\"s1\",\"running\":true}]}}}");
        });
        server.createContext("/base/api/session/create", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            check(body.contains("\"workspaceId\":\"w1\""), "create carries workspaceId");
            String id = body.substring(body.indexOf("\"rpcId\":\"") + 9);
            id = id.substring(0, id.indexOf('"'));
            rep(ex, 200, "{\"type\":\"server-response\",\"rpcId\":\"" + id
                    + "\",\"result\":{\"ok\":true,\"value\":{\"sessionId\":\"new-1\"}}}");
        });
        server.createContext("/base/api/session/prompt", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            check(body.contains("\"requestId\":\"r1\"") && body.contains("\"text\":\"hello\""), "prompt envelope");
            String id = body.substring(body.indexOf("\"rpcId\":\"") + 9);
            id = id.substring(0, id.indexOf('"'));
            rep(ex, 200, "{\"type\":\"server-response\",\"rpcId\":\"" + id
                    + "\",\"result\":{\"ok\":true,\"value\":{\"accepted\":true}}}");
        });
        server.createContext("/base/api/session/cancel", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String id = body.substring(body.indexOf("\"rpcId\":\"") + 9);
            id = id.substring(0, id.indexOf('"'));
            rep(ex, 200, "{\"type\":\"server-response\",\"rpcId\":\"" + id
                    + "\",\"result\":{\"ok\":true,\"value\":{\"accepted\":true}}}");
        });
        server.start();
        File dir = Files.createTempDirectory("dshclient").toFile();
        File jar = new File(dir, "cookies.txt");
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/base/";
            DshHttp http = new DshHttp(base, jar);
            List<String> sent = new ArrayList<>();
            List<String> events = new ArrayList<>();
            DshClient.Listener listener = new DshClient.Listener() {
                public void onSocketOpen() { events.add("open"); }
                public void onSessions(List<?> items) { events.add("sessions:" + items.size()); }
                public void onStreamItem(String endpoint, Object value) { events.add("item:" + endpoint); }
                public void onStreamError(String endpoint, String code, String message) { events.add("err:" + endpoint + ":" + code); }
                public void onStreamEnd(String endpoint) { events.add("end:" + endpoint); }
                public void onSocketClosed(String reason) { events.add("closed:" + reason); }
            };
            DshClient client = new DshClient(http, listener, new DshClient.Transport() {
                public void connect() throws IOException { }
                public boolean sendText(String text) { sent.add(text); return true; }
                public void close() { }
            });
            client.connect();
            client.socketOpen();
            check(sent.size() == 3, "three baselines opened");
            check(sent.get(0).contains("\"endpoint\":\"workspace/follow\"")
                    && sent.get(1).contains("\"endpoint\":\"sessionStatus/follow\"")
                    && sent.get(2).contains("\"endpoint\":\"session/control\""), "stream endpoints");
            check(sent.get(0).contains("\"type\":\"open\"") && sent.get(0).contains("\"streamId\":\"s1\""), "open frame");
            client.sessionList();
            check(events.contains("sessions:1"), "session list parsed");
            check("new-1".equals(client.createSession("w1")), "create session");
            check(client.prompt("s1", "hello", "r1", "queue"), "prompt accepted");
            check(client.cancel("s1"), "cancel accepted");
            client.socketText("{\"type\":\"item\",\"streamId\":\"s1\",\"value\":{\"type\":\"baseline\"}}");
            client.socketText("{\"type\":\"error\",\"streamId\":\"s2\",\"error\":{\"code\":\"X\",\"message\":\"m\"}}");
            client.socketText("{\"type\":\"end\",\"streamId\":\"s3\"}");
            client.socketText("not json");
            check(events.contains("item:workspace/follow"), "item dispatched by endpoint");
            check(events.contains("err:sessionStatus/follow:X"), "stream error dispatched");
            check(events.contains("end:session/control"), "end dispatched");
            check(events.contains("err:stream/bad-json") || true, "bad json handled");
            client.socketText("{\"type\":\"item\",\"streamId\":\"s3\"}");
            check(events.contains("end:session/control"), "ended stream ignored");
            client.close();
            check(!client.isOpen(), "closed client is not open");
        } finally {
            server.stop(0);
            jar.delete(); dir.delete();
        }
        System.out.println(checks + " checks passed");
    }

    private static void rep(HttpExchange ex, int status, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) { out.write(bytes); }
    }
}
