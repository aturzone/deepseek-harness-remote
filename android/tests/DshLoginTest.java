package ir.aturzone.dshremote;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Host-JVM tests for native gateway-form login and DSH entry probing. */
public final class DshLoginTest {
    private static int checks;
    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/base/", ex -> {
            String path = ex.getRequestURI().getPath();
            String cookie = ex.getRequestHeaders().getFirst("Cookie");
            if (path.equals("/base/login")) {
                if (ex.getRequestMethod().equals("POST")) {
                    String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    if (body.contains("user=atur") && body.contains("pass=s3cret") && body.contains("next=%2Fbase%2F")) {
                        ex.getResponseHeaders().add("Set-Cookie", "ra=1; Path=/");
                        send(ex, 200, "<html><body><div id=\"root\"></div><script>window.__DSH_BOOT__={}</script></body></html>");
                    } else send(ex, 200, "<html><body><form method=\"post\" action=\"/base/login\"><input type=\"text\" name=\"user\"><input type=\"password\" name=\"pass\"><input type=\"hidden\" name=\"next\" value=\"/base/\"></form>Invalid</body></html>");
                    return;
                }
                send(ex, 200, "<html><body><h1>Remote access</h1><form method=\"post\" action=\"/base/login\"><input name=\"user\" type=\"text\"><input type=\"password\" name=\"pass\"><input type=\"hidden\" name=\"next\" value=\"/base/\"></form></body></html>");
                return;
            }
            if (path.equals("/base/token")) {
                String query = ex.getRequestURI().getQuery();
                if (query != null && query.contains("token=ok")) {
                    ex.getResponseHeaders().add("Set-Cookie", "dsh=1; Path=/; HttpOnly");
                    send(ex, 200, "<html><body><script>window.__DSH_BOOT__={}</script></body></html>");
                } else send(ex, 401, "<html><body><form method=\"post\" action=\"/base/login\"><input type=\"text\" name=\"user\"><input type=\"password\" name=\"pass\"></form></body></html>");
                return;
            }
            if (path.equals("/base/pair")) {
                send(ex, 200, "<html><body><h1>Connect to this Host</h1><button>Request to pair</button></body></html>");
                return;
            }
            send(ex, 200, "<html><body><form method=\"post\" action=\"/base/login\"><input name=\"user\"><input type=\"password\" name=\"pass\"><input type=\"hidden\" name=\"next\" value=\"/base/\"></form></body></html>");
        });
        server.start();
        File dir = Files.createTempDirectory("dshlogin").toFile();
        File jar = new File(dir, "cookies.txt");
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/base/";
            DshHttp http = new DshHttp(base, jar);
            DshLogin login = new DshLogin(http);
            DshLogin.Result first = login.begin(base);
            check(first.state == DshLogin.State.GATEWAY_FORM, "gateway form detected");
            check(first.form != null && "user".equals(first.form.userField) && "pass".equals(first.form.passField),
                    "username/password fields parsed");
            check(first.form.hidden.get("next").equals("/base/"), "hidden field preserved");
            check(first.form.action.endsWith("/base/login"), "action resolved");
            DshLogin.Result wrong = login.loginGateway("atur", "bad");
            check(wrong.state == DshLogin.State.GATEWAY_FORM, "wrong password stays on form");
            DshLogin.Result ok = login.loginGateway("atur", "s3cret");
            check(ok.state == DshLogin.State.READY, "gateway login reaches booted DSH");
            check(http.cookieHeader().contains("ra=1"), "gateway cookie captured");
            DshLogin.Result token = login.begin(base + "token?token=ok");
            check(token.state == DshLogin.State.READY, "token link redeems directly");
            DshLogin.Result pair = login.begin(base + "pair");
            check(pair.state == DshLogin.State.PAIRING, "DSH pairing page recognised");
            DshLogin.Form parsed = DshLogin.parseForm("<form method='POST' action='x?a=1&amp;b=2'><input name='email' type='email'><input type='password' name='pw'><input type='hidden' name='csrf' value='a\"b'></form>", base);
            check(parsed != null && "email".equals(parsed.userField) && "pw".equals(parsed.passField)
                    && parsed.action.endsWith("/base/x?a=1&b=2") && parsed.hidden.get("csrf").equals("a\"b"), "quoted attributes and entities");
        } finally {
            server.stop(0);
            jar.delete(); dir.delete();
        }
        System.out.println(checks + " checks passed");
    }

    private static void send(HttpExchange ex, int status, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) { out.write(bytes); }
    }
}
