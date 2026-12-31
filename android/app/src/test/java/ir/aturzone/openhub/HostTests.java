package ir.aturzone.openhub;

import ir.aturzone.openhub.bridge.BridgeTest;
import ir.aturzone.openhub.bridge.LinkCodecTest;
import ir.aturzone.openhub.files.ImageCodecTest;
import ir.aturzone.openhub.files.PickCodecTest;
import ir.aturzone.openhub.files.SaveCodecTest;
import ir.aturzone.openhub.media.QrReaderTest;
import ir.aturzone.openhub.media.ScanCodecTest;
import ir.aturzone.openhub.net.NetTest;
import ir.aturzone.openhub.store.DbCodecTest;
import ir.aturzone.openhub.surface.FitTest;
import ir.aturzone.openhub.surface.WidgetCodecTest;
import ir.aturzone.openhub.vault.VaultCodecTest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Runs every host test without a test library (D-28). Arguments: fixtures/bridge/vectors.txt and
 * fixtures/qr/codes.txt. The exit code is 1 when a test fails.
 */
public final class HostTests {
    /** A test that may throw anything. */
    public interface Body {
        void run() throws Exception;
    }

    private static int passed;
    private static int failed;

    private HostTests() {}

    public static void main(String[] args) throws Exception {
        List<String> vectors = Files.readAllLines(Path.of(args[0]));
        BridgeTest.run(vectors);
        DbCodecTest.run(vectors);
        NetTest.run(vectors);
        VaultCodecTest.run(vectors);
        PickCodecTest.run(vectors);
        ImageCodecTest.run();
        SaveCodecTest.run();
        LinkCodecTest.run();
        ScanCodecTest.run(vectors);
        WidgetCodecTest.run(vectors);
        FitTest.run();
        QrReaderTest.run(Path.of(args[1]));
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0 || passed == 0) System.exit(1);
    }

    public static void test(String name, Body body) {
        try {
            body.run();
            passed++;
        } catch (Exception | AssertionError problem) {
            failed++;
            System.out.println("FAILED: " + name);
            problem.printStackTrace(System.out);
        }
    }

    public static void check(boolean condition) {
        if (!condition) throw new AssertionError("check failed");
    }

    public static void equal(Object expected, Object found) {
        if (!expected.equals(found)) throw new AssertionError("expected " + expected + ", found " + found);
    }

    public static void refused(Body body) throws Exception {
        try {
            body.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("accepted");
    }

    /** Hex digits, or "-" for no bytes. */
    public static byte[] unhex(String text) {
        if (text.equals("-")) return new byte[0];
        byte[] bytes = new byte[text.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(text.substring(2 * i, 2 * i + 2), 16);
        }
        return bytes;
    }

    public static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder();
        for (byte b : bytes) text.append(String.format("%02x", b));
        return text.length() == 0 ? "-" : text.toString();
    }

    /** The words of a vector from {@code from} on, as one. */
    public static String rest(String[] words, int from) {
        return String.join("", List.of(words).subList(from, words.length));
    }
}
