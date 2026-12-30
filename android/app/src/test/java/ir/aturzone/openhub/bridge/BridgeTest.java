package ir.aturzone.openhub.bridge;

import static ir.aturzone.openhub.HostTests.check;
import static ir.aturzone.openhub.HostTests.equal;
import static ir.aturzone.openhub.HostTests.hex;
import static ir.aturzone.openhub.HostTests.refused;
import static ir.aturzone.openhub.HostTests.rest;
import static ir.aturzone.openhub.HostTests.test;
import static ir.aturzone.openhub.HostTests.unhex;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/** Everything of the bridge that has no Android class. */
public final class BridgeTest {
    private BridgeTest() {}

    public static void run(List<String> vectors) {
        for (String line : vectors) {
            String[] words = line.trim().split("\\s+");
            if (words[0].equals("good")) test("good " + words[1], () -> good(words));
            if (words[0].equals("bad")) test("bad " + words[1], () -> bad(rest(words, 2)));
        }
        frames();
        requests();
        router();
    }

    private static void good(String[] words) {
        int op = Integer.parseInt(words[2]);
        long id = Long.parseUnsignedLong(words[3], 16);
        String frame = rest(words, 5);
        List<byte[]> made = new Message(op, id, unhex(words[4])).encode();
        equal(1, made.size());
        equal(frame, hex(made.get(0)));
        Joiner joiner = new Joiner();
        Message message = joiner.accept(unhex(frame));
        equal(op, message.op);
        equal(id, message.id);
        equal(words[4], hex(message.payload));
        check(!message.damaged);
        equal(0L, joiner.rejected());
    }

    private static void bad(String frame) {
        Joiner joiner = new Joiner();
        check(joiner.accept(unhex(frame)) == null);
        equal(1L, joiner.rejected());
    }

    private static byte[] filled(int size) {
        byte[] bytes = new byte[size];
        for (int i = 0; i < size; i++) bytes[i] = (byte) (i % 251);
        return bytes;
    }

    private static List<byte[]> large(int op, long id, int size) {
        return new Message(op, id, filled(size)).encode();
    }

