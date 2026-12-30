package ir.aturzone.openhub.store;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteBlobTooBigException;
import android.database.sqlite.SQLiteCantOpenDatabaseException;
import android.database.sqlite.SQLiteConstraintException;
import android.database.sqlite.SQLiteCursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteDatabaseCorruptException;
import android.database.sqlite.SQLiteFullException;
import android.database.sqlite.SQLiteProgram;
import android.database.sqlite.SQLiteStatement;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import ir.aturzone.openhub.bridge.Failures;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Requests;
import ir.aturzone.openhub.bridge.Router;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Executes the statements that Blood sends, all on the one thread {@code db}. Neither the thread nor the
 * file exists before the first request. SQL, schema and versions belong to Blood (AGENTS I-4). Nothing
 * is logged here, because an exception can quote a statement.
 */
public final class Db implements Router.Worker {
    private static final String FILE = "openhub.db";
    private static Db instance;

    private final Context context;
    private final ExecutorService thread = Executors.newSingleThreadExecutor(work -> new Thread(work, "db"));
    /** Used by the db thread only, like everything below. */
    private SQLiteDatabase database;

    /** One per process, so that the file has one writer. */
    public static synchronized Db get(Context context) {
        if (instance == null) instance = new Db(context.getApplicationContext());
        return instance;
    }

    private Db(Context context) {
        this.context = context;
    }

    @Override public boolean start(Message message, Requests.Request request) {
        switch (message.op) {
            case Ops.DB_EXEC:
            case Ops.DB_QUERY:
            case Ops.DB_TX:
            case Ops.DB_MIGRATE:
            case Ops.DB_DISCARD:
                thread.execute(() -> run(message, request));
                return true;
            default:
                return false;
        }
    }

    private void run(Message message, Requests.Request request) {
        int code;
        try {
            stopIfCancelled(request);
            request.done(answer(message, request));
            return;
        } catch (OperationCanceledException e) {
            code = Failures.CANCELLED;
        } catch (IllegalArgumentException e) {
            code = Failures.BAD_REQUEST;
        } catch (DbCodec.TooLarge | SQLiteBlobTooBigException e) {
            code = Failures.TOO_LARGE;
        } catch (SQLiteCantOpenDatabaseException | IOException e) {
            code = Failures.UNAVAILABLE;
        } catch (SQLiteDatabaseCorruptException e) {
            code = Failures.CORRUPT;
        } catch (SQLiteFullException e) {
            code = Failures.FULL;
        } catch (SQLiteConstraintException e) {
            code = Failures.CONSTRAINT;
        } catch (RuntimeException e) {
            code = Failures.INTERNAL;
        }
        request.fail(code);
    }

    private byte[] answer(Message message, Requests.Request request) throws IOException {
        if (message.op == Ops.DB_QUERY) return query(DbCodec.statement(message.payload), request);
        if (message.op == Ops.DB_DISCARD) return discard();
        long changes;
        if (message.op == Ops.DB_EXEC) {
            DbCodec.Statement statement = DbCodec.statement(message.payload);
            changes = execute(open(), statement);
        } else {
            List<DbCodec.Statement> statements = DbCodec.statements(message.payload);
            changes = message.op == Ops.DB_TX
                    ? transaction(open(), statements, request) : migrate(statements, request);
        }
        return DbCodec.changes(changes);
    }

    /** Keeps the damaged file and its write-ahead sidecars under a new name; the next open starts fresh. */
    private byte[] discard() throws IOException {
        close();
        File file = file();
        File wal = new File(file.getPath() + "-wal");
        File shm = new File(file.getPath() + "-shm");
        if (!file.exists() && !wal.exists() && !shm.exists()) return new byte[0];
        int n = 1;
        File target = new File(file.getPath() + ".damaged");
        while (target.exists() || new File(target.getPath() + "-wal").exists()
                || new File(target.getPath() + "-shm").exists()) {
            n++;
            target = new File(file.getPath() + ".damaged." + n);
        }
        move(file, target);
        move(wal, new File(target.getPath() + "-wal"));
        move(shm, new File(target.getPath() + "-shm"));
        return new byte[0];
    }

    private static void move(File from, File to) throws IOException {
        if (from.exists()) Files.move(from.toPath(), to.toPath());
    }

    private byte[] query(DbCodec.Statement statement, Requests.Request request) throws IOException {
        SQLiteDatabase from = open();
        CancellationSignal signal = new CancellationSignal();
        request.onCancel(signal::cancel);
        // The factory is the only way to bind typed values to a query.
        try (Cursor cursor = from.rawQueryWithFactory((db, driver, table, program) -> {
            bind(program, statement.args);
            return new SQLiteCursor(driver, table, program);
        }, statement.sql, null, null, signal)) {
            int columns = cursor.getColumnCount();
            DbCodec.Rows rows = new DbCodec.Rows(columns);
            while (cursor.moveToNext()) {
                for (int i = 0; i < columns; i++) rows.add(value(cursor, i));
            }
            return rows.encode();
        }
    }

