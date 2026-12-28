package ir.aturzone.dshremote;

import java.net.IDN;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A DSH server address, with the login query or fragment of the entered link kept apart from the
 * address that may be saved. Uses no Android classes so that it can be tested on a plain JVM.
 */
final class ServerAddress {
    /** Why an input was rejected. */
    enum Problem { EMPTY, UNSUPPORTED_SCHEME, CREDENTIALS, INVALID }

    static final class InvalidAddressException extends Exception {
        final Problem problem;

        InvalidAddressException(Problem problem) {
            super(problem.name());
            this.problem = problem;
        }
    }

    private static final Pattern WEB_URL = Pattern.compile("(?i)https?://[^\\s<>\"'`]+");
    private static final Pattern ANY_SCHEME = Pattern.compile("(?i)[a-z][a-z0-9+.-]*://.*", Pattern.DOTALL);
    private static final Pattern HOST_NAME =
            Pattern.compile("(?i)[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?(\\.[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?)*\\.?");
    /** Zero-width and direction marks that chat apps add around copied text. */
    private static final Pattern INVISIBLE =
            Pattern.compile("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2069\\uFEFF]");

    final String scheme;
    /** Lower-case host; an IPv6 literal keeps its brackets. */
    final String host;
    /** Explicit port, or -1 for the default port of the scheme. */
    final int port;
    private final String path;
    private final String loginSuffix;

    private ServerAddress(String scheme, String host, int port, String path, String loginSuffix) {
        this.scheme = scheme;
        this.host = host;
        this.port = port;
        this.path = path;
        this.loginSuffix = loginSuffix;
    }

    /**
     * Find the address in pasted text: the first web URL, or the trimmed text when it contains none.
     * One URL that was wrapped over several lines is joined again.
     */
    static String extract(CharSequence text) {
        if (text == null) return "";
        String value = INVISIBLE.matcher(text).replaceAll("").trim();
        if (startsWithWebScheme(value)
                && value.indexOf("://") == value.lastIndexOf("://")
                && !value.matches("(?s).*[ \\t\\u00A0].*")) {
            return value.replaceAll("[\\r\\n]+", "");
        }
        Matcher url = WEB_URL.matcher(value);
        if (!url.find()) return value;
        boolean insideText = url.end() - url.start() < value.length();
        return insideText ? url.group().replaceAll("[).,;!\\]]+$", "") : url.group();
    }

    /**
     * Whether a scanned code contains an address that the app can open. The scheme is required, because any
     * product code could pass for a host name.
     */
    static boolean isScannable(String text) {
        String found = extract(text);
        if (!startsWithWebScheme(found)) return false;
        try {
            parse(found);
            return true;
        } catch (InvalidAddressException wrong) {
            return false;
        }
    }

    /** Parse an access address, login link, or host with an optional path; a missing scheme means https. */
    static ServerAddress parse(CharSequence input) throws InvalidAddressException {
        String value = extract(input);
        if (value.isEmpty()) throw new InvalidAddressException(Problem.EMPTY);
        boolean bare = !startsWithWebScheme(value);
        if (bare) {
            if (ANY_SCHEME.matcher(value).matches()) {
                throw new InvalidAddressException(Problem.UNSUPPORTED_SCHEME);
            }
            value = "https://" + value;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            // Browsers read a backslash as a slash, which would change the host that is contacted.
            if (c == '\\' || Character.isWhitespace(c) || Character.isISOControl(c)) throw invalid();
        }

        String scheme = value.substring(0, value.indexOf(':')).toLowerCase(Locale.ROOT);
        int start = scheme.length() + 3;
        int authorityEnd = firstOf(value, start, "/?#");
        int pathEnd = firstOf(value, authorityEnd, "?#");
        String authority = value.substring(start, authorityEnd);
        if (authority.indexOf('@') >= 0) throw new InvalidAddressException(Problem.CREDENTIALS);

        String host = authority;
        int port = -1;
        int colon = authority.startsWith("[")
                ? authority.indexOf(':', Math.max(authority.indexOf(']'), 0))
                : authority.indexOf(':');
        if (colon >= 0 && !(authority.startsWith("[") && authority.indexOf(']') < 0)) {
            host = authority.substring(0, colon);
            port = parsePort(authority.substring(colon + 1));
        }
        host = canonicalHost(host);
        String path = value.substring(authorityEnd, pathEnd);
        if (bare && port == -1 && path.replace("/", "").isEmpty()
                && host.indexOf('.') < 0 && !host.startsWith("[") && !host.equals("localhost")) {
            // One plain word is more likely a typing error than a host name on the local network.
            throw invalid();
        }
        if (port == defaultPort(scheme)) port = -1;
        return new ServerAddress(scheme, host, port, path.isEmpty() ? "/" : path, value.substring(pathEnd));
    }

