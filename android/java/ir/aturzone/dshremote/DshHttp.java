package ir.aturzone.dshremote;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

/**
 * Native HTTP transport for one DSH server: cookie jar, redirects and the JSON RPC envelope.
 * Pure Java, no Android classes, so it runs in host tests. Does not log URLs, bodies or cookies.
 *
 * <p>Requests go only to the host of the base address. When an http server redirects to https on that host, the base
 * moves to https for the life of this object, and later http links to the server are sent over https. The owner should
 * save {@link #secureBase()} and use it as the address from then on.
 */
final class DshHttp {
    static final int CONNECT_TIMEOUT_MS = 10_000;
    static final int READ_TIMEOUT_MS = 30_000;
    static final int MAX_BODY_BYTES = 16 * 1024 * 1024;
    static final String USER_AGENT = "DSHRemote/0.0.4";
    private static final int MAX_REDIRECTS = 8;

    static final class DshException extends Exception {
        final String code;
        final int status;
        final boolean transport;

        DshException(String code, int status, boolean transport, String message) {
            super(message == null ? code : message);
            this.code = code;
            this.status = status;
            this.transport = transport;
        }
    }

    static final class Response {
        final int status;
        /** The address that answered, without a fragment. It can contain the query of a login link. */
        final String url;
        final String contentType;
        final byte[] body;
        /** The first scheme in WWW-Authenticate in lower case, such as {@code basic}, or an empty string. */
        final String authScheme;

        Response(int status, String url, String contentType, byte[] body, String authScheme) {
            this.status = status;
            this.url = url;
            this.contentType = contentType;
            this.body = body;
            this.authScheme = authScheme;
        }

        String text() { return new String(body, StandardCharsets.UTF_8); }
    }

    private volatile URI base;
    /** The port that served http before the move to https, or -1. */
    private volatile int plainPort = -1;
    private final SSLSocketFactory tls;
    private final CookieJar cookies;

    DshHttp(String baseUrl, File cookieFile) throws DshException { this(baseUrl, cookieFile, null); }

    /** {@code tls} replaces the platform's trusted certificates; null uses them. Host names are always checked. */
    DshHttp(String baseUrl, File cookieFile, SSLSocketFactory tls) throws DshException {
        try {
            String value = baseUrl == null ? "" : clean(baseUrl.trim());
            if (value.isEmpty()) throw new IllegalArgumentException("empty base");
            URI parsed = URI.create(value);
            if (parsed.getScheme() == null || parsed.getHost() == null) throw new IllegalArgumentException("no host");
            String scheme = parsed.getScheme().toLowerCase(Locale.ROOT);
            if (!scheme.equals("http") && !scheme.equals("https")) throw new IllegalArgumentException("bad scheme");
            String path = parsed.getRawPath() == null ? "/" : parsed.getRawPath();
            if (!path.endsWith("/")) path += "/";
            this.base = URI.create(scheme + "://" + parsed.getRawAuthority() + path);
            this.tls = tls;
            this.cookies = new CookieJar(cookieFile, scheme.equals("https"));
        } catch (RuntimeException invalid) {
            throw new DshException("address/invalid", 0, false, "Invalid server address");
        }
    }

    URI baseUri() { return base; }

    /** The https address that the server moved to, or an empty string when it did not move. */
    String secureBase() {
        URI current = base;
        return plainPort != -1 && current.getScheme().equals("https") ? current.toString() : "";
    }

    SSLSocketFactory tls() { return tls; }

    String origin() {
        URI current = base;
        String scheme = current.getScheme();
        String host = current.getHost();
        int port = current.getPort();
        boolean defaultPort = (scheme.equals("http") && port == 80) || (scheme.equals("https") && port == 443);
        String authority = host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
        return scheme + "://" + authority + (port == -1 || defaultPort ? "" : ":" + port);
    }

