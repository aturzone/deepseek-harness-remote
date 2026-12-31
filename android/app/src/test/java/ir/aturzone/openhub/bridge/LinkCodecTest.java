package ir.aturzone.openhub.bridge;

import static ir.aturzone.openhub.HostTests.equal;
import static ir.aturzone.openhub.HostTests.refused;
import static ir.aturzone.openhub.HostTests.test;

import java.nio.charset.StandardCharsets;

/** The same addresses are in core/test/link_tests.blood. */
public final class LinkCodecTest {
    private static final String S = "://";

    private LinkCodecTest() {}

    public static void run() {
        test("pages open", () -> {
            String[] good = {
                "https" + S + "example.com", "https" + S + "example.com/a?b=c#d", "HTTPS" + S + "Example.com:8443/x",
                "http" + S + "192.168.1.20:4096/", "https" + S + "[::1]:80/", "https" + S + "example.com/@user/\u0633",
            };
            for (String each : good) equal(each, LinkCodec.address(bytes(each)));
        });
        test("everything else does not", () -> {
            String[] bad = {
                "", "example.com", "javascript:alert(1)", "file" + S + "/etc/passwd", "intent" + S + "x#Intent;end", "content" + S + "a/b",
                "data:text/html,x", "tel:1", "https:", "https" + S, "https" + S + "/path", "https" + S + "?q", "https" + S + ":80",
                "https" + S + "good.example@bad.example/", "https" + S + "g\u043eod.example/", "https" + S + "a.example/ b",
                " https" + S + "a.example/", "https" + S + "a.example\\@b.example", "https" + S + "a.example/\u202egpj",
                "https" + S + "a.example/\n", "https" + S + "a.example/\u200b", "javascript:https" + S + "a.example",
            };
            for (String each : bad) refused(() -> LinkCodec.address(bytes(each)));
            refused(() -> LinkCodec.address(bytes("https" + S + "a.example/" + "a".repeat(8192))));
            refused(() -> LinkCodec.address(new byte[] {'h', 't', 't', 'p', ':', '/', '/', 'a', (byte) 0xff}));
        });
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
