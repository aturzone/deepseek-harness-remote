package ir.aturzone.openhub.files;

import static ir.aturzone.openhub.HostTests.check;
import static ir.aturzone.openhub.HostTests.equal;
import static ir.aturzone.openhub.HostTests.hex;
import static ir.aturzone.openhub.HostTests.refused;
import static ir.aturzone.openhub.HostTests.rest;
import static ir.aturzone.openhub.HostTests.test;
import static ir.aturzone.openhub.HostTests.unhex;

import java.io.ByteArrayInputStream;
import java.util.List;

/** What Blood and the document chooser say to each other. The chooser itself exists only on a phone. */
public final class PickCodecTest {
    private PickCodecTest() {}

    public static void run(List<String> vectors) {
        for (String line : vectors) {
            String[] words = line.trim().split("\\s+");
            if (!words[0].equals("payload") || !words[1].startsWith("file_")) continue;
            byte[] payload = unhex(rest(words, 2));
            if (words[1].equals("file_pick")) {
                test("file pick", () -> equal(2900000, PickCodec.most(payload)));
            } else if (words[1].equals("file_picked")) {
                test("file picked", () -> equal(hex(payload), hex(PickCodec.picked("a é.png", "image/png", new byte[] {1, 2}))));
            } else {
                throw new AssertionError("no test for " + words[1]);
            }
        }
        test("a damaged size is refused", () -> {
            refused(() -> PickCodec.most(new byte[3]));
            refused(() -> PickCodec.most(new byte[] {-1, -1, -1, -1}));
        });
        test("a file is read up to its limit and not one byte more", () -> {
            byte[] file = new byte[40000];
            file[39999] = 7;
            equal(hex(file), hex(PickCodec.read(new ByteArrayInputStream(file), 40000)));
            check(PickCodec.read(new ByteArrayInputStream(file), 39999) == null);
            equal(0, PickCodec.read(new ByteArrayInputStream(new byte[0]), 0).length);
            check(PickCodec.read(new ByteArrayInputStream(new byte[1]), 0) == null);
        });
    }
}
