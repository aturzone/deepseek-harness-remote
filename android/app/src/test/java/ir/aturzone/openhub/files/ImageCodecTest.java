package ir.aturzone.openhub.files;

import static ir.aturzone.openhub.HostTests.check;
import static ir.aturzone.openhub.HostTests.equal;
import static ir.aturzone.openhub.HostTests.hex;
import static ir.aturzone.openhub.HostTests.refused;
import static ir.aturzone.openhub.HostTests.test;
import static ir.aturzone.openhub.HostTests.unhex;

import ir.aturzone.openhub.bridge.Failures;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Requests;
import ir.aturzone.openhub.bridge.Router;
import java.util.ArrayList;
import java.util.List;

/** What Blood and the picture decoder say to each other, and the limits. The decoder itself exists only on a phone. */
public final class ImageCodecTest {
    /** The same bytes are in core/test/bridge_tests.blood. */
    private static final String ASK = "03000000" + "00080000" + "00000c00";
    private static final String DECODED = "0200000001000000" + "ff000080" + "0000ffff";

    private ImageCodecTest() {}

    public static void run() {
        test("picture ask", () -> {
            ImageCodec.Ask ask = ImageCodec.ask(unhex(ASK));
            equal(3, ask.size);
            equal(2048, ask.side);
            equal(786432, ask.pixels);
        });
        test("a damaged picture ask is refused", () -> {
            refused(() -> ImageCodec.ask(new byte[11]));
            refused(() -> ImageCodec.ask(new byte[12]));
            refused(() -> ImageCodec.ask(unhex("010080000100000001000000")));
            refused(() -> ImageCodec.ask(unhex("01000000ffffffff01000000")));
        });
        test("half red and blue as RGBA", () -> equal(DECODED, hex(ImageCodec.decoded(2, 1, new int[] {0x80FF0000, 0xFF0000FF}))));
        test("only PNG, JPEG, WebP and GIF are read, whatever they are called", () -> {
            check(ImageCodec.known(unhex("89504e470d0a1a0a00")));
            check(ImageCodec.known(unhex("ffd8ffe0")));
            check(!ImageCodec.known(unhex("89504e470d0a1a")));
            check(!ImageCodec.known(new byte[0]));
            check(ImageCodec.known("GIF89a....".getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
            check(!ImageCodec.known("<svg xmlns=".getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
            check(ImageCodec.known("RIFF....WEBP".getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
            check(!ImageCodec.known("RIFF....WAVE".getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
            check(!ImageCodec.known("RIFF....WEB".getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
        });
        test("a picture keeps its shape within the limits and never grows", () -> {
            int pixels = 786432;
            equal("20x10", size(20, 10, 2048, pixels));
            equal("2048x204", size(20000, 2000, 2048, pixels));
            equal("1x2048", size(1, 30000, 2048, pixels));
            equal("3x3", size(1000, 1000, 2048, 9));
            equal("5x1", size(1000, 2, 2048, 5));
            for (int[] each : new int[][] {{4000, 3000}, {1080, 2400}, {6000, 6000}, {3000, 13}, {1024, 768}}) {
                int[] fit = ImageCodec.fit(each[0], each[1], 2048, pixels);
                check(fit[0] <= 2048 && fit[1] <= 2048 && fit[0] * fit[1] <= pixels);
                check(8 + fit[0] * fit[1] * 4 <= Message.MAX_BODY);
                check(Math.abs((double) each[0] / each[1] * fit[1] / fit[0] - 1) < 0.1);
            }
        });
        test("a picture that claims too many pixels is not decoded", () -> {
            check(ImageCodec.fit(8000, 5000, 2048, 786432) != null);
            check(ImageCodec.fit(8001, 5000, 2048, 786432) == null);
            check(ImageCodec.fit(Integer.MAX_VALUE, Integer.MAX_VALUE, 2048, 786432) == null);
            check(ImageCodec.fit(0, 5, 2048, 786432) == null);
        });
        test("parts are put together in order, over several messages", () -> {
            Rig rig = new Rig(5);
            rig.part(1, 2);
            equal(0, rig.whole.size());
            rig.part(3, 4, 5);
            equal("0102030405", hex(rig.whole.get(0)));
            // One that comes after the end is of no use to anybody.
            rig.part(6);
            equal(1, rig.whole.size());
            equal(0, rig.replies.size());
        });
        test("a part that is too long, empty or damaged ends the request", () -> {
            Rig rig = new Rig(2);
            rig.part(1, 2, 3);
            equal(Failures.BAD_REQUEST, rig.failure());
            rig.part(1, 2);
            equal(0, rig.whole.size());
            Rig empty = new Rig(2);
            empty.part();
            equal(Failures.BAD_REQUEST, empty.failure());
            Rig damaged = new Rig(Message.MAX_BODY);
            List<byte[]> frames = new Message(Ops.FILE_PART, 7, new byte[300000]).encode();
            damaged.router.receive(frames.get(0));
            damaged.router.receive(new byte[3]);
            equal(0, damaged.replies.size());
            damaged.router.receive(frames.get(1));
            equal(Failures.BAD_REQUEST, damaged.failure());
        });
        test("a cancelled picture ends once", () -> {
            Rig rig = new Rig(2);
            rig.router.receive(new Message(Ops.SYSTEM_CANCEL, 7, new byte[0]).encode().get(0));
            equal(Failures.CANCELLED, rig.failure());
            rig.part(1, 2);
            equal(1, rig.replies.size());
        });
    }

    private static String size(int width, int height, int side, int pixels) {
        int[] fit = ImageCodec.fit(width, height, side, pixels);
        return fit[0] + "x" + fit[1];
    }

    /** One open request with the id 7 that waits for its parts. */
    private static final class Rig {
        final List<Message> replies = new ArrayList<>();
        final List<byte[]> whole = new ArrayList<>();
        final Router router = new Router(replies::add, event -> {});

        Rig(int size) {
            router.serve((Message message, Requests.Request request) -> {
                Parts.collect(request, size, whole::add);
                return true;
            });
            router.receive(new Message(Ops.FILE_DECODE, 7, new byte[0]).encode().get(0));
        }

        void part(int... bytes) {
            byte[] payload = new byte[bytes.length];
            for (int i = 0; i < bytes.length; i++) payload[i] = (byte) bytes[i];
            router.receive(new Message(Ops.FILE_PART, 7, payload).encode().get(0));
        }

        int failure() {
            equal(1, replies.size());
            equal(Ops.SYSTEM_FAIL, replies.get(0).op);
            return replies.get(0).payload[0];
        }
    }
}
