package ir.aturzone.openhub.net;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Which addresses may be used, and how (D-17). The check is on the resolved address, and the caller
 * connects to exactly the address that was checked, so a name cannot change its answer in between.
 */
public final class NetPolicy {
    /** Cleartext to an address that is not private. */
    public static final class Insecure extends IOException {}

    /** The parts of an address that a connection needs. */
    public static final class Target {
        public final boolean secure;
        /** Without brackets. */
        public final String host;
        public final int port;
        /** Path and query. It always starts with a slash. */
        public final String path;

        private Target(boolean secure, String host, int port, String path) {
            this.secure = secure;
            this.host = host;
            this.port = port;
            this.path = path;
        }

        /** The value of the Host header. */
        public String authority() {
            String name = host.indexOf(':') >= 0 ? "[" + host + "]" : host;
            return port == (secure ? 443 : 80) ? name : name + ":" + port;
        }
    }

    private static final int MAX_URL = 8192;

    private NetPolicy() {}

    /** {@code plain} and {@code safe} are the two schemes to accept, for example http and https. */
    public static Target parse(String url, String plain, String safe) {
        if (url.length() > MAX_URL) throw new IllegalArgumentException("length");
        for (int i = 0; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c <= ' ' || c >= 0x7f || c == '\\') throw new IllegalArgumentException("character");
        }
        int mark = url.indexOf("://");
        if (mark < 0) throw new IllegalArgumentException("scheme");
        String scheme = url.substring(0, mark).toLowerCase(Locale.ROOT);
        boolean secure = scheme.equals(safe);
        if (!secure && !scheme.equals(plain)) throw new IllegalArgumentException("scheme");
        String rest = url.substring(mark + 3);
        int hash = rest.indexOf('#');
        if (hash >= 0) rest = rest.substring(0, hash);
        int end = 0;
        while (end < rest.length() && rest.charAt(end) != '/' && rest.charAt(end) != '?') end++;
        String authority = rest.substring(0, end);
        String path = rest.substring(end);
        if (!path.startsWith("/")) path = "/" + path;
        if (authority.indexOf('@') >= 0) throw new IllegalArgumentException("user");
        String host;
        String port = "";
        if (authority.startsWith("[")) {
            int close = authority.indexOf(']');
            if (close < 0) throw new IllegalArgumentException("host");
            host = authority.substring(1, close);
            if (!host.matches("[0-9a-fA-F:.]+") || host.indexOf(':') < 0) throw new IllegalArgumentException("host");
            String after = authority.substring(close + 1);
            if (!after.isEmpty() && !after.startsWith(":")) throw new IllegalArgumentException("host");
            if (!after.isEmpty()) port = after.substring(1);
        } else {
            int colon = authority.indexOf(':');
            host = colon < 0 ? authority : authority.substring(0, colon);
            if (colon >= 0) port = authority.substring(colon + 1);
            if (!host.matches("[0-9a-zA-Z._-]+")) throw new IllegalArgumentException("host");
        }
        int number = secure ? 443 : 80;
        if (!port.isEmpty()) {
            if (!port.matches("[0-9]{1,5}")) throw new IllegalArgumentException("port");
            number = Integer.parseInt(port);
            if (number < 1 || number > 65535) throw new IllegalArgumentException("port");
        }
        return new Target(secure, host, number, path);
    }

    /** The addresses that may be connected to, in the order given. */
    public static List<InetAddress> allowed(InetAddress[] resolved, boolean secure) throws Insecure {
        List<InetAddress> out = new ArrayList<>();
        for (InetAddress address : resolved) {
            if (secure || isPrivate(address)) out.add(address);
        }
        if (out.isEmpty()) throw new Insecure();
        return out;
    }

    /** Loopback, RFC 1918, 100.64/10, link-local and unique-local addresses. */
    public static boolean isPrivate(InetAddress address) {
        byte[] b = address.getAddress();
        if (address instanceof Inet4Address) {
            int first = b[0] & 0xff;
            int second = b[1] & 0xff;
            return first == 127 || first == 10
                    || (first == 172 && second >= 16 && second <= 31)
                    || (first == 192 && second == 168)
                    || (first == 100 && second >= 64 && second <= 127)
                    || (first == 169 && second == 254);
        }
        return address.isLoopbackAddress() || address.isLinkLocalAddress() || (b[0] & 0xfe) == 0xfc;
    }
}
