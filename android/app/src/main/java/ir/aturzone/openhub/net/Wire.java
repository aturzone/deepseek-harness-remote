package ir.aturzone.openhub.net;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * One HTTP/1.1 connection for one exchange. It connects to the address that {@link NetPolicy} checked,
 * which the platform client cannot promise. Redirects are answers like any other: following one is a new
 * request, checked again.
 */
final class Wire implements Closeable {
    /** The answer breaks HTTP. */
    static final class Broken extends IOException {}

    /** The certificate or its name was not accepted. */
    static final class Untrusted extends IOException {}

    /** Resolves names. Replaced in tests. */
    interface Names {
        InetAddress[] find(String host) throws IOException;
    }

    private static final int CONNECT_MS = 10_000;
    private static final int MAX_HEAD = 65_536;

    private Socket socket;
    private boolean closed;
    private InputStream in;
    int status;
    final List<NetCodec.Header> headers = new ArrayList<>();

    /** Any thread. Ends every blocked read and write. */
    @Override public void close() {
        Socket target;
        synchronized (this) {
            closed = true;
            target = socket;
        }
        quietly(target);
    }

    private static void quietly(Closeable target) {
        if (target == null) return;
        try {
            target.close();
        } catch (IOException ignored) {
            // It is not used again.
        }
    }

    private synchronized void hold(Socket next) throws IOException {
        socket = next;
        if (closed) {
            quietly(next);
            throw new IOException("closed");
        }
    }

    void connect(NetPolicy.Target target, int silence, Names names, SSLSocketFactory tls, String pin)
            throws IOException {
        IOException last = null;
        for (InetAddress address : NetPolicy.allowed(names.find(target.host), target.secure)) {
            Socket next = new Socket(Proxy.NO_PROXY);
            hold(next);
            try {
                next.connect(new InetSocketAddress(address, target.port), CONNECT_MS);
                next.setTcpNoDelay(true);
                next.setSoTimeout(silence);
                if (target.secure) secure(next, target, tls, pin);
                in = new BufferedInputStream(socket.getInputStream(), 16_384);
                return;
            } catch (Untrusted e) {
                quietly(next);
                throw e;
            } catch (IOException e) {
                quietly(next);
                last = e;
            }
        }
        throw last;
    }

