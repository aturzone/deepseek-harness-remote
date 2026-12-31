package ir.aturzone.openhub.surface;

import static ir.aturzone.openhub.HostTests.check;
import static ir.aturzone.openhub.HostTests.equal;
import static ir.aturzone.openhub.HostTests.hex;
import static ir.aturzone.openhub.HostTests.refused;
import static ir.aturzone.openhub.HostTests.rest;
import static ir.aturzone.openhub.HostTests.test;
import static ir.aturzone.openhub.HostTests.unhex;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** What headless Blood and the widget host say to each other. */
public final class WidgetCodecTest {
    private WidgetCodecTest() {}

    public static void run(List<String> vectors) {
        for (String line : vectors) {
            String[] words = line.trim().split("\\s+");
            if (!words[0].equals("payload") || !words[1].startsWith("widget_")) continue;
            byte[] payload = unhex(rest(words, 2));
            switch (words[1]) {
                case "widget_show":
                    test("widget show", () -> equal(hex(payload), hex(WidgetCodec.show(true, true, 210, 1f,
                            List.of(dp(320, 150), dp(560, 110))))));
                    break;
                case "widget_measure":
                    test("widget measure", () -> asks(WidgetCodec.asks(payload)));
                    test("damaged widget measure", () -> damaged(payload, WidgetCodec::asks));
                    break;
                case "widget_measured":
                    test("widget measured", () -> equal(hex(payload), hex(WidgetCodec.measured(List.of(
                            new WidgetCodec.Measured(2500, 3, 900, 300), new WidgetCodec.Measured(1100, 2, 800, 200))))));
                    break;
                case "widget_paint":
                    test("widget paint", () -> pictures(WidgetCodec.pictures(payload)));
                    test("damaged widget paint", () -> damaged(payload, WidgetCodec::pictures));
                    break;
                case "widget_list":
                    DisplayListTest.run(payload);
                    break;
                default:
                    throw new AssertionError("no test for " + words[1]);
            }
        }
        test("a place west of UTC and a large text", () -> equal("01" + "58020000" + "80000000" + "01" + "40000000" + "00000400",
                hex(WidgetCodec.show(true, false, -840, 2f, List.of(new WidgetCodec.Size(64, WidgetCodec.LARGEST))))));
        test("sizes that no widget has are refused", () -> {
            refused(() -> new WidgetCodec.Size(0, 1));
            refused(() -> new WidgetCodec.Size(1, WidgetCodec.LARGEST + 1));
            refused(() -> WidgetCodec.show(false, false, 0, 1f, List.of()));
            refused(() -> WidgetCodec.show(false, false, 0, 1f, Collections.nCopies(5, dp(1, 1))));
        });
        test("a run can end without a picture", () -> {
            equal(0, WidgetCodec.pictures(new byte[1]).size());
            equal(0, WidgetCodec.asks(new byte[2]).size());
        });
        test("pictures that break a rule are refused", () -> {
            for (String bad : new String[] {"-", "01", "010000", "0100000000000000", "01000300000000", "01040000000000",
                    "0100000000ff7f", "010000ffffffff", "01000001000000", "02000000000000" + "000000000000", "09"}) {
                refused(() -> WidgetCodec.pictures(unhex(bad)));
            }
        });
        test("asks that break a rule are refused", () -> {
            String rest = "40000000" + "00000000" + "00000000" + "ffffffff";
            equal(1, WidgetCodec.asks(unhex("0100" + "00000000" + rest)).size());
            for (String bad : new String[] {"0101", "ffff", "0100" + "01000000ff" + rest, "0100" + "ffffff7f" + rest,
                    "0100" + "02000000c080" + rest, "0100" + "03000000eda080" + rest, "0100" + "00000000" + "00000000" + rest.substring(8),
                    "0100" + "00000000" + "01000400" + rest.substring(8), "0100" + "00000000" + rest + "00"}) {
                refused(() -> WidgetCodec.asks(unhex(bad)));
            }
        });
    }

    private static WidgetCodec.Size dp(int width, int height) {
        return new WidgetCodec.Size(width * WidgetCodec.UNIT, height * WidgetCodec.UNIT);
    }

    private static void asks(List<WidgetCodec.Ask> asks) {
        equal(2, asks.size());
        WidgetCodec.Ask first = asks.get(0);
        equal("fonts/A.ttf", first.font);
        equal(15 * 64, first.size);
        equal("سلام", first.text);
        equal("…", first.tail);
        equal(40L * 64, first.room);
        WidgetCodec.Ask second = asks.get(1);
        equal("", second.font);
        equal(14 * 64, second.size);
        equal("ls", second.text);
        equal("", second.tail);
        equal(WidgetCodec.ANY_ROOM, second.room);
    }

    private static void pictures(List<WidgetCodec.Picture> pictures) {
        equal(2, pictures.size());
        equal(0, pictures.get(0).place);
        equal(WidgetCodec.Shown.IN_LIGHT, pictures.get(0).shown);
        equal(1, pictures.get(1).place);
        equal(WidgetCodec.Shown.IN_DARK, pictures.get(1).shown);
        check(Arrays.equals(pictures.get(0).list, pictures.get(1).list));
        equal(6400, DisplayList.decode(pictures.get(0).list).width);
    }

    /** Every beginning is refused. Every change of one byte is read or refused, and nothing else happens. */
    static void damaged(byte[] whole, Consumer<byte[]> decode) throws Exception {
        for (int size = 0; size < whole.length; size++) {
            byte[] part = Arrays.copyOf(whole, size);
            refused(() -> decode.accept(part));
        }
        refused(() -> decode.accept(Arrays.copyOf(whole, whole.length + 1)));
        List<String> wrong = new ArrayList<>();
        byte[] changed = whole.clone();
        for (int at = 0; at < whole.length; at++) {
            for (int value = 0; value < 256; value++) {
                changed[at] = (byte) value;
                try {
                    decode.accept(changed);
                } catch (IllegalArgumentException expected) {
                    // Refused.
                } catch (RuntimeException | OutOfMemoryError e) {
                    wrong.add(at + "=" + value + ": " + e);
                }
            }
            changed[at] = whole[at];
        }
        equal(List.of(), wrong);
    }
}
