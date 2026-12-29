package ir.aturzone.dshremote;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Host-JVM tests for the minimal WebSocket client against a local fake mux server. */
public final class DshSocketTest {
    private static int checks;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) throws Exception {
        ServerSocket server = new ServerSocket(0);
        int port = server.getLocalPort();
        AtomicReference<String> seenPath = new AtomicReference<>();
        AtomicReference<String> seenCookie = new AtomicReference<>();
        AtomicReference<String> seenOrigin = new AtomicReference<>();
        AtomicBoolean sawPong = new AtomicBoolean();
        Thread serve = new Thread(() -> {
            try (Socket socket = server.accept()) {
                InputStream in = socket.getInputStream();
                OutputStream out = socket.getOutputStream();
                String headers = readHead(in);
                String key = null;
                for (String line : headers.split("\r\n")) {
                    if (line.toLowerCase().startsWith("sec-websocket-key:")) key = line.substring(18).trim();
                    if (line.toLowerCase().startsWith("cookie:")) seenCookie.set(line.substring(7).trim());
                    if (line.toLowerCase().startsWith("origin:")) seenOrigin.set(line.substring(7).trim());
                }
                seenPath.set(headers.split("\r\n")[0]);
                MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
                String accept = Base64.getEncoder().encodeToString(
                        sha1.digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.ISO_8859_1)));
                out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                        + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
                out.flush();
                // Ping the client, then read its masked pong.
                writeFrame(out, 0x9, "hi".getBytes(StandardCharsets.UTF_8), false);
                int b0 = in.read();
                int b1 = in.read();
                int len = b1 & 0x7F;
                byte[] mask = in.readNBytes(4);
                byte[] pong = in.readNBytes(len);
                for (int i = 0; i < pong.length; i++) pong[i] ^= mask[i & 3];
                sawPong.set(b0 == 0x8A && new String(pong, StandardCharsets.UTF_8).equals("hi"));
                // Send "hello world" split across two text fragments.
                writeFrame(out, 0x1, "hello ".getBytes(StandardCharsets.UTF_8), false, false);
                writeFrame(out, 0x0, "world".getBytes(StandardCharsets.UTF_8), true, false);
                writeFrame(out, 0x8, new byte[]{3, (byte) 232}, false);
                Thread.sleep(200);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
        serve.start();
        CountDownLatch done = new CountDownLatch(1);
        AtomicBoolean opened = new AtomicBoolean();
        AtomicReference<String> text = new AtomicReference<>("");
        DshSocket.Listener listener = new DshSocket.Listener() {
            public void onOpen() { opened.set(true); }
            public void onText(String message) { text.set(text.get() + message); }
            public void onClosed(String reason) { done.countDown(); }
        };
        DshSocket client = new DshSocket(URI.create("http://127.0.0.1:" + port + "/base/"),
                "http://127.0.0.1:" + port, "sid=abc", listener);
        client.connect();
        check(done.await(5, TimeUnit.SECONDS), "socket closed");
        check(opened.get(), "opened callback");
        check(seenPath.get().startsWith("GET /base/api/remote.mux HTTP/1.1"), "path with base prefix");
        check("sid=abc".equals(seenCookie.get()), "cookie header");
        check(("http://127.0.0.1:" + port).equals(seenOrigin.get()), "origin header");
        check(sawPong.get(), "masked pong sent");
        check("hello world".equals(text.get()), "fragmented text reassembled");
        check(client.sendText("late") == false, "send after close fails");
        server.close();
        System.out.println(checks + " checks passed");
    }

    private static String readHead(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int state = 0;
        while (true) {
            int b = in.read();
            if (b < 0) break;
            out.write(b);
            if ((state == 0 || state == 2) && b == '\r') state++;
            else if ((state == 1 || state == 3) && b == '\n') state++;
            else state = b == '\r' ? 1 : 0;
            if (state == 4) break;
        }
        return out.toString(StandardCharsets.ISO_8859_1);
    }

    private static void writeFrame(OutputStream out, int opcode, byte[] payload, boolean fin) throws Exception {
        writeFrame(out, opcode, payload, fin, true);
    }

    private static void writeFrame(OutputStream out, int opcode, byte[] payload, boolean fin, boolean ignoredMask) throws Exception {
        out.write((fin ? 0x80 : 0) | (opcode & 0x0F));
        if (payload.length <= 125) out.write(payload.length);
        else { out.write(126); out.write((payload.length >>> 8) & 0xFF); out.write(payload.length & 0xFF); }
        out.write(payload);
        out.flush();
    }
}