    private void secure(Socket plain, NetPolicy.Target target, SSLSocketFactory tls, String pin)
            throws IOException {
        SSLSocket next = (SSLSocket) tls.createSocket(plain, target.host, target.port, true);
        hold(next);
        SSLParameters rules = next.getSSLParameters();
        rules.setEndpointIdentificationAlgorithm("HTTPS");
        rules.setProtocols(new String[] {"TLSv1.3", "TLSv1.2"});
        next.setSSLParameters(rules);
        try {
            next.startHandshake();
        } catch (SSLException e) {
            for (Throwable cause = e; cause != null; cause = cause.getCause()) {
                if (cause instanceof CertificateException || cause instanceof SSLPeerUnverifiedException) {
                    throw new Untrusted();
                }
            }
            throw new Broken();
        }
        if (!pin.isEmpty()) {
            try {
                java.security.cert.Certificate[] chain = next.getSession().getPeerCertificates();
                if (chain.length == 0 || !(chain[0] instanceof X509Certificate)) throw new Untrusted();
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded());
                if (!hex(digest).equals(pin)) throw new Untrusted();
            } catch (Untrusted e) {
                throw e;
            } catch (Exception e) {
                throw new Untrusted();
            }
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) out.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
        return out.toString();
    }

    void send(NetPolicy.Target target, NetCodec.Request request, List<NetCodec.Header> own) throws IOException {
        StringBuilder head = new StringBuilder();
        head.append(request.method).append(' ').append(target.path).append(" HTTP/1.1\r\n");
        line(head, "Host", target.authority());
        for (NetCodec.Header header : own) line(head, header.name, header.value);
        for (NetCodec.Header header : request.headers) line(head, header.name, header.value);
        if (request.body.length > 0 || !(request.method.equals("GET") || request.method.equals("HEAD"))) {
            line(head, "Content-Length", Integer.toString(request.body.length));
        }
        head.append("\r\n");
        byte[] first = head.toString().getBytes(StandardCharsets.US_ASCII);
        byte[] all = new byte[first.length + request.body.length];
        System.arraycopy(first, 0, all, 0, first.length);
        System.arraycopy(request.body, 0, all, first.length, request.body.length);
        write(all);
    }

    void write(byte[] bytes) throws IOException {
        socket.getOutputStream().write(bytes);
        socket.getOutputStream().flush();
    }

    private static void line(StringBuilder out, String name, String value) {
        out.append(name).append(": ").append(value).append("\r\n");
    }

    /** Reads up to the end of the final head. An informational one before it is skipped. */
    void readHead() throws IOException {
        int[] room = {MAX_HEAD};
        do {
            String first = readLine(room);
            if (!first.matches("HTTP/1\\.[01] [1-5][0-9][0-9]( .*)?")) throw new Broken();
            status = Integer.parseInt(first.substring(9, 12));
            headers.clear();
            for (String line = readLine(room); !line.isEmpty(); line = readLine(room)) {
                int colon = line.indexOf(':');
                if (colon < 1 || line.charAt(0) <= ' ') throw new Broken();
                headers.add(new NetCodec.Header(
                        line.substring(0, colon).toLowerCase(Locale.ROOT), line.substring(colon + 1).trim()));
            }
        } while (status < 200 && status != 101);
    }

    /** The value of a header, joined when it was sent twice. Empty when it is missing. */
    String header(String name) {
        StringBuilder all = new StringBuilder();
        for (NetCodec.Header header : headers) {
            if (!header.name.equals(name)) continue;
            if (all.length() > 0) all.append(", ");
            all.append(header.value);
        }
        return all.toString();
    }

    private String readLine(int[] room) throws IOException {
        StringBuilder line = new StringBuilder();
        while (true) {
            int c = in.read();
            if (c < 0) throw new EOFException();
            if (--room[0] < 0) throw new Broken();
            if (c == '\n') break;
            line.append((char) c);
        }
        int size = line.length();
        if (size > 0 && line.charAt(size - 1) == '\r') line.setLength(size - 1);
        return line.toString();
    }

    /** What follows the head without any framing, for a socket that was upgraded. */
    InputStream raw() {
        return in;
    }

    /** The body, without its framing. It ends early with an exception, never with a silent end. */
    InputStream body(String method) throws IOException {
        if (method.equals("HEAD") || status == 204 || status == 304) return new Sized(0);
        String coding = header("transfer-encoding").toLowerCase(Locale.ROOT);
        if (!coding.isEmpty()) {
            if (!coding.equals("chunked")) throw new Broken();
            return new Chunked();
        }
        String length = header("content-length");
        if (length.isEmpty()) return in;
        if (!length.matches("[0-9]{1,18}")) throw new Broken();
        return new Sized(Long.parseLong(length));
    }

    private final class Sized extends InputStream {
        private long left;

        Sized(long size) {
            left = size;
        }

        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        @Override public int read(byte[] to, int at, int size) throws IOException {
            if (left == 0) return -1;
            int got = in.read(to, at, (int) Math.min(size, left));
            if (got < 0) throw new EOFException();
            left -= got;
            return got;
        }
    }

    private final class Chunked extends InputStream {
        private long left;
        private boolean started;
        private boolean ended;

        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        @Override public int read(byte[] to, int at, int size) throws IOException {
            if (ended) return -1;
            int[] room = {MAX_HEAD};
            if (left == 0) {
                if (started && !readLine(room).isEmpty()) throw new Broken();
                started = true;
                String line = readLine(room);
                int extension = line.indexOf(';');
                String digits = (extension < 0 ? line : line.substring(0, extension)).trim();
                if (!digits.matches("[0-9a-fA-F]{1,15}")) throw new Broken();
                left = Long.parseLong(digits, 16);
                if (left == 0) {
                    ended = true;
                    while (!readLine(room).isEmpty()) continue;
                    return -1;
                }
            }
            int got = in.read(to, at, (int) Math.min(size, left));
            if (got < 0) throw new EOFException();
            left -= got;
            return got;
        }
    }
}
