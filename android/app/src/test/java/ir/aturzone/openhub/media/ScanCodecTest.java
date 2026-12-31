package ir.aturzone.openhub.media;

import static ir.aturzone.openhub.HostTests.check;
import static ir.aturzone.openhub.HostTests.equal;
import static ir.aturzone.openhub.HostTests.hex;
import static ir.aturzone.openhub.HostTests.refused;
import static ir.aturzone.openhub.HostTests.rest;
import static ir.aturzone.openhub.HostTests.test;
import static ir.aturzone.openhub.HostTests.unhex;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;

/** What goes between Blood and the camera, and the arithmetic of the preview. */
public final class ScanCodecTest {
    private ScanCodecTest() {}

    public static void run(List<String> vectors) {
        int found = 0;
        for (String line : vectors) {
            String[] words = line.trim().split("\\s+");
            if (!words[0].equals("payload") || !words[1].startsWith("camera_")) continue;
            found++;
            String bytes = rest(words, 2);
            test("vector " + words[1], () -> {
                if (words[1].equals("camera_place")) {
                    equal("[192, 1600, 5904, 5640, 320]", Arrays.toString(ScanCodec.place(unhex(bytes))));
                } else {
                    equal(bytes, hex(ScanCodec.text("http://10.0.0.2 é")));
                }
            });
        }
        int count = found;
        test("both vectors of the camera are there", () -> equal(2, count));
        test("a flag and a place are taken only as they must be", () -> {
            check(ScanCodec.flag(new byte[] {1}) && !ScanCodec.flag(new byte[] {0}));
            for (String bad : new String[] {"-", "02", "ff", "0101"}) refused(() -> ScanCodec.flag(unhex(bad)));
            refused(() -> ScanCodec.place(new byte[19]));
            refused(() -> ScanCodec.place(new byte[21]));
            byte[] huge = new byte[20];
            huge[3] = (byte) 0x80;
            refused(() -> ScanCodec.place(huge));
            huge[3] = 1;
            refused(() -> ScanCodec.place(huge));
        });
        test("a text that is too long goes as no text", () -> {
            equal(ScanCodec.MOST_TEXT, ScanCodec.text("a".repeat(ScanCodec.MOST_TEXT)).length);
            equal(0, ScanCodec.text("a".repeat(ScanCodec.MOST_TEXT + 1)).length);
            equal(0, ScanCodec.text("é".repeat(ScanCodec.MOST_TEXT - 1)).length);
            equal(0, ScanCodec.text("").length);
        });
        test("the picture fills the place upright, whichever way the phone is held", () -> {
            // A camera of 1280 x 960 whose picture is turned by 90 degrees, as in almost every phone.
            PreviewFit upright = new PreviewFit(900, 900, 1280, 960, 90, 0);
            equal(0, upright.degrees);
            // 960 wide and 1280 high, shrunk to a width of 900.
            near(1, upright.scaleX);
            near(1200 / 900.0, upright.scaleY);
            // The whole short side and three quarters of the long one, with a little more.
            part(upright, 1280 * 0.85, 960);
            PreviewFit left = new PreviewFit(1200, 600, 1280, 960, 90, 90);
            equal(270, left.degrees);
            // On its side the long side of the picture lies along the width of 1200.
            near(900 / 1200.0, left.scaleX);
            near(1200 / 600.0, left.scaleY);
            part(left, 1280, 960 * (600 / 900.0 + 0.1));
            equal(90, new PreviewFit(1200, 600, 1280, 960, 90, 270).degrees);
            equal(180, new PreviewFit(900, 900, 1280, 960, 90, 180).degrees);
            // A tablet whose camera lies as its screen does.
            PreviewFit flat = new PreviewFit(800, 600, 1280, 960, 0, 0);
            near(1, flat.scaleX);
            near(1, flat.scaleY);
            part(flat, 1280, 960);
        });
        test("the size nearest to a megapixel is taken, and none that is too large", () -> {
            equal(1, PreviewFit.best(new int[][] {{4000, 3000}, {1280, 960}, {640, 480}}));
            equal(0, PreviewFit.best(new int[][] {{1280, 720}, {1920, 1080}, {640, 480}}));
            equal(-1, PreviewFit.best(new int[][] {{4000, 3000}}));
            equal(-1, PreviewFit.best(new int[0][]));
        });
        test("a part of a picture is copied without the gaps of its rows", () -> {
            // 4 x 3 with rows of 6 bytes, the last one without its gap.
            byte[] bytes = new byte[16];
            for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) i;
            Luma luma = new Luma();
            byte[] part = luma.copy(ByteBuffer.wrap(bytes), 6, 1, 1, 1, 2, 2);
            equal("[7, 8, 13, 14]", Arrays.toString(part));
            equal("[0, 2, 6, 8]", Arrays.toString(Arrays.copyOf(luma.copy(ByteBuffer.wrap(bytes), 6, 2, 0, 0, 2, 2), 4)));
            equal(true, luma.copy(ByteBuffer.wrap(bytes), 6, 1, 1, 1, 4, 2) == null);
            equal(true, luma.copy(ByteBuffer.wrap(bytes), 6, 1, -1, 0, 2, 2) == null);
            equal(true, luma.copy(ByteBuffer.wrap(bytes), 6, 1, 0, 0, 0, 2) == null);
        });
    }

    private static void near(double wanted, double found) {
        if (Math.abs(wanted - found) > 0.001) throw new AssertionError("expected " + wanted + ", found " + found);
    }

    /** Even numbers, in the middle, and inside the picture. */
    private static void part(PreviewFit fit, double width, double height) {
        check(Math.abs(fit.seen[2] - width) <= 2 && Math.abs(fit.seen[3] - height) <= 2);
        for (int each : fit.seen) check(each % 2 == 0 && each >= 0);
        check(fit.seen[0] + fit.seen[2] <= 1280 && fit.seen[1] + fit.seen[3] <= 960);
        check(Math.abs(2 * fit.seen[0] + fit.seen[2] - 1280) <= 2 && Math.abs(2 * fit.seen[1] + fit.seen[3] - 960) <= 2);
    }
}