    private static void frames() {
        test("no frame at all", () -> {
            Joiner joiner = new Joiner();
            check(joiner.accept(null) == null);
            check(joiner.accept(new byte[Frame.HEADER + Frame.MAX_PAYLOAD + 1]) == null);
            equal(2L, joiner.rejected());
        });
        test("a body of exactly one frame", () -> equal(1, large(17, 5, Frame.MAX_PAYLOAD).size()));
        test("a large body is cut and joined again", () -> {
            byte[] body = filled(2 * Frame.MAX_PAYLOAD + 3);
            List<byte[]> made = new Message(17, 5, body).encode();
            equal(3, made.size());
            Joiner joiner = new Joiner();
            check(joiner.accept(made.get(0)) == null);
            check(joiner.accept(made.get(1)) == null);
            check(Arrays.equals(body, joiner.accept(made.get(2)).payload));
            equal(0L, joiner.rejected());
        });
        test("the largest body, and one byte more", () -> {
            Joiner joiner = new Joiner();
            Message whole = null;
            for (byte[] frame : large(17, 5, Message.MAX_BODY)) whole = joiner.accept(frame);
            equal(Message.MAX_BODY, whole.payload.length);
            byte[] full = new Frame(17, 6, true, new byte[Frame.MAX_PAYLOAD]).encode();
            for (int i = 0; i < Message.MAX_BODY / Frame.MAX_PAYLOAD; i++) check(joiner.accept(full) == null);
            Message late = joiner.accept(new Frame(17, 6, false, new byte[1]).encode());
            check(late.damaged);
            equal(1L, joiner.rejected());
        });
        test("bodies of two ids may interleave", () -> {
            List<byte[]> a = large(17, 5, Frame.MAX_PAYLOAD + 1);
            List<byte[]> b = large(16, 6, Frame.MAX_PAYLOAD + 1);
            Joiner joiner = new Joiner();
            check(joiner.accept(a.get(0)) == null);
            check(joiner.accept(b.get(0)) == null);
            equal(5L, joiner.accept(a.get(1)).id);
            equal(6L, joiner.accept(b.get(1)).id);
            equal(0L, joiner.rejected());
        });
        test("too many unfinished bodies", () -> {
            Joiner joiner = new Joiner();
            for (int id = 1; id <= Joiner.MAX_OPEN + 1; id++) {
                check(joiner.accept(large(17, id, Frame.MAX_PAYLOAD + 1).get(0)) == null);
            }
            equal(1L, joiner.rejected());
            check(!joiner.accept(large(17, 1, Frame.MAX_PAYLOAD + 1).get(1)).damaged);
            check(joiner.accept(large(17, Joiner.MAX_OPEN + 1, Frame.MAX_PAYLOAD + 1).get(1)).damaged);
        });
        test("a damaged frame spoils an unfinished body until its last frame", () -> {
            List<byte[]> made = large(17, 5, 2 * Frame.MAX_PAYLOAD + 3);
            Joiner joiner = new Joiner();
            check(joiner.accept(made.get(0)) == null);
            check(joiner.accept(new byte[1]) == null);
            check(joiner.accept(made.get(1)) == null);
            Message message = joiner.accept(made.get(2));
            check(message.damaged);
            equal(0, message.payload.length);
            equal(3L, joiner.rejected());
        });
        test("a frame of another op does not end a body", () -> {
            List<byte[]> made = large(17, 5, Frame.MAX_PAYLOAD + 1);
            Joiner joiner = new Joiner();
            check(joiner.accept(made.get(0)) == null);
            check(joiner.accept(new Message(Ops.SYSTEM_CANCEL, 5, new byte[0]).encode().get(0)) == null);
            Message message = joiner.accept(made.get(1));
            equal(17, message.op);
            check(message.damaged);
            equal(2L, joiner.rejected());
        });
        test("bodies over a limit are refused", () -> {
            refused(() -> new Message(17, 5, new byte[Message.MAX_BODY + 1]));
            refused(() -> new Message(1, 0, new byte[Frame.MAX_PAYLOAD + 1]));
            refused(() -> new Message(0, 5, new byte[1]));
            refused(() -> new Message(0x10000, 5, new byte[1]));
        });
    }

    private static void requests() {
        test("a request ends once", () -> {
            List<Message> replies = new ArrayList<>();
            Requests requests = new Requests(replies::add);
            Requests.Request request = requests.start(7);
            check(request.done(new byte[] {1}));
            check(!request.done(new byte[] {2}));
            check(!request.fail(Failures.INTERNAL));
            equal(1, replies.size());
            equal(Ops.SYSTEM_DONE, replies.get(0).op);
            equal(7L, replies.get(0).id);
            equal("01", hex(replies.get(0).payload));
        });
        test("a request ends once from many threads", () -> {
            for (int round = 0; round < 200; round++) {
                AtomicInteger replies = new AtomicInteger();
                Requests.Request request = new Requests(reply -> replies.incrementAndGet()).start(1);
                CountDownLatch go = new CountDownLatch(1);
                Thread[] threads = new Thread[4];
                for (int i = 0; i < threads.length; i++) {
                    boolean good = i % 2 == 0;
                    threads[i] = new Thread(() -> {
                        try {
                            go.await();
                        } catch (InterruptedException stop) {
                            return;
                        }
                        if (good) request.done(new byte[0]);
                        else request.fail(Failures.INTERNAL);
                    });
                    threads[i].start();
                }
                go.countDown();
                for (Thread thread : threads) thread.join();
                equal(1, replies.get());
            }
        });
        test("a result that is too large fails", () -> {
            List<Message> replies = new ArrayList<>();
            check(new Requests(replies::add).start(7).done(new byte[Message.MAX_BODY + 1]));
            equal(Ops.SYSTEM_FAIL, replies.get(0).op);
            equal("0400", hex(replies.get(0).payload));
        });
        test("cancel tells the worker, which still ends the request", () -> {
            List<Message> replies = new ArrayList<>();
            AtomicInteger hooks = new AtomicInteger();
            Requests requests = new Requests(replies::add);
            Requests.Request request = requests.start(7);
            request.onCancel(hooks::incrementAndGet);
            requests.cancel(8);
            check(!request.cancelled());
            requests.cancel(7);
            requests.cancel(7);
            check(request.cancelled());
            equal(1, hooks.get());
            equal(0, replies.size());
            check(request.fail(Failures.CANCELLED));
            equal("0100", hex(replies.get(0).payload));
            requests.cancel(7);
            equal(1, replies.size());
        });
        test("a hook that comes after the cancel runs at once", () -> {
            AtomicInteger hooks = new AtomicInteger();
            Requests requests = new Requests(reply -> {});
            Requests.Request request = requests.start(7);
            requests.cancelAll();
            request.onCancel(hooks::incrementAndGet);
            equal(1, hooks.get());
        });
        test("an open id is not given twice", () -> {
            Requests requests = new Requests(reply -> {});
            check(requests.start(0) == null);
            Requests.Request request = requests.start(7);
            check(requests.start(7) == null);
            request.done(new byte[0]);
            check(requests.start(7) != null);
        });
    }