    /** scheme://host[:port]/path without login query or fragment; the only form that may be saved. */
    String base() {
        return scheme + "://" + host + (port == -1 ? "" : ":" + port) + path;
    }

    /** The complete entered URL, which may contain a single-use login credential. */
    String entered() {
        return base() + loginSuffix;
    }

    /** Whether a URL host from WebView is this server's host, on any port. */
    boolean isServerHost(String otherHost) {
        if (otherHost == null || otherHost.isEmpty()) return false;
        try {
            return withoutTrailingDot(canonicalHost(otherHost)).equals(withoutTrailingDot(host));
        } catch (InvalidAddressException notAHost) {
            return false;
        }
    }

    /**
     * Whether a URL belongs to this server itself rather than to another service on the same host. An
     * address saved as http also covers the default https port, because servers commonly redirect there.
     */
    boolean isServerOrigin(String otherScheme, String otherHost, int otherPort) {
        if (!isServerHost(otherHost) || otherScheme == null) return false;
        String lower = otherScheme.toLowerCase(Locale.ROOT);
        int other = otherPort == -1 ? defaultPort(lower) : otherPort;
        int own = port == -1 ? defaultPort(scheme) : port;
        if (lower.equals(scheme)) return other == own;
        return scheme.equals("http") && own == 80 && lower.equals("https") && other == 443;
    }

    /** URL text without query and fragment, which can hold login credentials. */
    static String withoutLogin(String url) {
        return url == null ? "" : url.substring(0, firstOf(url, 0, "?#"));
    }

    /** Whether opening the URL again could replay a used DSH login. */
    static boolean isLoginLink(String url) {
        return url != null && url.matches("(?s)[^?#]*\\?([^#]*&)?(token|login)=.*");
    }

    private static boolean startsWithWebScheme(String value) {
        return value.regionMatches(true, 0, "https://", 0, 8) || value.regionMatches(true, 0, "http://", 0, 7);
    }

    private static int defaultPort(String scheme) {
        return scheme.equals("https") ? 443 : scheme.equals("http") ? 80 : -1;
    }

    private static int parsePort(String text) throws InvalidAddressException {
        if (!text.matches("[0-9]{1,5}")) throw invalid();
        int port = Integer.parseInt(text);
        if (port < 1 || port > 65535) throw invalid();
        return port;
    }

    private static String canonicalHost(String host) throws InvalidAddressException {
        boolean bracketed = host.startsWith("[") && host.endsWith("]");
        String literal = bracketed ? host.substring(1, host.length() - 1) : host;
        if (literal.indexOf(':') >= 0) {
            if (!literal.matches("[0-9A-Fa-f:.]+")) throw invalid();
            String canonical;
            try {
                // An address literal is parsed locally; no name is looked up.
                canonical = InetAddress.getByName(literal).getHostAddress();
            } catch (UnknownHostException malformed) {
                throw invalid();
            }
            // Java turns an IPv4-mapped literal into IPv4, which is not valid inside brackets.
            if (canonical.indexOf(':') < 0) throw invalid();
            return "[" + canonical + "]";
        }
        if (bracketed) throw invalid();
        String ascii;
        try {
            ascii = IDN.toASCII(host).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException malformed) {
            throw invalid();
        }
        if (ascii.length() > 253 || !HOST_NAME.matcher(ascii).matches()) throw invalid();
        return ascii;
    }

    private static String withoutTrailingDot(String host) {
        return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
    }

    private static int firstOf(String value, int from, String characters) {
        for (int i = from; i < value.length(); i++) {
            if (characters.indexOf(value.charAt(i)) >= 0) return i;
        }
        return value.length();
    }

    private static InvalidAddressException invalid() {
        return new InvalidAddressException(Problem.INVALID);
    }
}
