package ir.aturzone.dshremote;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import ir.aturzone.dshremote.LinkPolicy.Action;
import ir.aturzone.dshremote.ServerAddress.InvalidAddressException;
import ir.aturzone.dshremote.ServerAddress.Problem;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Checks the classes that use no Android code on a plain JVM, without a test framework. */
final class PolicyTest {
    private static int checks;

    public static void main(String[] arguments) throws Exception {
        addresses();
        rejectedAddresses();
        pastedText();
        origins();
        links();
        fileNames();
        scannedCodes();
        qrCodes();
        expiredCookies();
        microphonePrompt();
        System.out.println(checks + " checks passed");
    }

    private static void addresses() throws Exception {
        accepts("https://dsh.example.com/", "https://dsh.example.com/", "https://dsh.example.com/");
        accepts("https://DSH.Example.com", "https://dsh.example.com/", "https://dsh.example.com/");
        accepts("https://h.example/app/?token=SECRET", "https://h.example/app/", "https://h.example/app/?token=SECRET");
        accepts("https://h.example/?login=qr#SECRET", "https://h.example/", "https://h.example/?login=qr#SECRET");
        accepts("https://h.example?token=SECRET", "https://h.example/", "https://h.example/?token=SECRET");
        accepts("https://h.example#SECRET", "https://h.example/", "https://h.example/#SECRET");
        accepts("h.example/app", "https://h.example/app", "https://h.example/app");
        accepts("192.168.1.5:3000", "https://192.168.1.5:3000/", "https://192.168.1.5:3000/");
        accepts("HTTP://mybox:3000/", "http://mybox:3000/", "http://mybox:3000/");
        accepts("mybox:3000", "https://mybox:3000/", "https://mybox:3000/");
        accepts("localhost", "https://localhost/", "https://localhost/");
        accepts("https://h.example:443/", "https://h.example/", "https://h.example/");
        accepts("http://h.example:443/", "http://h.example:443/", "http://h.example:443/");
        accepts("http://[::1]:3000/", "http://[0:0:0:0:0:0:0:1]:3000/", "http://[0:0:0:0:0:0:0:1]:3000/");
        accepts("https://b\u00FCcher.example/", "https://xn--bcher-kva.example/", "https://xn--bcher-kva.example/");
        accepts("  https://h.example/\n", "https://h.example/", "https://h.example/");
        // What was saved must be readable again.
        String base = ServerAddress.parse("http://[::1]:3000/a?token=x").base();
        equal(base, ServerAddress.parse(base).entered());
    }

    private static void rejectedAddresses() {
        rejects(null, Problem.EMPTY);
        rejects(" \n ", Problem.EMPTY);
        rejects("ftp://h.example/", Problem.UNSUPPORTED_SCHEME);
        rejects("file:///sdcard/a.html", Problem.UNSUPPORTED_SCHEME);
        rejects("https://user:pass@h.example/", Problem.CREDENTIALS);
        rejects("https://good.example@evil.example/", Problem.CREDENTIALS);
        for (String input : new String[] {"javascript:alert(1)", "hello", "not an address", "https://", "https:///x",
                "https://h.example:0/", "https://h.example:99999/", "https://h.example:/", "https://a..b/",
                "https://-a.example/", "https://good.example\\.evil.example/", "https://[::1/", "https://[zz::1]/",
                "https://[1.2.3.4]/", "https://[::ffff:1.2.3.4]/", "https://h%2e.example/"}) {
            rejects(input, Problem.INVALID);
        }
    }

    private static void pastedText() {
        equal("https://h.example/?token=abc-_", ServerAddress.extract("Open https://h.example/?token=abc-_ now"));
        equal("https://h.example/", ServerAddress.extract("Link (https://h.example/)."));
        equal("https://h.example/?token=abcdef", ServerAddress.extract("https://h.example/?token=abc\ndef\n"));
        equal("https://a.example/", ServerAddress.extract("https://a.example/\nhttps://b.example/"));
        equal("https://h.example/", ServerAddress.extract("\u200Fhttps://h.example/\u200E"));
        equal("", ServerAddress.extract(null));
        equal("https://h.example/a", ServerAddress.withoutLogin("https://h.example/a?token=SECRET#x"));
        equal("https://h.example/", ServerAddress.withoutLogin("https://h.example/#SECRET"));
        yes(ServerAddress.isLoginLink("https://h.example/?a=1&token=x"));
        yes(ServerAddress.isLoginLink("https://h.example/?login=qr#x"));
        no(ServerAddress.isLoginLink("https://h.example/session/1?mytoken=x"));
    }

