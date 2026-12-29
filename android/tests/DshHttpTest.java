package ir.aturzone.dshremote;

import ir.aturzone.dshremote.FakeDshServer.Fault;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Host-JVM tests for the native DSH HTTP transport. */
public final class DshHttpTest {
    private static final TestCases t = new TestCases();
    private static final String LIST = "POST /api/session/list";

    public static void main(String[] args) throws Exception {
        t.run("redirects and cookies", DshHttpTest::redirectsAndCookies);
        t.run("form encoding", DshHttpTest::formEncoding);
        t.run("rpc envelope", DshHttpTest::rpcEnvelope);
        t.run("rpc sign-in failures", DshHttpTest::rpcSignInFailures);
        t.run("rpc never follows a redirect", DshHttpTest::rpcNeverFollows);
        t.run("rpc is not sent twice", DshHttpTest::rpcIsNotSentTwice);
        t.run("rpc body limits", DshHttpTest::rpcBodyLimits);
        t.run("form reply body survives 401 and 403", DshHttpTest::formReplyBody);
        t.run("illegal URL characters", DshHttpTest::illegalUrlCharacters);
        t.run("other origins are refused", DshHttpTest::otherOrigins);
        t.run("damaged answers", DshHttpTest::damagedAnswers);
        t.run("addresses", DshHttpTest::addresses);
        t.run("cookie header import", DshHttpTest::cookieImport);
        t.finish();
    }