    private static Object value(Cursor cursor, int column) {
        switch (cursor.getType(column)) {
            case Cursor.FIELD_TYPE_NULL: return null;
            case Cursor.FIELD_TYPE_INTEGER: return cursor.getLong(column);
            case Cursor.FIELD_TYPE_STRING: return cursor.getString(column);
            case Cursor.FIELD_TYPE_BLOB: return cursor.getBlob(column);
            default: throw new IllegalArgumentException("REAL is not part of the protocol");
        }
    }

    private static long execute(SQLiteDatabase on, DbCodec.Statement statement) {
        try (SQLiteStatement program = on.compileStatement(statement.sql)) {
            bind(program, statement.args);
            return program.executeUpdateDelete();
        }
    }

    private static long transaction(SQLiteDatabase on, List<DbCodec.Statement> statements, Requests.Request request) {
        on.beginTransaction();
        try {
            long changes = 0;
            for (DbCodec.Statement statement : statements) {
                stopIfCancelled(request);
                changes += execute(on, statement);
            }
            stopIfCancelled(request);
            on.setTransactionSuccessful();
            return changes;
        } finally {
            on.endTransaction();
        }
    }

    /** Until the last step the old file is untouched, so a crash leaves either the old file or the new one. */
    private long migrate(List<DbCodec.Statement> statements, Requests.Request request) throws IOException {
        close();
        File file = file();
        File copy = new File(file.getPath() + ".new");
        SQLiteDatabase.deleteDatabase(copy);
        try {
            if (file.exists()) {
                requireNoLog(file);
                copy(file, copy);
            }
            long changes;
            SQLiteDatabase next = SQLiteDatabase.openDatabase(copy, options(false));
            try {
                changes = transaction(next, statements, request);
            } finally {
                next.close();
            }
            requireNoLog(copy);
            sync(copy);
            Files.move(copy.toPath(), file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return changes;
        } finally {
            SQLiteDatabase.deleteDatabase(copy);
        }
    }

    /** Closing the last connection empties the write-ahead log. If it did not, the file alone is incomplete. */
    private static void requireNoLog(File file) throws IOException {
        if (new File(file.getPath() + "-wal").length() != 0) throw new IOException("write-ahead log left");
    }

    private static void copy(File from, File to) throws IOException {
        try (FileChannel in = new FileInputStream(from).getChannel();
                FileChannel out = new FileOutputStream(to).getChannel()) {
            long size = in.size();
            long at = 0;
            while (at < size) {
                long moved = in.transferTo(at, size - at, out);
                if (moved <= 0) throw new IOException("short copy");
                at += moved;
            }
        }
    }

    private static void sync(File file) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file, true)) {
            out.getFD().sync();
        }
    }

    private SQLiteDatabase open() throws IOException {
        if (database == null) {
            SQLiteDatabase next = SQLiteDatabase.openDatabase(file(), options(true));
            next.setForeignKeyConstraintsEnabled(true);
            database = next;
        }
        return database;
    }

    private void close() {
        if (database != null) database.close();
        database = null;
    }

    private File file() throws IOException {
        File file = context.getDatabasePath(FILE);
        Files.createDirectories(file.getParentFile().toPath());
        return file;
    }

    /** The copy of a migration has no write-ahead log, so that it is one complete file when closed. */
    private static SQLiteDatabase.OpenParams options(boolean writeAheadLog) {
        int flags = SQLiteDatabase.CREATE_IF_NECESSARY | SQLiteDatabase.NO_LOCALIZED_COLLATORS;
        SQLiteDatabase.OpenParams.Builder options = new SQLiteDatabase.OpenParams.Builder()
                // Android's own handler deletes a damaged file. Blood decides what happens to it.
                .setErrorHandler(damaged -> {});
        if (writeAheadLog) flags |= SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING;
        else options.setJournalMode("DELETE");
        return options.addOpenFlags(flags).build();
    }

    private static void bind(SQLiteProgram program, Object[] args) {
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            if (arg == null) program.bindNull(i + 1);
            else if (arg instanceof Long) program.bindLong(i + 1, (Long) arg);
            else if (arg instanceof String) program.bindString(i + 1, (String) arg);
            else program.bindBlob(i + 1, (byte[]) arg);
        }
    }

    private static void stopIfCancelled(Requests.Request request) {
        if (request.cancelled()) throw new OperationCanceledException();
    }
}
