package ir.aturzone.dshremote;

import ir.aturzone.dshremote.DshLogin.Result;
import ir.aturzone.dshremote.DshLogin.State;
import ir.aturzone.dshremote.FakeDshServer.Fault;
import java.util.Map;

/** Host-JVM tests for native gateway and DSH sign-in. */
public final class DshLoginTest {
    private static final TestCases t = new TestCases();
    private static final String ROOT = "GET /";
    private static final String LIST = "POST /api/session/list";

    public static void main(String[] args) {
        t.run("DSH's own page is not a gateway", DshLoginTest::dshPage);
        t.run("token link", DshLoginTest::tokenLink);
        t.run("QR link", DshLoginTest::qrLink);
        t.run("QR link problems", DshLoginTest::qrProblems);
        t.run("lost QR answer", DshLoginTest::lostQrAnswer);
        t.run("gateway sign-in", DshLoginTest::gateway);
        t.run("gateway errors", DshLoginTest::gatewayErrors);
        t.run("scanned link behind a gateway", DshLoginTest::linkBehindGateway);
        t.run("ready needs session/list", DshLoginTest::readyNeedsSessionList);
        t.run("other sites", DshLoginTest::otherSites);
        t.run("403 and HTTP Basic", DshLoginTest::refusals);
        t.run("pairing", DshLoginTest::pairing);
        t.run("form parser", DshLoginTest::formParser);
        t.finish();
    }

    private static void state(Result result, State state, String code) {
        t.equal(result.state, state, "state");
        t.equal(result.code, code, "code");
        t.check(!String.valueOf(result.url).contains("token=") && !(result.url + result.message).contains(FakeDshServer.QR),
                "no secret in the result");
    }