    private static void redirectsAndCookies() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            server.fault("GET /start", Fault.answer(302, "text/plain", "", "Set-Cookie: gw=ok; Path=/; HttpOnly", "Location: step"));
            File jar = TestCases.jar();
            DshHttp http = new DshHttp(server.base().toString(), jar);
            DshHttp.Response response = http.get("start");
            t.equal(response.url, server.base() + "step", "final address");
            t.check(server.await("GET /step").hasCookie("gw=ok"), "cookie sent after the redirect");
            t.equal(http.cookieHeader(), "gw=ok", "cookie header");
            t.check(new String(Files.readAllBytes(jar.toPath()), StandardCharsets.UTF_8).contains("gw=ok"), "cookie persisted");
            DshHttp restored = new DshHttp(server.base().toString(), jar);
            t.equal(restored.cookieHeader(), "gw=ok", "cookie restored");
            restored.clearCookies();
            t.equal(restored.cookieHeader(), "", "cookies cleared");
            t.equal(new DshHttp(server.base().toString(), jar).cookieHeader(), "", "cookies cleared on disk");
            for (int i = 0; i < 12; i++) server.fault("GET /loop", Fault.redirect(302, "loop"));
            t.code("network/redirect-loop", () -> http.get("loop"));
        }
    }

    private static void formEncoding() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Map<String, String> form = new LinkedHashMap<>();
            form.put("user name", "atur");
            form.put("pass", "a&b =+%cé");
            TestCases.http(server).postForm("login", form);
            FakeDshServer.Request request = server.await("POST /login");
            t.equal(request.header("Content-Type"), "application/x-www-form-urlencoded", "content type");
            t.equal(request.form(), form, "decoded fields");
        }
    }

    private static void rpcEnvelope() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshHttp http = TestCases.http(server);
            Map<?, ?> value = Json.map(http.rpc("session/list", TestCases.listArgs()));
            t.equal(Json.map(Json.list(value.get("items")).get(0)).get("sessionId"), "s1", "value");
            server.onRpc("session/state", args -> { throw new FakeDshServer.RpcFailure("session/not-found", "gone"); });
            DshHttp.DshException failure = t.code("session/not-found", () -> http.rpc("session/state", TestCases.listArgs()));
            t.check(!failure.transport && failure.getMessage().equals("gone"), "business error");
            server.fault(LIST, Fault.answer(200, "application/json",
                    "{\"type\":\"server-response\",\"rpcId\":\"other\",\"result\":{\"ok\":true,\"value\":1}}"));
            t.code("rpc/bad-envelope", () -> http.rpc("session/list", TestCases.listArgs()));
        }
    }

    private static void rpcSignInFailures() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().token("T").start()) {
            DshHttp http = TestCases.http(server);
            DshHttp.DshException failure = t.code("auth/sign-in", () -> http.rpc("session/list", TestCases.listArgs()));
            t.check(failure.transport && failure.status == 401, "401 from DSH");
            server.fault(LIST, Fault.answer(401, "text/plain", "no", "WWW-Authenticate: Basic realm=\"proxy\""));
            t.code("auth/basic", () -> http.rpc("session/list", TestCases.listArgs()));
            server.fault(LIST, Fault.status(403));
            t.code("auth/forbidden", () -> http.rpc("session/list", TestCases.listArgs()));
            server.fault(LIST, Fault.status(503));
            t.code("http/503", () -> http.rpc("session/list", TestCases.listArgs()));
            t.code("auth/sign-in", () -> http.rpc("session/unknown", TestCases.listArgs()));
            http.get("?token=T");
            t.code("http/404", () -> http.rpc("session/unknown", TestCases.listArgs()));
            server.fault(LIST, Fault.answer(200, "text/html", "<p>hello</p>"));
            t.code("rpc/bad-json", () -> http.rpc("session/list", TestCases.listArgs()));
        }
        try (FakeDshServer server = FakeDshServer.builder().gateway("atur", "pw", 200).start()) {
            DshHttp http = TestCases.http(server);
            t.code("auth/sign-in", () -> http.rpc("session/list", TestCases.listArgs()));
        }
    }

    private static void rpcNeverFollows() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().gateway("atur", "pw", 302).start()) {
            DshHttp http = TestCases.http(server);
            DshHttp.DshException failure = t.code("auth/sign-in", () -> http.rpc("session/list", TestCases.listArgs()));
            t.equal(failure.status, 302, "status");
            t.equal(server.requests().size(), 1, "requests");
        }
    }

    private static void rpcIsNotSentTwice() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshHttp http = TestCases.http(server);
            http.rpc("session/list", TestCases.listArgs());
            server.fault("POST /api/session/create", Fault.dropAfter(0));
            try {
                http.rpc("session/create", TestCases.listArgs());
                t.check(false, "a lost answer must fail");
            } catch (DshHttp.DshException failure) {
                t.check(failure.transport && failure.code.startsWith("network/"), "network failure");
            }
            t.equal(server.count("POST /api/session/create"), 1, "create requests");
        }
    }

    private static void rpcBodyLimits() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshHttp http = TestCases.http(server);
            String large = TestCases.repeat('x', 7_000_000);
            server.onRpc("session/state", args -> large);
            t.check(large.equals(http.rpc("session/state", TestCases.listArgs())), "7 MB answer");
            server.fault(LIST, Fault.body(DshHttp.MAX_BODY_BYTES + 1));
            t.code("rpc/too-large", () -> http.rpc("session/list", TestCases.listArgs()));
        }
    }

    private static void formReplyBody() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshHttp http = TestCases.http(server);
            for (int status : new int[] {401, 403}) {
                server.fault("POST /login", Fault.answer(status, "text/html", "try again"));
                Map<String, String> form = new LinkedHashMap<>();
                form.put("pass", "x");
                DshHttp.Response response = http.postForm("login", form);
                t.equal(response.status, status, "status");
                t.equal(response.text(), "try again", "body of a " + status);
            }
        }
    }

    private static void illegalUrlCharacters() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshHttp http = TestCases.http(server);
            http.get("a b?q=c d|e%20f%zz");
            FakeDshServer.Request request = server.await("GET /a%20b");
            t.equal(request.query, "q=c%20d%7Ce%20f%25zz", "query");
            server.fault("GET /old", Fault.redirect(302, "new page"));
            http.get("old");
            server.await("GET /new%20page");
            http.open(server.base() + "café#secret fragment");
            t.equal(server.await("GET /caf%C3%A9").query, "", "fragment not sent");
        }
        try (FakeDshServer server = FakeDshServer.builder().prefix("/my%20dsh/").start()) {
            DshHttp http = new DshHttp(" http://127.0.0.1:" + server.port() + "/my dsh ", TestCases.jar());
            t.equal(http.baseUri(), server.base(), "base with a space");
            http.rpc("session/list", TestCases.listArgs());
        }
    }

    private static void otherOrigins() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start(); FakeDshServer other = FakeDshServer.builder().start()) {
            DshHttp http = TestCases.http(server);
            http.importCookieHeader("sid=1");
            t.code("network/cross-origin", () -> http.open(other.base().toString()));
            t.code("network/cross-origin", () -> http.open("http://localhost:" + server.port() + "/dsh/"));
            server.fault("GET /away", Fault.redirect(302, other.base().toString()));
            t.code("network/cross-origin", () -> http.get("away"));
            t.code("network/bad-scheme", () -> http.open("ftp://127.0.0.1/x"));
            t.equal(other.requests().size(), 0, "requests to the other server");
        }
    }

    private static void damagedAnswers() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshHttp http = TestCases.http(server);
            for (Fault fault : List.of(Fault.dropAfter(0), Fault.dropAfter(8), Fault.shortBody(10))) {
                server.fault(LIST, fault);
                try {
                    http.rpc("session/list", TestCases.listArgs());
                    t.check(false, "a damaged answer must fail");
                } catch (DshHttp.DshException failure) {
                    t.check(failure.transport, "transport failure");
                }
            }
            http.rpc("session/list", TestCases.listArgs());
        }
    }

    private static void addresses() throws Exception {
        for (String bad : new String[] {null, "", "ftp://x", "http://", "nonsense"}) {
            t.code("address/invalid", () -> new DshHttp(bad, null));
        }
        DshHttp http = new DshHttp("HTTPS://Example.test:443/a", null);
        t.equal(http.baseUri().toString(), "https://Example.test:443/a/", "trailing slash");
        t.equal(http.origin(), "https://Example.test", "origin without the default port");
        t.equal(http.resolve("/api/x").toString(), "https://Example.test:443/a/api/x", "prefix kept");
        t.equal(http.secureBase(), "", "an https address did not move");
    }

    private static void cookieImport() throws Exception {
        DshHttp http = new DshHttp("http://127.0.0.1/", null);
        http.importCookieHeader("a=1; b=x=y; bad name=2; empty=; c=3");
        t.equal(http.cookieHeader(), "a=1; b=x=y; c=3", "valid pairs");
        http.importCookieHeader("a=2");
        t.equal(http.cookieHeader(), "b=x=y; c=3; a=2", "newer value");
        http.importCookieHeader(null);
        http.clearCookies();
        t.equal(http.cookieHeader(), "", "cleared");
    }
}
