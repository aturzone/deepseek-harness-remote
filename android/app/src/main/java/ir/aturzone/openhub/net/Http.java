package ir.aturzone.openhub.net;

import ir.aturzone.openhub.bridge.Failures;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Requests;
import ir.aturzone.openhub.bridge.Router;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.SSLSocketFactory;

/**
 * Carries the bytes of the NET ops, each exchange on its own thread {@code net-}. What is sent, where to
 * and what an answer means belongs to Blood (AGENTS I-4). Nothing is logged: an address or a header can
 * hold a secret. It has no Android class, so host tests cover it.
 */
public final class Http implements Router.Worker {
    private static final int MAX_THREADS = 24;
    private static final int PIECE = 65_536;
    private static Http instance;

    private final Wire.Names names;
    private final SSLSocketFactory tls;
    private final AtomicInteger count = new AtomicInteger();
    /** Threads exist only while something is open, and shortly after. */
    private final ExecutorService threads = new ThreadPoolExecutor(0, MAX_THREADS, 5, TimeUnit.SECONDS,
            new SynchronousQueue<>(), work -> {
                Thread thread = new Thread(work, "net-" + count.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            });

    public static synchronized Http get() {
        // The default factory trusts what the system trusts, and nothing can add to it.
        if (instance == null) instance = new Http(InetAddress::getAllByName, null);
        return instance;
    }

    Http(Wire.Names names, SSLSocketFactory tls) {
        this.names = names;
        this.tls = tls;
    }

    @Override public boolean start(Message message, Requests.Request request) {
        if (message.op != Ops.NET_HTTP && message.op != Ops.NET_SOCKET) return false;
        Wire wire = new Wire();
        Window window = new Window();
        boolean socket = message.op == Ops.NET_SOCKET;
        WebSocket upgraded = socket ? new WebSocket(wire, window, request) : null;
        request.onInput(input -> {
            try {
                if (input.op == Ops.NET_TAKEN) window.taken(NetCodec.taken(input.payload));
                else if (upgraded != null) upgraded.send(input.payload);
            } catch (IllegalArgumentException e) {
                request.fail(Failures.BAD_REQUEST);
                window.close();
                wire.close();
            }
        });
        request.onCancel(() -> {
            // The end is sent first, so that the broken connection is not taken for a failure.
            request.fail(Failures.CANCELLED);
            window.close();
            if (upgraded != null) upgraded.stop();
            // Closing a TLS socket can write, and this is Blood's thread.
            run(wire::close, null);
        });
        run(() -> {
            try {
                NetCodec.Request what = NetCodec.request(message.payload);
                if (socket) upgraded.run(what, names, factory(what), threads);
                else exchange(what, wire, window, request);
                request.done(new byte[0]);
            } catch (IllegalArgumentException e) {
                request.fail(Failures.BAD_REQUEST);
            } catch (NetPolicy.Insecure e) {
                request.fail(Failures.INSECURE);
            } catch (Wire.Untrusted e) {
                request.fail(Failures.CERTIFICATE);
            } catch (Wire.Broken e) {
                request.fail(Failures.PROTOCOL);
            } catch (Sse.TooLarge e) {
                request.fail(Failures.TOO_LARGE);
            } catch (IOException | SecurityException e) {
                request.fail(Failures.UNREACHABLE);
            } catch (RuntimeException e) {
                request.fail(Failures.INTERNAL);
            } finally {
                window.close();
                if (upgraded != null) upgraded.stop();
                wire.close();
            }
        }, request);
        return true;
    }

    private void run(Runnable work, Requests.Request request) {
        try {
            threads.execute(work);
        } catch (RejectedExecutionException e) {
            if (request != null) request.fail(Failures.UNAVAILABLE);
            else new Thread(work, "net-close").start();
        }
    }

    /** Null for an address without TLS. The first use of the platform's factory reads its trust store. */
    private SSLSocketFactory factory(NetCodec.Request what) {
        if (!what.url.regionMatches(true, 0, "https:", 0, 6) && !what.url.regionMatches(true, 0, "wss:", 0, 4)) return null;
        return tls != null ? tls : (SSLSocketFactory) SSLSocketFactory.getDefault();
    }

    private void exchange(NetCodec.Request what, Wire wire, Window window, Requests.Request request)
            throws IOException, Sse.TooLarge {
        NetPolicy.Target target = NetPolicy.parse(what.url, "http", "https");
        wire.connect(target, what.silence, names, factory(what), what.pin);
        List<NetCodec.Header> own = new ArrayList<>();
        own.add(new NetCodec.Header("Connection", "close"));
        wire.send(target, what, own);
        wire.readHead();
        if (wire.status == 101) throw new Wire.Broken();
        request.progress(Ops.NET_HEAD, NetCodec.head(wire.status, wire.headers));
        // Only a real event stream is split. Any other answer, such as an error, arrives as it is.
        boolean split = what.answer == NetCodec.EVENTS && wire.status == 200
                && wire.header("content-type").startsWith("text/event-stream");
        Sse events = new Sse();
        InputStream body = wire.body(what.method);
        byte[] piece = new byte[PIECE];
        for (int got = body.read(piece); got >= 0; got = body.read(piece)) {
            if (got == 0) continue;
            byte[] payload;
            if (split) {
                List<NetCodec.Event> ready = events.add(piece, got);
                if (ready.isEmpty()) continue;
                payload = NetCodec.events(ready);
                if (payload.length > Message.MAX_BODY) throw new Sse.TooLarge();
            } else {
                payload = Arrays.copyOf(piece, got);
            }
            window.enter(payload.length);
            request.progress(split ? Ops.NET_EVENTS : Ops.NET_CHUNK, payload);
        }
    }
}