    private static void origins() throws Exception {
        ServerAddress https = ServerAddress.parse("https://h.example/app/");
        yes(https.isServerHost("H.EXAMPLE"));
        yes(https.isServerHost("h.example."));
        no(https.isServerHost("h.example.evil.example"));
        no(https.isServerHost("sub.h.example"));
        no(https.isServerHost(null));
        yes(https.isServerOrigin("https", "h.example", -1));
        yes(https.isServerOrigin("https", "h.example", 443));
        no(https.isServerOrigin("https", "h.example", 8443));
        no(https.isServerOrigin("http", "h.example", -1));
        ServerAddress http = ServerAddress.parse("http://h.example/");
        yes(http.isServerOrigin("https", "h.example", -1));
        ServerAddress port = ServerAddress.parse("http://h.example:3000/");
        yes(port.isServerOrigin("http", "h.example", 3000));
        no(port.isServerOrigin("https", "h.example", -1));
        yes(ServerAddress.parse("http://[::1]/").isServerHost("::1"));
    }

    private static void links() throws Exception {
        ServerAddress server = ServerAddress.parse("https://h.example/");
        equal(Action.STAY, LinkPolicy.forMainPage(server, "https", "h.example", false, false));
        equal(Action.STAY, LinkPolicy.forMainPage(server, "http", "H.example", false, false));
        equal(Action.BROWSER, LinkPolicy.forMainPage(server, "https", "other.example", false, false));
        equal(Action.STAY, LinkPolicy.forMainPage(server, "https", "login.example", true, false));
        equal(Action.STAY, LinkPolicy.forMainPage(server, "https", "idp.example", false, true));
        equal(Action.STAY, LinkPolicy.forMainPage(server, "blob", null, false, false));
        equal(Action.OTHER_APP, LinkPolicy.forMainPage(server, "mailto", null, false, false));
        equal(Action.OTHER_APP, LinkPolicy.forMainPage(server, "intent", null, false, false));
        for (String scheme : new String[] {null, "", "file", "FILE", "content", "javascript"}) {
            equal(Action.BLOCK, LinkPolicy.forMainPage(server, scheme, null, true, true));
            equal(Action.BLOCK, LinkPolicy.forNewWindow(server, scheme, null, -1));
            equal(Action.BLOCK, LinkPolicy.forFrame(scheme));
        }
        equal(Action.STAY, LinkPolicy.forNewWindow(server, "about", null, -1));
        equal(Action.MAIN_PAGE, LinkPolicy.forNewWindow(server, "https", "h.example", -1));
        equal(Action.BROWSER, LinkPolicy.forNewWindow(server, "http", "h.example", 5173));
        equal(Action.BROWSER, LinkPolicy.forNewWindow(server, "https", "other.example", -1));
        equal(Action.SAVE_FILE, LinkPolicy.forNewWindow(server, "blob", null, -1));
        equal(Action.STAY, LinkPolicy.forFrame("https"));
        equal(Action.STAY, LinkPolicy.forFrame("blob"));
        equal(Action.OTHER_APP, LinkPolicy.forFrame("tel"));
    }

    private static void fileNames() {
        equal("plan.timeline.json", FileNames.safe("plan.timeline.json", "x"));
        equal("_etc_passwd", FileNames.safe("../etc/passwd", "x"));
        equal("a_b", FileNames.safe("a\\b", "x"));
        equal("x", FileNames.safe("..", "x"));
        equal("x", FileNames.safe(null, "x"));
        equal("invoice-gpj.exe", FileNames.safe("invoice-\u202Egpj.exe", "x"));
        String longName = FileNames.safe("a".repeat(300) + ".tar", "x");
        equal(120, longName.length());
        yes(longName.endsWith(".tar"));
        equal("gz", FileNames.extension("a.tar.gz"));
        equal("", FileNames.extension(".profile"));
        equal("", FileNames.extension("README"));
    }

    private static void scannedCodes() {
        yes(ServerAddress.isScannable("https://dsh.example.com/?login=qr#SECRET"));
        yes(ServerAddress.isScannable("http://192.168.1.20:3000/"));
        yes(ServerAddress.isScannable("DSH: https://dsh.example.com/?token=SECRET"));
        no(ServerAddress.isScannable("4006381333931"));
        no(ServerAddress.isScannable("dsh.example.com"));
        no(ServerAddress.isScannable("WIFI:T:WPA;S:home;P:secret;;"));
        no(ServerAddress.isScannable("https://user:pass@dsh.example.com/"));
        no(ServerAddress.isScannable(""));
    }

