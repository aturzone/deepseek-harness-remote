package ir.aturzone.dshremote;

import ir.aturzone.dshremote.FakeDshServer.Fault;
import ir.aturzone.dshremote.FakeDshServer.Tls;
import ir.aturzone.dshremote.TestCases.Events;
import java.io.File;
import java.io.IOException;

/** Host-JVM tests for TLS host names and the move from http to https. Skipped when the JDK has no keytool. */
public final class DshTlsTest {
    private static final TestCases t = new TestCases();
    private static Tls right;
    private static Tls wrong;

    public static void main(String[] args) throws Exception {
        right = Tls.create("ip:127.0.0.1,dns:localhost");
        wrong = Tls.create("dns:wrong.test");
        if (right == null || wrong == null) {
            System.out.println("skipped: keytool is unavailable");
            return;
        }
        t.run("trusted server", DshTlsTest::trusted);
        t.run("certificate for another host", DshTlsTest::wrongHost);
        t.run("untrusted certificate", DshTlsTest::untrusted);
        t.run("move to https", DshTlsTest::move);
        t.run("failed move to https", DshTlsTest::failedMove);
        t.run("scanned http link of an https server", DshTlsTest::scannedLink);
        t.run("http links of an https server", DshTlsTest::downgrade);
        t.finish();
    }

    private static void trusted() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().tls(right.server).token("T").start()) {
            DshHttp http = new DshHttp(server.base().toString(), TestCases.jar(), right.client);
            t.equal(new DshLogin(http).begin(server.tokenLink()).state, DshLogin.State.READY, "signed in");
            Events events = new Events();
            DshClient client = new DshClient(http, new DshClient.Listener() {
                @Override public void onStreamItem(String endpoint, Object value) { events.add(endpoint); }
            });
            client.connect();
            events.await(DshClient.STREAM_CONTROL);
            t.equal(server.awaitPeer(0).request.header("Origin"), "https://127.0.0.1:" + server.port(), "origin");
            client.close();
            server.awaitPeer(0).awaitClosed();
            t.equal(server.awaitPeer(0).closeCode(), 1000, "close frame over TLS");
        }
    }

    private static void wrongHost() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().tls(wrong.server).start()) {
            refused(server, new DshHttp(server.base().toString(), null, wrong.client));
        }
    }

    private static void untrusted() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().tls(right.server).start()) {
            refused(server, new DshHttp(server.base().toString(), null));
        }
    }

    private static void refused(FakeDshServer server, DshHttp http) throws Exception {
        http.importCookieHeader("sid=1");
        try {
            http.get("");
            t.check(false, "HTTPS request must fail");
        } catch (DshHttp.DshException failure) {
            t.check(failure.code.startsWith("network/SSL"), "HTTPS failure " + failure.code);
        }
        try {
            new DshClient(http, null).connect();
            t.check(false, "WebSocket must fail");
        } catch (IOException expected) {
            t.check(expected instanceof javax.net.ssl.SSLException, "WebSocket failure " + expected.getClass());
        }
        t.equal(server.requests().size(), 0, "requests that reached the server");
    }

    private static void move() throws Exception {
        try (FakeDshServer plain = FakeDshServer.builder().start();
                FakeDshServer secure = FakeDshServer.builder().tls(right.server).token("T").start()) {
            File jar = TestCases.jar();
            DshHttp http = new DshHttp(plain.base().toString(), jar, right.client);
            t.equal(http.secureBase(), "", "before the move");
            plain.fault("GET /", Fault.redirect(301, secure.base().toString()));
            http.get("");
            t.equal(http.secureBase(), secure.base().toString(), "address to save");
            t.equal(http.baseUri(), secure.base(), "base");
            http.open(plain.base() + "?token=T");
            t.check(http.cookieHeader().startsWith("dsh-auth-"), "Secure cookie sent over https");
            http.rpc("session/list", TestCases.listArgs());
            t.equal(plain.requests().size(), 1, "requests over http after the move");

            DshHttp restarted = new DshHttp(plain.base().toString(), jar, right.client);
            t.equal(restarted.cookieHeader(), "", "Secure cookie not offered for http");
            restarted.get("");
            t.equal(plain.await("GET /").header("Cookie"), "", "Secure cookie not sent over http after a restart");
            t.check(new DshHttp(secure.base().toString(), jar, right.client).cookieHeader().startsWith("dsh-auth-"),
                    "cookie usable with the saved https address");
        }
    }

    private static void failedMove() throws Exception {
        try (FakeDshServer plain = FakeDshServer.builder().start();
                FakeDshServer secure = FakeDshServer.builder().tls(wrong.server).start()) {
            DshHttp http = new DshHttp(plain.base().toString(), null, wrong.client);
            plain.fault("GET /", Fault.redirect(301, secure.base().toString()));
            try {
                http.get("");
                t.check(false, "the https server must be refused");
            } catch (DshHttp.DshException failure) {
                t.check(failure.code.startsWith("network/SSL"), "failure " + failure.code);
            }
            t.equal(http.baseUri(), plain.base(), "base unchanged");
            t.equal(http.secureBase(), "", "nothing to save");
        }
    }

    private static void scannedLink() throws Exception {
        try (FakeDshServer plain = FakeDshServer.builder().start();
                FakeDshServer secure = FakeDshServer.builder().tls(right.server).qr(FakeDshServer.QR).start()) {
            plain.fault("GET /", Fault.redirect(308, secure.base().toString()));
            DshHttp http = new DshHttp(plain.base().toString(), null, right.client);
            DshLogin.Result result = new DshLogin(http).begin(plain.base() + "?login=qr#" + FakeDshServer.QR);
            t.equal(result.state, DshLogin.State.READY, "signed in");
            t.equal(plain.requests().size(), 1, "requests over http");
            t.equal(plain.count("POST /"), 0, "login token sent over http");
        }
    }

    private static void downgrade() throws Exception {
        try (FakeDshServer secure = FakeDshServer.builder().tls(right.server).start();
                FakeDshServer other = FakeDshServer.builder().start()) {
            DshHttp http = new DshHttp(secure.base().toString(), null, right.client);
            http.open("http://127.0.0.1:" + secure.port() + "/dsh/x");
            secure.await("GET /x");
            secure.fault("GET /back", Fault.redirect(302, "http://127.0.0.1:" + secure.port() + "/dsh/y"));
            http.get("back");
            secure.await("GET /y");
            t.code("network/downgrade", () -> http.open(other.base().toString()));
            t.equal(other.requests().size(), 0, "requests over http");
            t.equal(http.secureBase(), "", "an https address did not move");
        }
    }
}