    /** Resolve a relative API path against the server's base URL, keeping its path prefix. */
    URI resolve(String path) throws DshException {
        try {
            String cleaned = clean(path);
            if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) return URI.create(cleaned);
            return base.resolve(cleaned.startsWith("/") ? cleaned.substring(1) : cleaned);
        } catch (RuntimeException bad) {
            throw new DshException("address/invalid", 0, false, "Invalid URL");
        }
    }

    /** Percent-encode the characters that browsers accept in an address and {@link URI} does not. */
    static String clean(String url) {
        StringBuilder out = new StringBuilder(url.length() + 16);
        for (int i = 0; i < url.length(); ) {
            int c = url.codePointAt(i);
            i += Character.charCount(c);
            boolean escape = c <= 0x20 || c >= 0x7F || "\"<>\\^`{|}".indexOf(c) >= 0
                    || (c == '%' && !(i + 1 < url.length() && Character.digit(url.charAt(i), 16) >= 0
                            && Character.digit(url.charAt(i + 1), 16) >= 0));
            if (!escape) { out.append((char) c); continue; }
            for (byte b : new String(Character.toChars(c)).getBytes(StandardCharsets.UTF_8)) {
                out.append('%').append(Character.toUpperCase(Character.forDigit((b >> 4) & 0xF, 16)))
                        .append(Character.toUpperCase(Character.forDigit(b & 0xF, 16)));
            }
        }
        return out.toString();
    }

    /**
     * Check that a request may go to this address, and return the address to use. Cookies and request bodies never
     * leave the base host. Once the base is https, an http address of the same server is changed to https. A redirect
     * may move from http to https on any port of the host.
     */
    private URI allowTarget(URI target, boolean redirect) throws DshException {
        URI current = base;
        String scheme = target.getScheme() == null ? "" : target.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) throw new DshException("network/bad-scheme", 0, true, "Unsupported scheme");
        String host = target.getHost();
        if (host == null || !host.equalsIgnoreCase(current.getHost())) throw new DshException("network/cross-origin", 0, true, "Refused another host");
        boolean secure = current.getScheme().equals("https");
        int basePort = effectivePort(current);
        int port = effectivePort(target);
        if (secure && scheme.equals("http")) {
            if (port != plainPort && port != basePort && !(port == 80 && basePort == 443)) {
                throw new DshException("network/downgrade", 0, true, "Refused https downgrade");
            }
            return withOrigin(target, current);
        }
        if (!secure && scheme.equals("https") && redirect) return target;
        if (!scheme.equals(current.getScheme()) || basePort != port) {
            throw new DshException("network/cross-origin", 0, true, "Refused another origin");
        }
        return target;
    }

    /** The path and query of {@code target} at the scheme, host and port of {@code origin}. */
    private static URI withOrigin(URI target, URI origin) {
        String path = target.getRawPath() == null || target.getRawPath().isEmpty() ? "/" : target.getRawPath();
        return URI.create(origin.getScheme() + "://" + origin.getHost() + (origin.getPort() == -1 ? "" : ":" + origin.getPort())
                + path + (target.getRawQuery() == null ? "" : "?" + target.getRawQuery()));
    }

    /** Move the base to https after an https address of this server has answered. */
    private void upgrade(URI answered) {
        URI current = base;
        if (!current.getScheme().equals("http") || !"https".equalsIgnoreCase(answered.getScheme())) return;
        int port = effectivePort(answered);
        URI moved = URI.create("https://" + current.getHost() + (port == 443 ? "" : ":" + port) + current.getRawPath());
        plainPort = effectivePort(current);
        base = moved;
    }

    private static int effectivePort(URI u) {
        int port = u.getPort();
        if (port != -1) return port;
        return "https".equalsIgnoreCase(u.getScheme()) ? 443 : 80;
    }

    /** GET a relative path or absolute URL, following redirects and keeping cookies. */
    Response get(String path) throws DshException {
        return request("GET", resolve(path).toString(), null, null, true);
    }

    /** GET an absolute login link, following redirects and capturing any cookie the server sets. */
    Response open(String absoluteUrl) throws DshException {
        return request("GET", absoluteUrl, null, null, true);
    }

    /** POST a sign-in form and follow redirects. The answer keeps its body for every status. */
    Response postForm(String path, Map<String, String> fields) throws DshException {
        StringBuilder body = new StringBuilder();
        for (Map.Entry<String, String> e : fields.entrySet()) {
            if (body.length() > 0) body.append('&');
            body.append(encode(e.getKey())).append('=').append(encode(e.getValue() == null ? "" : e.getValue()));
        }
        // Buffered, because HttpURLConnection drops the body of a 401 answer to a streamed request.
        return exchange("POST", resolve(path).toString(), "application/x-www-form-urlencoded",
                body.toString().getBytes(StandardCharsets.UTF_8), true, true);
    }

    /** POST a plain-text body without following redirects; used by DSH QR login redemption. */
    Response postText(String url, String text) throws DshException {
        return request("POST", url, "text/plain", (text == null ? "" : text).getBytes(StandardCharsets.UTF_8), false);
    }

    Response postJson(String path, String json) throws DshException {
        return request("POST", resolve(path).toString(), "application/json",
                json.getBytes(StandardCharsets.UTF_8), false);
    }

    /**
     * Call one unary DSH RPC and return its value. Failure codes: {@code auth/sign-in}, {@code auth/basic},
     * {@code auth/forbidden}, {@code http/<status>}, {@code network/<reason>}, {@code rpc/<reason>}, or the DSH error
     * code with {@code transport} false. After a network failure it is unknown whether DSH ran the call.
     */
    Object rpc(String method, Map<String, Object> args) throws DshException {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("type", "client-request");
        request.put("rpcId", UUID.randomUUID().toString());
        request.put("method", method);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("args", args == null ? new LinkedHashMap<String, Object>() : args);
        request.put("payload", payload);
        Response response = postJson("api/" + method, Json.write(request));
        if (response.status < 200 || response.status >= 300) throw refused(response.status, response.authScheme);
        String text = response.text();
        Object parsed;
        try {
            parsed = Json.parse(text, Json.DEFAULT_MAX_DEPTH, MAX_BODY_BYTES);
        } catch (Json.ParseException bad) {
            // A gateway can answer an API request with its sign-in page and status 200.
            if (DshLogin.parseForm(text, response.url) != null) throw refused(401, "");
            throw new DshException("rpc/bad-json", response.status, true, "Malformed response");
        }
        Map<?, ?> envelope = Json.map(parsed);
        if (envelope == null || !"server-response".equals(envelope.get("type"))
                || !request.get("rpcId").equals(envelope.get("rpcId"))) {
            throw new DshException("rpc/bad-envelope", response.status, true, "Unexpected response envelope");
        }
        Map<?, ?> result = Json.map(envelope.get("result"));
        if (result == null) throw new DshException("rpc/bad-envelope", response.status, true, "Missing result");
        if (Json.booleanValue(result.get("ok"), false)) return result.get("value");
        Map<?, ?> error = Json.map(result.get("error"));
        String code = error == null ? "rpc/error" : Json.string(error.get("code"));
        String message = error == null ? "RPC failed" : Json.string(error.get("message"));
        throw new DshException(code == null ? "rpc/error" : code, response.status, false,
                message == null ? "RPC failed" : message);
    }

    /**
     * The failure for an API request or WebSocket upgrade that was answered with this status. A redirect counts as
     * sign-in, because the API itself never redirects.
     */
    static DshException refused(int status, String authScheme) {
        if (status == 401 && !authScheme.isEmpty()) {
            return new DshException("auth/basic", status, true, "Unsupported sign-in method");
        }
        if (status == 401 || isRedirect(status)) return new DshException("auth/sign-in", status, true, "Sign-in required");
        if (status == 403) return new DshException("auth/forbidden", status, true, "Access refused");
        return new DshException("http/" + status, status, true, "HTTP " + status);
    }

    Object rpc(String method) throws DshException { return rpc(method, new LinkedHashMap<String, Object>()); }

    /** Requests one resource and returns the final response after redirects. */
    Response request(String method, String urlText, String contentType, byte[] body, boolean followRedirects) throws DshException {
        return exchange(method, urlText, contentType, body, followRedirects, false);
    }

    /**
     * {@code buffered} keeps the body of an error answer. The platform can then send the request again by itself when
     * a reused connection fails, so calls that must run once are streamed.
     */
    private Response exchange(String method, String urlText, String contentType, byte[] body,
            boolean followRedirects, boolean buffered) throws DshException {
        String next = urlText;
        for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
            HttpURLConnection connection = null;
            try {
                URI target;
                try {
                    target = URI.create(clean(next));
                } catch (RuntimeException bad) {
                    throw new DshException("network/bad-url", 0, true, "Invalid URL");
                }
                target = allowTarget(target, redirects > 0);
                String current = target.toString();
                if (target.getRawFragment() != null) current = current.substring(0, current.indexOf('#'));
                connection = (HttpURLConnection) new URL(current).openConnection();
                if (tls != null && connection instanceof HttpsURLConnection) {
                    ((HttpsURLConnection) connection).setSSLSocketFactory(tls);
                }
                connection.setInstanceFollowRedirects(false);
                connection.setUseCaches(false);
                connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
                connection.setReadTimeout(READ_TIMEOUT_MS);
                connection.setRequestMethod(method);
                connection.setRequestProperty("User-Agent", USER_AGENT);
                connection.setRequestProperty("Accept", "application/json, text/html;q=0.9, */*;q=0.5");
                connection.setRequestProperty("Accept-Encoding", "identity");
                String cookieHeader = cookies.header(target, System.currentTimeMillis());
                if (!cookieHeader.isEmpty()) connection.setRequestProperty("Cookie", cookieHeader);
                if (contentType != null) connection.setRequestProperty("Content-Type", contentType);
                if (body != null) {
                    connection.setDoOutput(true);
                    if (!buffered) connection.setFixedLengthStreamingMode(body.length);
                    try (OutputStream out = connection.getOutputStream()) {
                        out.write(body);
                    }
                }
                int status = connection.getResponseCode();
                if (status < 100) throw new IOException("not an HTTP answer");
                upgrade(target);
                captureCookies(connection, target);
                String authScheme = authScheme(connection.getHeaderField("WWW-Authenticate"));
                String location = connection.getHeaderField("Location");
                if (isRedirect(status) && location != null && !location.isEmpty()) {
                    if (!followRedirects) return new Response(status, current, connection.getContentType(), new byte[0], authScheme);
                    try {
                        next = new URL(new URL(current), clean(location)).toString();
                    } catch (IOException | RuntimeException bad) {
                        throw new DshException("network/bad-redirect", 0, true, "Bad redirect");
                    }
                    if (status == 303 || ((status == 301 || status == 302) && method.equals("POST"))) {
                        method = "GET";
                        body = null;
                        contentType = null;
                    }
                    continue;
                }
                byte[] responseBody = readBody(status >= 400 ? connection.getErrorStream() : connection.getInputStream());
                return new Response(status, current, connection.getContentType(), responseBody, authScheme);
            } catch (IOException failed) {
                throw new DshException("network/" + failureCode(failed), 0, true,
                        "Network " + failed.getClass().getSimpleName());
            } catch (RuntimeException bad) {
                throw new DshException("network/bad-url", 0, true, "Invalid URL");
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
        throw new DshException("network/redirect-loop", 0, true, "Too many redirects");
    }

    /** The first word of a WWW-Authenticate header in lower case. */
    static String authScheme(String header) {
        String value = header == null ? "" : header.trim();
        int end = 0;
        while (end < value.length() && value.charAt(end) != ' ' && value.charAt(end) != ',') end++;
        return value.substring(0, end).toLowerCase(Locale.ROOT);
    }

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private static String failureCode(IOException failed) {
        String name = failed.getClass().getSimpleName();
        return name.isEmpty() ? "error" : name;
    }

    private void captureCookies(HttpURLConnection connection, URI from) {
        Map<String, List<String>> headers = connection.getHeaderFields();
        if (headers == null) return;
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey() == null || !entry.getKey().equalsIgnoreCase("Set-Cookie") || entry.getValue() == null) continue;
            for (String value : entry.getValue()) cookies.capture(value, from, System.currentTimeMillis());
        }
    }

    private static byte[] readBody(InputStream stream) throws IOException, DshException {
        if (stream == null) return new byte[0];
        try (InputStream in = stream) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int total = 0;
            int n;
            while ((n = in.read(buffer)) != -1) {
                total += n;
                if (total > MAX_BODY_BYTES) throw new DshException("rpc/too-large", 0, true, "Response too large");
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    void clearCookies() { cookies.clear(); }

    /** The Cookie header for a request to the base address. Over http it leaves out Secure cookies. */
    String cookieHeader() { return cookies.header(base, System.currentTimeMillis()); }

    /** Import a browser Cookie header ("a=b; c=d") for the base address into the native jar. */
    void importCookieHeader(String header) { cookies.importHeader(header, base.getScheme().equals("https")); }
}
