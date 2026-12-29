package ir.aturzone.dshremote;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Native HTTP transport for one DSH server: cookie jar, redirects and the JSON RPC envelope.
 * Pure Java, no Android classes, so it runs in host tests. Does not log URLs, bodies or cookies.
 */
final class DshHttp {
    static final int CONNECT_TIMEOUT_MS = 10_000;
    static final int READ_TIMEOUT_MS = 30_000;
    static final int MAX_BODY_BYTES = 16 * 1024 * 1024;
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
        final String url;
        final String contentType;
        final byte[] body;

        Response(int status, String url, String contentType, byte[] body) {
            this.status = status;
            this.url = url;
            this.contentType = contentType;
            this.body = body;
        }

        String text() { return new String(body, StandardCharsets.UTF_8); }
    }

    private URI base;
    private final CookieJar cookies;

    DshHttp(String baseUrl, File cookieFile) throws DshException {
        try {
            String value = baseUrl == null ? "" : baseUrl.trim();
            if (value.isEmpty()) throw new IllegalArgumentException("empty base");
            URI parsed = URI.create(value);
            if (parsed.getScheme() == null || parsed.getHost() == null) throw new IllegalArgumentException("no host");
            String scheme = parsed.getScheme().toLowerCase(java.util.Locale.ROOT);
            if (!scheme.equals("http") && !scheme.equals("https")) throw new IllegalArgumentException("bad scheme");
            String path = parsed.getRawPath() == null ? "/" : parsed.getRawPath();
            if (!path.endsWith("/")) path += "/";
            StringBuilder sb = new StringBuilder();
            sb.append(scheme).append("://").append(parsed.getRawAuthority()).append(path);
            this.base = URI.create(sb.toString());
            this.cookies = new CookieJar(cookieFile);
        } catch (RuntimeException invalid) {
            throw new DshException("address/invalid", 0, false, "Invalid server address");
        }
    }

    URI baseUri() { return base; }

    String origin() {
        String scheme = base.getScheme();
        String host = base.getHost();
        int port = base.getPort();
        boolean defaultPort = (scheme.equals("http") && port == 80) || (scheme.equals("https") && port == 443);
        String authority = host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
        return scheme + "://" + authority + (port == -1 || defaultPort ? "" : ":" + port);
    }

    /** Resolve a relative API path against the server's base URL, keeping its path prefix. */
    URI resolve(String path) throws DshException {
        try {
            if (path.startsWith("http://") || path.startsWith("https://")) return URI.create(path);
            return base.resolve(path.startsWith("/") ? path.substring(1) : path);
        } catch (RuntimeException bad) {
            throw new DshException("address/invalid", 0, false, "Invalid URL");
        }
    }

    /** Cookies and request bodies never leave the base host; http->https upgrade on the same host is allowed. */
    private void allowTarget(URI target, boolean redirect) throws DshException {
        String scheme = target.getScheme() == null ? "" : target.getScheme().toLowerCase(java.util.Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) throw new DshException("network/bad-scheme", 0, true, "Unsupported scheme");
        String host = target.getHost();
        if (host == null || !host.equalsIgnoreCase(base.getHost())) throw new DshException("network/cross-origin", 0, true, "Refused another host");
        int bp = effectivePort(base), tp = effectivePort(target);
        boolean upgrade = base.getScheme().equalsIgnoreCase("http") && scheme.equals("https") && redirect;
        if (upgrade) {
            try {
                base = new URI("https", null, base.getHost(), tp == 443 ? -1 : tp, base.getPath(), null, null);
            } catch (Exception impossible) { throw new DshException("network/bad-url", 0, true, "Bad upgrade"); }
            return;
        }
        if (!scheme.equalsIgnoreCase(base.getScheme()) || bp != tp) {
            throw new DshException("network/cross-origin", 0, true, "Refused another origin");
        }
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

    Response postForm(String path, Map<String, String> fields) throws DshException {
        StringBuilder body = new StringBuilder();
        for (Map.Entry<String, String> e : fields.entrySet()) {
            if (body.length() > 0) body.append('&');
            body.append(encode(e.getKey())).append('=').append(encode(e.getValue() == null ? "" : e.getValue()));
        }
        return request("POST", resolve(path).toString(), "application/x-www-form-urlencoded",
                body.toString().getBytes(StandardCharsets.UTF_8), true);
    }

    /** POST a plain-text body without following redirects; used by DSH QR login redemption. */
    Response postText(String url, String text) throws DshException {
        return request("POST", url, "text/plain", (text == null ? "" : text).getBytes(StandardCharsets.UTF_8), false);
    }

    Response postJson(String path, String json) throws DshException {
        return request("POST", resolve(path).toString(), "application/json",
                json.getBytes(StandardCharsets.UTF_8), false);
    }

    /** Call one unary DSH RPC and return its value. Throws DshException for transport or business errors. */
    Object rpc(String method, Map<String, Object> args) throws DshException {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("type", "client-request");
        request.put("rpcId", UUID.randomUUID().toString());
        request.put("method", method);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("args", args == null ? new LinkedHashMap<String, Object>() : args);
        request.put("payload", payload);
        Response response = postJson("api/" + method, Json.write(request));
        if (response.status == 401 || response.status == 403 || response.status == 404 || response.status >= 500) {
            throw new DshException("http/" + response.status, response.status, true, "HTTP " + response.status);
        }
        if (response.status < 200 || response.status >= 300) {
            throw new DshException("http/" + response.status, response.status, true, "HTTP " + response.status);
        }
        try {
            if (response.status >= 300 && response.status < 400)
                throw new DshException("auth/sign-in", response.status, true, "Sign-in required");
        } catch (RuntimeException ignored) { }
        Object parsed;
        try {
            parsed = Json.parse(response.text(), Json.DEFAULT_MAX_DEPTH, 6_000_000);
        } catch (Json.ParseException bad) {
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

    Object rpc(String method) throws DshException { return rpc(method, new LinkedHashMap<String, Object>()); }

    /** Requests one resource and returns the final response after redirects. */
    Response request(String method, String urlText, String contentType, byte[] body, boolean followRedirects) throws DshException {
        String current = urlText;
        String currentMethod = method;
        byte[] currentBody = body;
        for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
            HttpURLConnection connection = null;
            try {
                URI target;
                try { target = URI.create(current); } catch (RuntimeException bad) {
                    throw new DshException("network/bad-url", 0, true, "Invalid URL");
                }
                allowTarget(target, redirects > 0);
                if (redirects > 0) current = target.toString();
                connection = (HttpURLConnection) new URL(current).openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
                connection.setReadTimeout(READ_TIMEOUT_MS);
                connection.setRequestMethod(currentMethod);
                connection.setRequestProperty("User-Agent", "DSHRemote/0.0.4");
                connection.setRequestProperty("Accept", "application/json, text/html;q=0.9, */*;q=0.5");
                connection.setRequestProperty("Accept-Encoding", "identity");
                String cookieHeader = cookies.header();
                if (!cookieHeader.isEmpty()) connection.setRequestProperty("Cookie", cookieHeader);
                if (contentType != null) connection.setRequestProperty("Content-Type", contentType);
                if (currentBody != null && !currentMethod.equals("GET")) {
                    connection.setDoOutput(true);
                    connection.setFixedLengthStreamingMode(currentBody.length);
                    try (OutputStream out = connection.getOutputStream()) {
                        out.write(currentBody);
                    }
                }
                int status = connection.getResponseCode();
                captureCookies(connection);
                String location = connection.getHeaderField("Location");
                if (isRedirect(status) && location != null && !location.isEmpty()) {
                    if (!followRedirects) return new Response(status, current, connection.getContentType(), new byte[0]);
                    String next;
                    try { next = new URL(new URL(current), location).toString(); } catch (IOException | RuntimeException bad) {
                        throw new DshException("network/bad-redirect", 0, true, "Bad redirect");
                    }
                    URI nextUri;
                    try { nextUri = URI.create(next); } catch (RuntimeException bad) {
                        throw new DshException("network/bad-redirect", 0, true, "Bad redirect");
                    }
                    allowTarget(nextUri, true);
                    if (base.getScheme().equalsIgnoreCase("https") && !nextUri.getScheme().equalsIgnoreCase("https")) {
                        throw new DshException("network/downgrade", 0, true, "Refused https downgrade");
                    }
                    current = next;
                    if (status == 303 || ((status == 301 || status == 302) && currentMethod.equals("POST"))) {
                        currentMethod = "GET";
                        currentBody = null;
                        contentType = null;
                    }
                    continue;
                }
                byte[] responseBody = readBody(status >= 400 ? connection.getErrorStream() : connection.getInputStream());
                return new Response(status, current, connection.getContentType(), responseBody);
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

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private static String failureCode(IOException failed) {
        String name = failed.getClass().getSimpleName();
        return name.isEmpty() ? "error" : name;
    }

    private void captureCookies(HttpURLConnection connection) {
        Map<String, List<String>> headers = connection.getHeaderFields();
        if (headers == null) return;
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey() == null || !entry.getKey().equalsIgnoreCase("Set-Cookie") || entry.getValue() == null) continue;
            for (String value : entry.getValue()) cookies.capture(value);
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
    String cookieHeader() { return cookies.header(); }

    /** Import a browser Cookie header ("a=b; c=d") into the native jar; values are re-persisted. */
    void importCookieHeader(String header) {
        if (header == null || header.isEmpty()) return;
        for (String part : header.split(";")) {
            String item = part.trim();
            int eq = item.indexOf('=');
            if (eq <= 0 || eq == item.length() - 1) continue;
            String name = item.substring(0, eq).trim();
            String value = item.substring(eq + 1).trim();
            if (name.isEmpty() || value.isEmpty()) continue;
            if (name.indexOf(' ') >= 0 || name.indexOf('\t') >= 0 || name.indexOf('\r') >= 0 || name.indexOf('\n') >= 0) continue;
            cookies.put(name, value);
        }
    }

    /** Minimal single-origin cookie jar, persisted as name=value lines with owner-only permissions. */
    static final class CookieJar {
        private final File file;
        private final Map<String, String> values = new LinkedHashMap<>();

        CookieJar(File file) {
            this.file = file;
            load();
        }

        synchronized void capture(String setCookie) {
            if (setCookie == null) return;
            String first = setCookie.split(";", 2)[0].trim();
            int eq = first.indexOf('=');
            if (eq <= 0) return;
            String name = first.substring(0, eq).trim();
            String value = first.substring(eq + 1).trim();
            if (name.isEmpty()) return;
            long now = System.currentTimeMillis();
            boolean expired = value.isEmpty() || value.equals("\"\"");
            String lower = setCookie.toLowerCase(java.util.Locale.ROOT);
            int maxAge = lower.indexOf("max-age=");
            if (maxAge >= 0) {
                String tail = lower.substring(maxAge + 8);
                int end = tail.indexOf(';');
                String number = (end >= 0 ? tail.substring(0, end) : tail).trim();
                try {
                    if (Long.parseLong(number) <= 0) expired = true;
                } catch (NumberFormatException ignored) { }
            }
            int expires = lower.indexOf("expires=");
            if (expires >= 0) {
                String tail = lower.substring(expires + 8);
                int end = tail.indexOf(';');
                String date = (end >= 0 ? tail.substring(0, end) : tail).trim();
                try {
                    long at = java.time.ZonedDateTime.parse(date, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
                            .toInstant().toEpochMilli();
                    if (at <= now) expired = true;
                } catch (RuntimeException ignored) { }
            }
            if (expired) values.remove(name); else values.put(name, value);
            save();
        }

        synchronized String header() {
            StringBuilder out = new StringBuilder();
            for (Map.Entry<String, String> e : values.entrySet()) {
                if (out.length() > 0) out.append("; ");
                out.append(e.getKey()).append('=').append(e.getValue());
            }
            return out.toString();
        }

        synchronized void put(String name, String value) {
            if (name == null || name.isEmpty() || value == null) return;
            values.put(name, value);
            save();
        }

        synchronized void clear() {
            values.clear();
            save();
        }

        private void load() {
            if (file == null || !file.isFile()) return;
            try (java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    int eq = line.indexOf('=');
                    if (eq > 0) values.put(line.substring(0, eq), line.substring(eq + 1));
                }
            } catch (IOException ignored) { }
        }

        private void save() {
            if (file == null) return;
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            File temp = new File(file.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temp)) {
                for (Map.Entry<String, String> e : values.entrySet()) {
                    out.write((e.getKey() + "=" + e.getValue() + "\n").getBytes(StandardCharsets.UTF_8));
                }
                out.getFD().sync();
            } catch (IOException failed) {
                temp.delete();
                return;
            }
            if (file.exists()) file.delete();
            if (!temp.renameTo(file)) temp.delete();
            try {
                java.nio.file.Files.setPosixFilePermissions(file.toPath(),
                        java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
            } catch (Exception ignored) { }
        }
    }
}