    /** A router with a worker that keeps its requests open. */
    private static final class Bench {
        final List<Message> replies = new ArrayList<>();
        final List<Message> events = new ArrayList<>();
        final List<Requests.Request> open = new ArrayList<>();
        final Router router = new Router(replies::add, events::add);

        Bench() {
            router.serve((message, request) -> message.op == Ops.DB_QUERY && open.add(request));
        }

        void send(int op, long id, byte[] payload) {
            for (byte[] frame : new Message(op, id, payload).encode()) router.receive(frame);
        }
    }

    private static void router() {
        test("id 0 is an event", () -> {
            Bench bench = new Bench();
            bench.send(Ops.SYSTEM_BARS, 0, new byte[] {1});
            equal(1, bench.events.size());
            equal(0, bench.replies.size());
            equal(0L, bench.router.rejected());
        });
        test("a request reaches the worker and its cancel", () -> {
            Bench bench = new Bench();
            bench.send(Ops.DB_QUERY, 7, new byte[] {1});
            equal(1, bench.open.size());
            bench.send(Ops.SYSTEM_CANCEL, 7, new byte[0]);
            check(bench.open.get(0).cancelled());
            bench.send(Ops.SYSTEM_CANCEL, 8, new byte[0]);
            equal(0L, bench.router.rejected());
        });
        test("an op that nobody serves fails and is counted", () -> {
            Bench bench = new Bench();
            bench.send(999, 7, new byte[0]);
            equal(1, bench.replies.size());
            equal("0300", hex(bench.replies.get(0).payload));
            equal(1L, bench.router.rejected());
        });
        test("a request that lost a frame fails", () -> {
            Bench bench = new Bench();
            List<byte[]> made = large(Ops.DB_QUERY, 7, Frame.MAX_PAYLOAD + 1);
            bench.router.receive(made.get(0));
            bench.router.receive(new byte[3]);
            bench.router.receive(made.get(1));
            equal(0, bench.open.size());
            equal(1, bench.replies.size());
            equal("0200", hex(bench.replies.get(0).payload));
            equal(2L, bench.router.rejected());
        });
        test("a second request with an open id is counted", () -> {
            Bench bench = new Bench();
            bench.send(Ops.DB_QUERY, 7, new byte[0]);
            bench.send(Ops.DB_QUERY, 7, new byte[0]);
            equal(1, bench.open.size());
            equal(0, bench.replies.size());
            equal(1L, bench.router.rejected());
        });
        test("a cancel with a payload is counted", () -> {
            Bench bench = new Bench();
            bench.send(Ops.DB_QUERY, 7, new byte[0]);
            bench.send(Ops.SYSTEM_CANCEL, 7, new byte[] {1});
            check(!bench.open.get(0).cancelled());
            equal(1L, bench.router.rejected());
        });
        test("without a worker open requests are cancelled and new ones fail", () -> {
            Bench bench = new Bench();
            bench.send(Ops.DB_QUERY, 7, new byte[0]);
            bench.router.serve(null);
            check(bench.open.get(0).cancelled());
            bench.send(Ops.DB_QUERY, 8, new byte[0]);
            equal("0300", hex(bench.replies.get(0).payload));
        });
    }
}
