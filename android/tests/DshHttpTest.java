package ir.aturzone.dshremote;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

/** Host-JVM tests for the native DSH HTTP transport against a local fake server. */
public final class DshHttpTest {
    private static int checks;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/base/start", ex -> {
            ex.getResponseHeaders().add("Set-Cookie", "gw=ok; Path=/; HttpOnly");
            ex.getResponseHeaders().add("Location", "/base/step");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        server.createContext("/base/step", ex -> {
            String cookie = ex.getRequestHeaders().getFirst("Cookie");
            send(ex, cookie != null && cookie.contains("gw=ok") ? 200 : 401, "done");
        });
        server.createContext("/base/api/session/list", ex -> {
            String cookie = ex.getRequestHeaders().getFirst("Cookie");
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            boolean good = cookie != null && cookie.contains("sid=abc") && body.contains("\"type\":\"client-request\"")
                    && body.contains("\"method\":\"session/list\"") && body.contains("\"request\":{}");
            if (!good) { send(ex, 401, "no"); return; }
            String rpcId = body.substring(body.indexOf("\"rpcId\":\"") + 9);
            rpcId = rpcId.substring(0, rpcId.indexOf('"'));
            send(ex, 200, "{\"type\":\"server-response\",\"rpcId\":\"" + rpcId
                    + "\",\"result\":{\"ok\":true,\"value\":{\"items\":[{\"sessionId\":\"s1\",\"updatedAt\":1,\"running\":false,\"blank\":false,\"agentAvailable\":true}]}}}");
        });
        server.createContext("/base/api/session/state", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String rpcId = body.substring(body.indexOf("\"rpcId\":\"") + 9);
            rpcId = rpcId.substring(0, rpcId.indexOf('"'));
            send(ex, 200, "{\"type\":\"server-response\",\"rpcId\":\"" + rpcId
                    + "\",\"result\":{\"ok\":false,\"error\":{\"code\":\"session/not-found\",\"message\":\"gone\"}}}");
        });
        server.createContext("/base/login", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (body.equals("user=atur&pass=a%26b")) {
                ex.getResponseHeaders().add("Set-Cookie", "sid=abc; Path=/; HttpOnly");
                send(ex, 200, "ok");
            } else send(ex, 403, "bad form");
        });
        server.start();
        File dir = Files.createTempDirectory("dshhttp").toFile();
        File jar = new File(dir, "cookies.txt");
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/base/";
        try {
            DshHttp http = new DshHttp(base, jar);
            DshHttp.Response redirected = http.get("start");
            check(redirected.status == 200 && redirected.text().equals("done"), "redirect followed with cookie");
            check(http.cookieHeader().contains("gw=ok"), "cookie captured");
            check(jar.isFile() && Files.readString(jar.toPath()).contains("gw=ok"), "cookie persisted");
            DshHttp restored = new DshHttp(base, jar);
            check(restored.cookieHeader().contains("gw=ok"), "cookie restored");
            Map<String, String> form = new LinkedHashMap<>();
            form.put("user", "atur");
            form.put("pass", "a&b");
            check(restored.postForm("login", form).status == 200, "form encoded and posted");
            check(restored.cookieHeader().contains("sid=abc"), "login cookie captured");
            Map<String, Object> rpcArgs = new LinkedHashMap<>();
            rpcArgs.put("request", new LinkedHashMap<String, Object>());
            Object value = restored.rpc("session/list", rpcArgs);
            check(value instanceof Map && value.toString().contains("s1"), "rpc envelope/value parsed");
            try {
                restored.rpc("session/state", rpcArgs);
                check(false, "error should throw");
            } catch (DshHttp.DshException error) {
                check("session/not-found".equals(error.code) && !error.transport && error.getMessage().equals("gone"),
                        "business error parsed");
            }
            restored.clearCookies();
            check(restored.cookieHeader().isEmpty(), "cookies cleared");
            try {
                new DshHttp("ftp://x", null);
                check(false, "bad address accepted");
            } catch (DshHttp.DshException bad) {
                check("address/invalid".equals(bad.code), "bad address rejected");
            }
        } finally {
            server.stop(0);
            jar.delete(); dir.delete();
        }
        System.out.println(checks + " checks passed");
    }

    private static void send(HttpExchange ex, int status, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) { out.write(bytes); }
    }
}
