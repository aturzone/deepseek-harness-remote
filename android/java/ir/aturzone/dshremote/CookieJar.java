package ir.aturzone.dshremote;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Cookies of one server, kept in a file that only the app can read. The jar holds host-only cookies: its owner must
 * use it for one host and never for a redirect to another one. Pure Java. No cookie value reaches an exception.
 *
 * <p>The file starts with {@link #HEADER}. Every other line is {@code name=value}, followed by tab-separated
 * attributes. A file without the header is from an earlier build and has only {@code name=value} lines.
 */
final class CookieJar {
    /** Set by a response to this app. */
    static final String NATIVE = "native";
    /** Copied from the WebView, which reports neither the path nor the attributes. */
    static final String WEBVIEW = "webview";

    private static final String HEADER = "#dsh-cookies-2";
    private static final int MAX_COOKIE_CHARS = 4096;
    private static final int MAX_COOKIES = 100;
    private static final DateTimeFormatter DASHED_DATE =
            DateTimeFormatter.ofPattern("EEE, dd-MMM-yyyy HH:mm:ss zzz", Locale.US);

    static final class Cookie {
        final String name;
        final String value;
        final String path;
        final boolean secure;
        final boolean httpOnly;
        /** Milliseconds since the epoch, or {@link Long#MAX_VALUE} for a cookie without an expiry. */
        final long expiresAt;
        final String source;

        Cookie(String name, String value, String path, boolean secure, boolean httpOnly, long expiresAt, String source) {
            this.name = name;
            this.value = value;
            this.path = path;
            this.secure = secure;
            this.httpOnly = httpOnly;
            this.expiresAt = expiresAt;
            this.source = source;
        }

        private boolean same(Cookie other) {
            return name.equals(other.name) && value.equals(other.value) && path.equals(other.path)
                    && secure == other.secure && httpOnly == other.httpOnly && expiresAt == other.expiresAt
                    && source.equals(other.source);
        }
    }

    private final File file;
    private final List<Cookie> cookies = new ArrayList<>();

    /** Load the file if there is one. {@code secureBase} is the {@code secure} value for cookies from an old file. */
    CookieJar(File file, boolean secureBase) {
        this.file = file;
        load(secureBase);
    }

    /**
     * Apply one Set-Cookie header of a response from {@code from}. As in RFC 6265, Max-Age wins over Expires. As in
     * browsers, a response over http can neither set a Secure cookie nor replace one.
     */
    synchronized void capture(String setCookie, URI from, long nowMs) {
        if (setCookie == null) return;
        String[] parts = setCookie.split(";");
        int eq = parts[0].indexOf('=');
        if (eq <= 0) return;
        String name = parts[0].substring(0, eq).trim();
        String value = parts[0].substring(eq + 1).trim();
        if (!valid(name, value)) return;
        String path = null;
        boolean secure = false;
        boolean httpOnly = false;
        Long maxAge = null;
        Long expires = null;
        for (int i = 1; i < parts.length; i++) {
            int at = parts[i].indexOf('=');
            String key = (at < 0 ? parts[i] : parts[i].substring(0, at)).trim().toLowerCase(Locale.ROOT);
            String text = at < 0 ? "" : parts[i].substring(at + 1).trim();
            switch (key) {
                case "secure": secure = true; break;
                case "httponly": httpOnly = true; break;
                case "path": path = text; break;
                case "max-age": maxAge = seconds(text, maxAge); break;
                case "expires": expires = date(text, expires); break;
                default: break;
            }
        }
        boolean overTls = isTls(from);
        if (secure && !overTls) return;
        if (path == null || !path.startsWith("/") || hasControl(path)) path = defaultPath(from);
        long expiresAt = Long.MAX_VALUE;
        if (maxAge != null) {
            if (maxAge <= 0) expiresAt = 0;
            else if (maxAge < (Long.MAX_VALUE - nowMs) / 1000) expiresAt = nowMs + maxAge * 1000;
        } else if (expires != null) expiresAt = expires;

        List<Cookie> next = new ArrayList<>();
        for (Cookie old : cookies) {
            // The path of an imported cookie is unknown, so a new cookie with the same name replaces it.
            boolean replaced = old.name.equals(name) && (old.path.equals(path) || old.source.equals(WEBVIEW));
            if (replaced && old.secure && !overTls) return;
            if (!replaced) next.add(old);
        }
        boolean gone = expiresAt <= nowMs || value.isEmpty() || value.equals("\"\"");
        if (!gone) next.add(new Cookie(name, value, path, secure, httpOnly, expiresAt, NATIVE));
        replace(next);
    }

    /** Add cookies from a browser Cookie header such as {@code a=b; c=d}. A cookie the jar already holds is kept. */
    synchronized void importHeader(String header, boolean secure) {
        if (header == null) return;
        List<Cookie> next = new ArrayList<>(cookies);
        for (String part : header.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String name = part.substring(0, eq).trim();
            String value = part.substring(eq + 1).trim();
            if (value.isEmpty() || !valid(name, value)) continue;
            boolean known = false;
            for (Cookie old : next) known |= old.name.equals(name) && old.value.equals(value);
            if (known) continue;
            next.removeIf(old -> old.name.equals(name));
            next.add(new Cookie(name, value, "/", secure, false, Long.MAX_VALUE, WEBVIEW));
        }
        replace(next);
    }

    /** The Cookie header for a request to this address: longer paths first, then the order of arrival. */
    synchronized String header(URI target, long nowMs) {
        boolean tls = isTls(target);
        String path = target.getRawPath() == null || target.getRawPath().isEmpty() ? "/" : target.getRawPath();
        List<Cookie> sent = new ArrayList<>();
        for (Cookie cookie : cookies) {
            if (cookie.expiresAt > nowMs && (tls || !cookie.secure) && covers(cookie.path, path)) sent.add(cookie);
        }
        sent.sort((a, b) -> Integer.compare(b.path.length(), a.path.length()));
        StringBuilder out = new StringBuilder();
        for (Cookie cookie : sent) {
            if (out.length() > 0) out.append("; ");
            out.append(cookie.name).append('=').append(cookie.value);
        }
        return out.toString();
    }

    synchronized List<Cookie> snapshot() { return new ArrayList<>(cookies); }

    /** Forget every cookie and delete the file. */
    synchronized void clear() {
        cookies.clear();
        if (file == null) return;
        // If the file cannot be deleted, an empty one replaces it.
        if (file.exists() && !file.delete()) save();
    }

    private void replace(List<Cookie> next) {
        while (next.size() > MAX_COOKIES) next.remove(0);
        boolean changed = next.size() != cookies.size();
        for (int i = 0; !changed && i < next.size(); i++) changed = !next.get(i).same(cookies.get(i));
        if (!changed) return;
        cookies.clear();
        cookies.addAll(next);
        save();
    }

    private static boolean isTls(URI uri) { return "https".equalsIgnoreCase(uri.getScheme()); }

    private static boolean valid(String name, String value) {
        if (name.isEmpty() || name.startsWith("#") || name.length() + value.length() > MAX_COOKIE_CHARS) return false;
        if (hasControl(name) || hasControl(value)) return false;
        return name.indexOf(' ') < 0;
    }

    private static boolean hasControl(String text) {
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) < 0x20 || text.charAt(i) == 0x7F) return true;
        return false;
    }

    private static Long seconds(String text, Long otherwise) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException invalid) {
            return otherwise;
        }
    }

    private static Long date(String text, Long otherwise) {
        for (DateTimeFormatter format : new DateTimeFormatter[] {DateTimeFormatter.RFC_1123_DATE_TIME, DASHED_DATE}) {
            try {
                return ZonedDateTime.parse(text, format).toInstant().toEpochMilli();
            } catch (RuntimeException otherFormat) {
                // Try the next format; a date in no known format is ignored, as RFC 6265 requires.
            }
        }
        return otherwise;
    }

    /** The directory of the request path (RFC 6265 section 5.1.4). */
    private static String defaultPath(URI from) {
        String path = from.getRawPath();
        int slash = path == null ? -1 : path.lastIndexOf('/');
        return slash <= 0 ? "/" : path.substring(0, slash);
    }

    private static boolean covers(String cookiePath, String path) {
        if (!path.startsWith(cookiePath)) return false;
        return path.length() == cookiePath.length() || cookiePath.endsWith("/") || path.charAt(cookiePath.length()) == '/';
    }

    private void load(boolean secureBase) {
        if (file == null || !file.isFile()) return;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            boolean current = false;
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.equals(HEADER)) { current = true; continue; }
                Cookie cookie = current ? decode(line) : decodeOld(line, secureBase);
                if (cookie != null) cookies.add(cookie);
            }
        } catch (IOException unreadable) {
            // Without the file the user signs in again.
            cookies.clear();
        }
    }

    private static Cookie decodeOld(String line, boolean secure) {
        int eq = line.indexOf('=');
        if (eq <= 0 || !valid(line.substring(0, eq), line.substring(eq + 1))) return null;
        return new Cookie(line.substring(0, eq), line.substring(eq + 1), "/", secure, false, Long.MAX_VALUE, WEBVIEW);
    }

    private static String encode(Cookie cookie) {
        return cookie.name + "=" + cookie.value + "\t" + cookie.path + "\t" + (cookie.secure ? "secure" : "-")
                + "\t" + (cookie.httpOnly ? "httponly" : "-") + "\t" + cookie.expiresAt + "\t" + cookie.source;
    }

    private static Cookie decode(String line) {
        String[] fields = line.split("\t", -1);
        int eq = line.indexOf('=');
        if (fields.length != 6 || eq <= 0 || eq >= fields[0].length()) return null;
        try {
            return new Cookie(fields[0].substring(0, eq), fields[0].substring(eq + 1), fields[1],
                    fields[2].equals("secure"), fields[3].equals("httponly"), Long.parseLong(fields[4]),
                    fields[5].equals(WEBVIEW) ? WEBVIEW : NATIVE);
        } catch (NumberFormatException damaged) {
            return null;
        }
    }

    /** Write a second file and rename it over the first, so that a crash leaves one complete file. */
    private void save() {
        if (file == null) return;
        File parent = file.getParentFile();
        if (parent != null) parent.mkdirs();
        File temp = new File(file.getPath() + ".tmp");
        try {
            try (FileOutputStream out = new FileOutputStream(temp)) {
                try {
                    Files.setPosixFilePermissions(temp.toPath(), PosixFilePermissions.fromString("rw-------"));
                } catch (UnsupportedOperationException noPosix) {
                    // The app's private directory already keeps other apps out.
                }
                StringBuilder text = new StringBuilder(HEADER).append('\n');
                for (Cookie cookie : cookies) text.append(encode(cookie)).append('\n');
                out.write(text.toString().getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failed) {
            // The cookies stay usable in memory; the file keeps its previous content.
            temp.delete();
        }
    }
}
