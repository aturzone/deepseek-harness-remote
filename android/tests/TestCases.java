package ir.aturzone.dshremote;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Named cases for the transport tests. A failed case is printed and the rest still run; {@link #finish} then fails. */
final class TestCases {
    interface Body { void run() throws Exception; }

    private final List<String> failed = new ArrayList<>();
    private int cases;
    private int checks;

    void run(String name, Body body) {
        cases++;
        try {
            body.run();
        } catch (Exception | AssertionError problem) {
            failed.add(name);
            System.out.println("FAILED " + name + ": " + problem);
        }
    }

    synchronized void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    void equal(Object actual, Object expected, String what) {
        check(expected == null ? actual == null : expected.equals(actual), what + ": expected " + expected + ", got " + actual);
    }

    /** Run a call that must fail with this DshException code. */
    DshHttp.DshException code(String expected, Body body) throws Exception {
        try {
            body.run();
        } catch (DshHttp.DshException failure) {
            equal(failure.code, expected, "failure code");
            return failure;
        }
        check(false, "expected failure " + expected);
        return null;
    }

    void finish() {
        if (!failed.isEmpty()) throw new AssertionError(failed.size() + " of " + cases + " cases failed: " + failed);
        System.out.println(checks + " checks passed");
    }

    /** A cookie file in a new directory that is deleted when the JVM ends. */
    static File jar() throws IOException {
        File dir = Files.createTempDirectory("dshjar").toFile();
        File file = new File(dir, "cookies.txt");
        dir.deleteOnExit();
        file.deleteOnExit();
        return file;
    }

    static DshHttp http(FakeDshServer server) throws Exception { return new DshHttp(server.base().toString(), jar()); }

    static Map<String, Object> listArgs() { return FakeDshServer.object("request", FakeDshServer.object()); }

    static String repeat(char c, int count) {
        char[] out = new char[count];
        java.util.Arrays.fill(out, c);
        return new String(out);
    }

    /** The messages that the Store would have. */
    static final class Kept implements ChatRoom.Outbox {
        final Map<String, ChatRoom.Saved> rows = new java.util.LinkedHashMap<>();

        @Override public void save(ChatRoom.Saved prompt) { rows.put(prompt.request, prompt); }

        @Override public void remove(String request) { rows.remove(request); }

        String states() {
            List<String> out = new ArrayList<>();
            for (ChatRoom.Saved row : rows.values()) out.add(row.request + ":" + row.state);
            return out.toString();
        }
    }

    /** Events recorded by a listener, with a limited wait. */
    static final class Events {
        private final List<String> list = new ArrayList<>();

        synchronized void add(String event) {
            list.add(event);
            notifyAll();
        }

        synchronized List<String> all() { return new ArrayList<>(list); }

        synchronized int count(String prefix) {
            int count = 0;
            for (String event : list) if (event.startsWith(prefix)) count++;
            return count;
        }

        void await(String prefix) throws InterruptedException { await(prefix, 1); }

        synchronized void await(String prefix, int times) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(FakeDshServer.WAIT_MS);
            while (count(prefix) < times) {
                long left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                if (left <= 0) throw new AssertionError("timed out: " + times + " x " + prefix + " in " + shorten());
                wait(left);
            }
        }

        private String shorten() {
            String text = list.toString();
            return text.length() > 300 ? text.substring(0, 300) + "..." : text;
        }
    }
}
