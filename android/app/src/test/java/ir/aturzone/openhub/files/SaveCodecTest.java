package ir.aturzone.openhub.files;

import static ir.aturzone.openhub.HostTests.equal;
import static ir.aturzone.openhub.HostTests.refused;
import static ir.aturzone.openhub.HostTests.test;
import static ir.aturzone.openhub.HostTests.unhex;

/** What Blood says about a file to save. The chooser itself exists only on a phone. */
public final class SaveCodecTest {
    /** The same bytes are in core/test/bridge_tests.blood. */
    private static final String ASK = "09000000" + "05000000" + "61c3a92e6a" + "03000000" + "612f62";

    private SaveCodecTest() {}

    public static void run() {
        test("save ask", () -> {
            SaveCodec ask = SaveCodec.ask(unhex(ASK));
            equal(9, ask.size);
            equal("aé.j", ask.name);
            equal("a/b", ask.type);
        });
        test("a damaged save ask is refused", () -> {
            for (int cut = 0; cut < ASK.length(); cut += 2) {
                byte[] part = unhex(ASK.substring(0, cut).isEmpty() ? "-" : ASK.substring(0, cut));
                refused(() -> SaveCodec.ask(part));
            }
            refused(() -> SaveCodec.ask(unhex(ASK + "00")));
            refused(() -> SaveCodec.ask(unhex("00000000" + ASK.substring(8))));
            refused(() -> SaveCodec.ask(unhex("01000001" + ASK.substring(8))));
        });
    }
}
