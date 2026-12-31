package ir.aturzone.openhub.store;

import static ir.aturzone.openhub.HostTests.check;
import static ir.aturzone.openhub.HostTests.equal;
import static ir.aturzone.openhub.HostTests.hex;
import static ir.aturzone.openhub.HostTests.refused;
import static ir.aturzone.openhub.HostTests.rest;
import static ir.aturzone.openhub.HostTests.test;
import static ir.aturzone.openhub.HostTests.unhex;

import ir.aturzone.openhub.bridge.Message;
import java.util.Arrays;
import java.util.List;

/** The payloads of the DB ops. Db.java itself needs Android's SQLite and is not covered here. */
public final class DbCodecTest {
    private DbCodecTest() {}

    public static void run(List<String> vectors) {
        for (String line : vectors) {
            String[] words = line.trim().split("\\s+");
            // The other families have their own tests, which also fail for a vector they do not know.
            boolean mine = words[0].equals("payload") && !words[1].startsWith("net_") && !words[1].startsWith("vault_")
                    && !words[1].startsWith("file_") && !words[1].startsWith("camera_")
                    && !words[1].startsWith("widget_");
            if (mine) test("payload " + words[1], () -> payload(words[1], rest(words, 2)));
        }
        test("damaged statements are refused", () -> {
            // Too short, a byte too many, a length past the end, a negative length, an unknown tag, bad UTF-8.
            for (String bytes : new String[] {
                "-", "0000000000", "00000000000000", "0500000041", "ffffffff0000", "00000000010009", "01000000ff0000",
            }) refused(() -> DbCodec.statement(unhex(bytes)));
            refused(() -> DbCodec.statements(unhex("0100")));
            refused(() -> DbCodec.statements(unhex("000000")));
        });
        test("changes", () -> equal("0201000000000000", hex(DbCodec.changes(258))));
        test("no rows", () -> equal("030000000000", hex(new DbCodec.Rows(3).encode())));
        test("rows over the limit of a body", () -> {
            DbCodec.Rows rows = new DbCodec.Rows(1);
            // Six bytes of header, then a tag and a length.
            rows.add(new byte[Message.MAX_BODY - 11]);
            equal(Message.MAX_BODY, rows.encode().length);
            try {
                rows.add(null);
            } catch (DbCodec.TooLarge expected) {
                return;
            }
            throw new AssertionError("accepted");
        });
    }

    private static void payload(String name, String bytes) {
        switch (name) {
            case "statements":
                List<DbCodec.Statement> list = DbCodec.statements(unhex(bytes));
                equal(2, list.size());
                equal("A?", list.get(0).sql);
                check(Arrays.equals(new Object[] {null, -2L}, list.get(0).args));
                equal("\u00e9", list.get(1).sql);
                equal("\u0634", list.get(1).args[0]);
                equal("00ff", hex((byte[]) list.get(1).args[1]));
                break;
            case "rows":
                DbCodec.Rows rows = new DbCodec.Rows(2);
                rows.add(1L);
                rows.add("a");
                rows.add(null);
                rows.add(new byte[0]);
                equal(bytes, hex(rows.encode()));
                break;
            default:
                throw new AssertionError("no test for this vector");
        }
    }
}
