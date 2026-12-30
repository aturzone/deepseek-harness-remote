package ir.aturzone.openhub.store;

import ir.aturzone.openhub.bridge.Message;
import java.io.ByteArrayOutputStream;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Payloads of the DB ops (ARCHITECTURE §5.2), equal to core/port/db.blood. Values are null, Long,
 * String or byte[]. It has no Android class, so host tests cover it.
 */
final class DbCodec {
    private static final int NULL = 0;
    private static final int INT = 1;
    private static final int TEXT = 2;
    private static final int BLOB = 3;

    static final class Statement {
        final String sql;
        final Object[] args;

        Statement(String sql, Object[] args) {
            this.sql = sql;
            this.args = args;
        }
    }

    /** The result does not fit in one body. */
    static final class TooLarge extends RuntimeException {}

    private DbCodec() {}

    /** Throws IllegalArgumentException for a payload that is not exactly one statement. */
    static Statement statement(byte[] payload) {
        ByteBuffer in = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
        try {
            Statement statement = readStatement(in);
            readEnd(in);
            return statement;
        } catch (BufferUnderflowException short_) {
            throw new IllegalArgumentException("short payload");
        }
    }

    /** Throws IllegalArgumentException for a payload that is not exactly one list of statements. */
    static List<Statement> statements(byte[] payload) {
        ByteBuffer in = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
        try {
            int count = Short.toUnsignedInt(in.getShort());
            List<Statement> statements = new ArrayList<>();
            for (int i = 0; i < count; i++) statements.add(readStatement(in));
            readEnd(in);
            return statements;
        } catch (BufferUnderflowException short_) {
            throw new IllegalArgumentException("short payload");
        }
    }

    static byte[] changes(long count) {
        return ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(count).array();
    }

    private static Statement readStatement(ByteBuffer in) {
        String sql = readText(in);
        Object[] args = new Object[Short.toUnsignedInt(in.getShort())];
        for (int i = 0; i < args.length; i++) args[i] = readValue(in);
        return new Statement(sql, args);
    }

    private static Object readValue(ByteBuffer in) {
        switch (in.get()) {
            case NULL: return null;
            case INT: return in.getLong();
            case TEXT: return readText(in);
            case BLOB: return readBytes(in);
            default: throw new IllegalArgumentException("value tag");
        }
    }

    private static String readText(ByteBuffer in) {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(readBytes(in))).toString();
        } catch (CharacterCodingException malformed) {
            throw new IllegalArgumentException("text");
        }
    }

    private static byte[] readBytes(ByteBuffer in) {
        int length = in.getInt();
        if (length < 0 || length > in.remaining()) throw new IllegalArgumentException("length");
        byte[] bytes = new byte[length];
        in.get(bytes);
        return bytes;
    }

    private static void readEnd(ByteBuffer in) {
        if (in.hasRemaining()) throw new IllegalArgumentException("long payload");
    }

    /** Writes a result: columns u16, rows u32, then the values row by row. */
    static final class Rows {
        private static final int HEADER = 6;
        private final int columns;
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private long values;

        Rows(int columns) {
            this.columns = columns;
            out.write(new byte[HEADER], 0, HEADER);
        }

        void add(Object value) {
            if (value == null) {
                write(NULL, 0, 0, new byte[0]);
            } else if (value instanceof Long) {
                write(INT, (Long) value, 8, new byte[0]);
            } else if (value instanceof String) {
                byte[] text = ((String) value).getBytes(StandardCharsets.UTF_8);
                write(TEXT, text.length, 4, text);
            } else {
                byte[] blob = (byte[]) value;
                write(BLOB, blob.length, 4, blob);
            }
            values++;
        }

        byte[] encode() {
            byte[] bytes = out.toByteArray();
            long rows = columns == 0 ? 0 : values / columns;
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putShort((short) columns).putInt((int) rows);
            return bytes;
        }

        private void write(int tag, long number, int width, byte[] bytes) {
            if (bytes.length > Message.MAX_BODY - out.size() - width - 1) throw new TooLarge();
            out.write(tag);
            for (int i = 0; i < width; i++) out.write((int) (number >> (8 * i)));
            out.write(bytes, 0, bytes.length);
        }
    }
}