    private static void dshPage() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().token("T").start()) {
            Result result = new DshLogin(TestCases.http(server)).begin(server.base().toString());
            state(result, State.DSH_LOGIN, "auth/sign-in");
            t.equal(result.form, null, "no password form");
        }
        try (FakeDshServer server = FakeDshServer.builder().token("T").pairing().start()) {
            state(new DshLogin(TestCases.http(server)).begin(null), State.DSH_LOGIN, "auth/sign-in");
        }
        try (FakeDshServer server = FakeDshServer.builder().token("T").plainSignIn().start()) {
            state(new DshLogin(TestCases.http(server)).begin(server.base().toString()), State.DSH_LOGIN, "auth/sign-in");
        }
    }

    private static void tokenLink() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().token("T").start()) {
            DshHttp http = TestCases.http(server);
            state(new DshLogin(http).begin(server.base() + "?token=wrong"), State.DSH_LOGIN, "login/refused");
            state(new DshLogin(http).begin(server.tokenLink()), State.READY, "");
            t.check(http.cookieHeader().startsWith("dsh-auth-"), "cookie captured");
            t.check(server.await(LIST).header("Cookie").contains("dsh-auth-"), "confirmed with the cookie");
            state(new DshLogin(http).begin(server.base().toString()), State.READY, "");
        }
    }

    private static void qrLink() throws Exception {
        for (String marker : new String[] {"?login=qr#", "#"}) {
            try (FakeDshServer server = FakeDshServer.builder().qr(FakeDshServer.QR).start()) {
                DshHttp http = TestCases.http(server);
                state(new DshLogin(http).begin(server.base() + marker + FakeDshServer.QR), State.READY, "");
                FakeDshServer.Request sent = server.await("POST /");
                t.equal(sent.query, "login=qr", "query");
                t.equal(sent.text(), FakeDshServer.QR, "body");
                t.equal(sent.header("Content-Type"), "text/plain", "content type");
                t.equal(server.count("POST /"), 1, "redeemed once");
                state(new DshLogin(http).begin(server.qrLink()), State.READY, "");
                t.equal(server.count("POST /"), 1, "a signed-in client leaves the link unused");
                state(new DshLogin(TestCases.http(server)).begin(server.qrLink()), State.DSH_LOGIN, "login/expired");
            }
        }
    }

    private static void qrProblems() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().qr(FakeDshServer.QR).start()) {
            DshLogin login = new DshLogin(TestCases.http(server));
            state(login.begin(server.base() + "?login=qr#short"), State.DSH_LOGIN, "login/invalid");
            state(login.begin(server.base() + "?login=qr"), State.DSH_LOGIN, "login/invalid");
            t.equal(server.requests().size(), 0, "a malformed link is not sent");
            server.fault("POST /", Fault.status(403));
            state(login.begin(server.qrLink()), State.ERROR, "auth/forbidden");
            server.fault("POST /", Fault.status(503));
            state(login.begin(server.qrLink()), State.ERROR, "http/503");
            server.fault("POST /", Fault.status(400));
            state(login.begin(server.qrLink()), State.DSH_LOGIN, "login/invalid");
            int sent = server.count("POST /");
            state(login.begin(server.base().toString()), State.DSH_LOGIN, "auth/sign-in");
            t.equal(server.count("POST /"), sent, "an old link is not sent again");
        }
    }

    private static void lostQrAnswer() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().qr(FakeDshServer.QR).start()) {
            DshLogin login = new DshLogin(TestCases.http(server));
            server.fault("POST /", Fault.dropAfter(0));
            try {
                login.begin(server.qrLink());
                t.check(false, "a lost answer must fail");
            } catch (DshHttp.DshException lost) {
                t.check(lost.code.startsWith("network/"), "network failure");
            }
            t.equal(server.count("POST /"), 1, "sent once");
            state(login.begin(server.qrLink()), State.DSH_LOGIN, "login/expired");
        }
    }

    private static void gateway() throws Exception {
        for (int status : new int[] {200, 302, 401, 403}) {
            try (FakeDshServer server = FakeDshServer.builder().gateway("atur", "s3 cret&", status).start()) {
                DshHttp http = TestCases.http(server);
                DshLogin login = new DshLogin(http);
                Result first = login.begin(server.base().toString());
                state(first, State.GATEWAY_FORM, "");
                t.check("user".equals(first.form.userField) && "pass".equals(first.form.passField), "fields");
                t.equal(first.form.hidden, Map.of("csrf", "a b&c"), "hidden field");
                t.equal(first.form.action, server.base() + "gateway/login", "action");
                Result wrong = login.loginGateway("atur", "bad");
                state(wrong, State.WRONG_PASSWORD, "auth/wrong-password");
                t.check(wrong.form != null, "form for the next try");
                state(login.loginGateway("atur", "s3 cret&"), State.READY, "");
                t.check(http.cookieHeader().contains("gw=1"), "gateway cookie");
                t.equal(server.count("POST /gateway/login"), 2, "one post for each try");
            }
        }
    }

    private static void gatewayErrors() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().gateway("atur", "pw", 401).start()) {
            DshLogin login = new DshLogin(TestCases.http(server));
            state(login.loginGateway("atur", "pw"), State.ERROR, "login/no-form");
            login.begin(server.base().toString());
            server.fault("POST /gateway/login", Fault.answer(401, "text/plain", "bad password"));
            state(login.loginGateway("atur", "bad"), State.WRONG_PASSWORD, "auth/wrong-password");
            server.fault("POST /gateway/login", Fault.status(429));
            state(login.loginGateway("atur", "pw"), State.ERROR, "http/429");
            server.fault("POST /gateway/login", Fault.status(403));
            state(login.loginGateway("atur", "pw"), State.ERROR, "auth/forbidden");
            state(login.loginGateway("atur", "pw"), State.READY, "");
        }
    }

    private static void linkBehindGateway() throws Exception {
        for (int accept : new int[] {303, 200}) {
            try (FakeDshServer server = FakeDshServer.builder().gateway("atur", "pw", 200).gatewayAccepts(accept, "/")
                    .qr(FakeDshServer.QR).start()) {
                DshLogin login = new DshLogin(TestCases.http(server));
                state(login.begin(server.qrLink()), State.GATEWAY_FORM, "");
                state(login.loginGateway("atur", "bad"), State.WRONG_PASSWORD, "auth/wrong-password");
                t.equal(server.count("POST /"), 0, "the link waits for the gateway");
                state(login.loginGateway("atur", "pw"), State.READY, "");
                t.equal(server.count("POST /"), 1, "QR link redeemed once");
            }
            try (FakeDshServer server = FakeDshServer.builder().gateway("atur", "pw", 401).gatewayAccepts(accept, "/")
                    .token("T").start()) {
                DshLogin login = new DshLogin(TestCases.http(server));
                state(login.begin(server.tokenLink()), State.GATEWAY_FORM, "");
                state(login.loginGateway("atur", "pw"), State.READY, "");
                int opened = 0;
                for (FakeDshServer.Request request : server.requests()) if (request.query.contains("token=T")) opened++;
                t.equal(opened, 1, "token link opened once");
            }
            try (FakeDshServer server = FakeDshServer.builder().gateway("atur", "pw", 401).gatewayAccepts(accept, null)
                    .token("T").start()) {
                DshLogin login = new DshLogin(TestCases.http(server));
                login.begin(server.base().toString());
                state(login.loginGateway("atur", "pw"), State.DSH_LOGIN, "auth/sign-in");
            }
        }
    }

    private static void readyNeedsSessionList() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshLogin login = new DshLogin(TestCases.http(server));
            state(login.begin(server.base().toString()), State.READY, "");
            t.equal(server.count(LIST), 1, "session/list asked");
            server.fault(LIST, Fault.status(401));
            state(login.begin(server.base().toString()), State.DSH_LOGIN, "auth/sign-in");
            server.fault(LIST, Fault.status(404));
            state(login.begin(server.base().toString()), State.ERROR, "server/unsupported");
            server.fault(LIST, Fault.status(503));
            state(login.begin(server.base().toString()), State.ERROR, "http/503");
            server.onRpc("session/list", args -> { throw new FakeDshServer.RpcFailure("gateway/service-unavailable", "no"); });
            state(login.begin(server.base().toString()), State.ERROR, "gateway/service-unavailable");
        }
    }

    private static void otherSites() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshLogin login = new DshLogin(TestCases.http(server));
            String vite = "<html><body><div id=\"app\"></div><script src=\"/assets/index-4f3a.js\"></script></body></html>";
            for (int status : new int[] {404, 405}) {
                server.fault(ROOT, Fault.answer(200, "text/html", vite));
                server.fault(LIST, Fault.status(status));
                state(login.begin(server.base().toString()), State.ERROR, "server/not-dsh");
            }
            server.fault(ROOT, Fault.answer(200, "text/html", vite));
            server.fault(LIST, Fault.answer(200, "text/html", vite));
            state(login.begin(server.base().toString()), State.ERROR, "server/not-dsh");
            server.fault(ROOT, Fault.status(502));
            state(login.begin(server.base().toString()), State.ERROR, "http/502");
        }
        t.check(!DshLogin.looksBooted("<script src=\"assets/index-1.js\"></script>"), "Vite is not DSH");
        t.check(!DshLogin.looksBooted("window.__dsh_other=1"), "another marker is not the boot data");
        t.check(DshLogin.looksBooted("window.__DSH_BOOT__={}"), "boot data");
    }

    private static void refusals() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshLogin login = new DshLogin(TestCases.http(server));
            server.fault(ROOT, Fault.answer(401, "text/html", "<h1>401</h1>", "WWW-Authenticate: Basic realm=\"x\""));
            state(login.begin(server.base().toString()), State.ERROR, "auth/basic");
            server.fault(ROOT, Fault.answer(403, "text/html", "<h1>403</h1>"));
            state(login.begin(server.base().toString()), State.ERROR, "auth/forbidden");
        }
    }

    private static void pairing() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            server.fault(ROOT, Fault.answer(200, "text/html", "<h1>Connect to this Host</h1><button>Request to pair</button>"));
            state(new DshLogin(TestCases.http(server)).begin(server.base().toString()), State.PAIRING, "");
        }
        try (FakeDshServer server = FakeDshServer.builder().pairing().start()) {
            DshHttp http = TestCases.http(server);
            String body = "{\"id\":\"8b0c6d0e-3c53-4a55-9a3b-0d6f0c6a7b11\",\"secret\":\"" + FakeDshServer.QR + "\"}";
            t.equal(http.postJson("pairing/request", body).status, 200, "request");
            t.check(http.postJson("pairing/status", body).text().contains("pending"), "pending");
            state(new DshLogin(http).begin(server.base().toString()), State.DSH_LOGIN, "auth/sign-in");
            server.pairStatus("completed");
            t.check(http.postJson("pairing/status", body).text().contains("completed"), "completed");
            state(new DshLogin(http).begin(server.base().toString()), State.READY, "");
        }
    }

    private static void formParser() {
        String base = "http://h.test/base/";
        DshLogin.Form form = DshLogin.parseForm("<form method='POST' action='x y?a=1&amp;b=2'><input name='email' type='email'>"
                + "<input type='password' name='pw'><input type='hidden' name='csrf' value='a\"b'></form>", base);
        t.check(form != null && "email".equals(form.userField) && "pw".equals(form.passField), "fields");
        t.equal(form.action, base + "x%20y?a=1&b=2", "action with an entity and a space");
        t.equal(form.hidden.get("csrf"), "a\"b", "quoted value");
        t.equal(DshLogin.parseForm("<form><input type=text name=q></form>", base), null, "no password");
        t.equal(DshLogin.parseForm("<form action=\"x", base), null, "cut page");
        form = DshLogin.parseForm("<form><input type=text name=q></form><form><input type=password name=p></form>", base);
        t.check(form != null && form.userField == null && form.action.equals(base), "second form, own address, no user field");
    }
}
