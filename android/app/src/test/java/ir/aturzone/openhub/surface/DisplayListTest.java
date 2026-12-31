package ir.aturzone.openhub.surface;

import static ir.aturzone.openhub.HostTests.check;
import static ir.aturzone.openhub.HostTests.equal;
import static ir.aturzone.openhub.HostTests.hex;
import static ir.aturzone.openhub.HostTests.refused;
import static ir.aturzone.openhub.HostTests.test;
import static ir.aturzone.openhub.HostTests.unhex;

import java.util.List;

/** The pictures of a widget. How they look can be seen only on a phone. */
public final class DisplayListTest {
    /** Version 1, 1x1 dp, no font. */
    private static final String HEAD = "0100" + "40000000" + "40000000" + "00";
    private static final String POINT = "0000000000000000";

    private DisplayListTest() {}

    /** {@code vector} is widget_list of the shared vectors. */
    static void run(byte[] vector) {
        test("display list", () -> list(DisplayList.decode(vector)));
        test("damaged display list", () -> WidgetCodecTest.damaged(vector, DisplayList::decode));
        test("the smallest list is an empty picture", () -> {
            DisplayList list = DisplayList.decode(unhex(HEAD + "0000" + "00"));
            check(list.ops.isEmpty() && list.hits.isEmpty());
        });
        test("a list is read up to its limits and not further", () -> {
            String fill = "01" + "00000000" + "0100" + "01" + POINT;
            String hit = "0000000000000000" + "4000000040000000" + "00000000" + "00000000";
            accepted("0002" + fill.repeat(512) + "00");
            rejected("0102" + fill.repeat(513) + "00");
            accepted("0100" + "01" + "00000000" + "0004" + "01" + POINT + "04".repeat(1023) + "00");
            rejected("0100" + "01" + "00000000" + "0104" + "01" + POINT + "04".repeat(1024) + "00");
            accepted("0000" + "10" + hit.repeat(16));
            rejected("0000" + "11" + hit.repeat(17));
            String label = "4000000040000000" + "00080000" + "61".repeat(2048) + "00000000";
            accepted("0000" + "01" + POINT + label);
            rejected("0000" + "01" + POINT + label.replace("00080000", "01080000") + "61");
            String sizes = "0100" + "40000000" + "40000000";
            equal(0, DisplayList.decode(unhex(sizes + "08" + "00000000".repeat(8) + "000000")).ops.size());
            refused(() -> DisplayList.decode(unhex(sizes + "09" + "00000000".repeat(9) + "000000")));
            equal(WidgetCodec.LARGEST, DisplayList.decode(unhex("0100" + "00000400" + "40000000" + "00000000")).width);
            refused(() -> DisplayList.decode(unhex("0100" + "01000400" + "40000000" + "00000000")));
            refused(() -> DisplayList.decode(unhex("0100" + "00000000" + "40000000" + "00000000")));
            refused(() -> DisplayList.decode(unhex("0200" + "40000000" + "40000000" + "00000000")));
        });
        test("shapes and texts that break a rule are refused", () -> {
            rejected("0100" + "01" + "00000000" + "0000" + "00"); // No verb.
            rejected("0100" + "01" + "00000000" + "0100" + "02" + POINT + "00"); // Starts with a line.
            rejected("0100" + "01" + "00000000" + "0200" + "01" + POINT + "05" + "00"); // Unknown verb.
            rejected("0100" + "02" + "00000000" + "00000000" + "0100" + "01" + POINT + "00"); // A line without width.
            rejected("0100" + "03" + "00" + "40000000" + "00000000" + POINT + "00000000" + "00"); // Font 0 of none.
            rejected("0100" + "04" + "00"); // Unknown op.
        });
        test("a place outside the picture is refused", () -> {
            String texts = "00000000" + "00000000";
            accepted("0000" + "01" + "3f0000003f000000" + "0100000001000000" + texts);
            rejected("0000" + "01" + "3f0000003f000000" + "0200000001000000" + texts);
            rejected("0000" + "01" + "3f0000003f000000" + "0100000002000000" + texts);
            rejected("0000" + "01" + "ffffffff00000000" + "0100000001000000" + texts);
            rejected("0000" + "01" + "ffffff7f00000000" + "0100000001000000" + texts);
            rejected("0000" + "01" + "0000008000000000" + "0100000001000000" + texts);
            rejected("0000" + "01" + "0000000000000000" + "0000000001000000" + texts);
        });
    }

    private static void accepted(String rest) {
        DisplayList.decode(unhex(HEAD + rest));
    }

    private static void rejected(String rest) throws Exception {
        refused(() -> DisplayList.decode(unhex(HEAD + rest)));
    }

    private static void list(DisplayList list) {
        equal(100 * 64, list.width);
        equal(50 * 64, list.height);
        equal(3, list.ops.size());
        DisplayList.Op fill = list.ops.get(0);
        equal(0xFF161616, fill.argb);
        equal(0, fill.stroke);
        check(fill.text == null);
        equal("01020304", hex(fill.shape.verbs));
        equal(List.of(0, 0, 6400, 0, 6400, 10, 20, 30, -40, 3200), points(fill.shape));
        DisplayList.Op line = list.ops.get(1);
        equal(0x802E2E2E, line.argb);
        equal(64, line.stroke);
        equal("0102", hex(line.shape.verbs));
        equal(List.of(0, 64, 6400, 64), points(line.shape));
        DisplayList.Op text = list.ops.get(2);
        check(text.shape == null);
        equal("fonts/A.ttf", text.font);
        equal(15 * 64, text.size);
        equal(0xFFFAFAFA, text.argb);
        equal(128, text.x);
        equal(-64, text.baseline);
        equal("ش", text.text);
        equal(1, list.hits.size());
        DisplayList.Hit hit = list.hits.get(0);
        equal(List.of(0, 0, 6400, 3200), List.of(hit.x, hit.y, hit.width, hit.height));
        equal("Open", hit.label);
        equal("openhub://open", hit.target);
    }

    private static List<Integer> points(DisplayList.Shape shape) {
        List<Integer> points = new java.util.ArrayList<>();
        for (int point : shape.points) points.add(point);
        return points;
    }
}