    private static void qrCodes() throws Exception {
        // The form and error correction level of the codes in DSH Settings.
        String link = "https://dsh.example.com:8443/team/?login=qr#Zk3vQ9_xLr2TtB7mWc-8HsYd1NfPq5JgKu0EaRo4iVw";
        QrDecoder decoder = new QrDecoder();
        for (int rotation : new int[] {0, 90, 180, 270}) {
            equal(link, decoder.decode(picture(BarcodeFormat.QR_CODE, link, rotation, false), 1280, 720, rotation));
        }
        // An inverted code is found on every second frame, a bar code on every fourth.
        equal(link, found(decoder, picture(BarcodeFormat.QR_CODE, link, 0, true), 0, 2));
        for (int rotation : new int[] {0, 90}) {
            equal("https://h.example/", found(decoder,
                    picture(BarcodeFormat.CODE_128, "https://h.example/", rotation, false), rotation, 4));
        }
        byte[] empty = new byte[1280 * 720 * 3 / 2];
        for (int i = 0; i < 4; i++) yes(decoder.decode(empty, 1280, 720, 90) == null);
    }

    private static String found(QrDecoder decoder, byte[] picture, int rotation, int frames) {
        String text = null;
        for (int i = 0; i < frames && text == null; i++) text = decoder.decode(picture, 1280, 720, rotation);
        return String.valueOf(text);
    }

    /** A 1280 × 720 camera frame that shows the code, turned so that `rotation` makes it upright. */
    private static byte[] picture(BarcodeFormat format, String text, int rotation, boolean inverted) throws Exception {
        int width = format == BarcodeFormat.QR_CODE ? 460 : 640;
        BitMatrix code = new MultiFormatWriter().encode(text, format, width, 460,
                format == BarcodeFormat.QR_CODE ? Map.of(EncodeHintType.ERROR_CORRECTION, "M") : Map.of());
        byte[] frame = new byte[1280 * 720 * 3 / 2];
        Random noise = new Random(7);
        for (int y = 0; y < 720; y++) {
            for (int x = 0; x < 1280; x++) {
                int dx = x - 640;
                int dy = y - 360;
                // The upright position of this sensor pixel.
                int ux = rotation == 90 ? -dy : rotation == 180 ? -dx : rotation == 270 ? dy : dx;
                int uy = rotation == 90 ? dx : rotation == 180 ? -dy : rotation == 270 ? -dx : dy;
                int cx = ux + code.getWidth() / 2;
                int cy = uy + code.getHeight() / 2;
                boolean inside = cx >= 0 && cy >= 0 && cx < code.getWidth() && cy < code.getHeight();
                boolean dark = inside && code.get(cx, cy);
                frame[y * 1280 + x] = (byte) ((dark != inverted ? 50 : 200) + noise.nextInt(16));
            }
        }
        return frame;
    }

    private static void expiredCookies() {
        equal(Set.of(), SiteData.expired(null, "h.example", "/", true));
        equal(List.of("a=; Max-Age=0; Path=/; Secure", "a=; Max-Age=0; Path=/; Secure; Domain=h.example",
                        "b=; Max-Age=0; Path=/; Secure", "b=; Max-Age=0; Path=/; Secure; Domain=h.example"),
                List.copyOf(SiteData.expired("a=1; b=x=y", "h.example", "/", true)));
        equal(List.of("a=; Max-Age=0; Path=/", "a=; Max-Age=0; Path=/team", "a=; Max-Age=0; Path=/team/"),
                List.copyOf(SiteData.expired("a=1", "[0:0:0:0:0:0:0:1]", "/team/", false)));
    }

    private static void microphonePrompt() {
        PromptQueue<String> queue = new PromptQueue<>();
        no(queue.isOpen());
        yes(queue.add("first"));
        yes(queue.isOpen());
        // Android rejects a second prompt; the open one answers both requests.
        no(queue.add("second"));
        equal(List.of("first", "second"), queue.close());
        no(queue.isOpen());
        equal(List.of(), queue.close());
        // The page is closed while the prompt is open: the prompt still blocks another one.
        yes(queue.add("third"));
        equal(List.of("third"), queue.drain());
        yes(queue.isOpen());
        no(queue.add("fourth"));
        equal(List.of("fourth"), queue.close());
        yes(queue.add("fifth"));
    }

    private static void accepts(String input, String base, String entered) throws Exception {
        ServerAddress address = ServerAddress.parse(input);
        equal(base, address.base());
        equal(entered, address.entered());
    }

    private static void rejects(String input, Problem problem) {
        try {
            ServerAddress address = ServerAddress.parse(input);
            throw new AssertionError("accepted " + input + " as " + address.entered());
        } catch (InvalidAddressException rejected) {
            if (rejected.problem != problem) throw new AssertionError(input + " gave " + rejected.problem);
            checks++;
        }
    }

    private static void equal(Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError("expected " + expected + " but got " + actual);
        checks++;
    }

    private static void yes(boolean value) {
        equal(true, value);
    }

    private static void no(boolean value) {
        equal(false, value);
    }
}
