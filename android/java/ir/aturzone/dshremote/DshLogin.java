package ir.aturzone.dshremote;

import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Native login probing for DSH servers. It recognises a gateway password form, DSH's own sign-in or
 * pairing page, and the booted DSH application, then performs the gateway form post without a WebView.
 * Pure Java; contains no page content in errors or logs.
 */
final class DshLogin {
    enum State { READY, GATEWAY_FORM, DSH_LOGIN, PAIRING, ERROR }

    static final class Form {
        final String action;
        final String method;
        final String userField;
        final String passField;
        final Map<String, String> hidden;

        Form(String action, String method, String userField, String passField, Map<String, String> hidden) {
            this.action = action;
            this.method = method;
            this.userField = userField;
            this.passField = passField;
            this.hidden = hidden;
        }
    }

    static final class Result {
        final State state;
        final Form form;
        final String message;
        final String url;

        Result(State state, Form form, String message, String url) {
            this.state = state;
            this.form = form;
            this.message = message;
            this.url = url;
        }
    }

    private final DshHttp http;
    private Form gatewayForm;
    private String pendingEntry;

    DshLogin(DshHttp http) {
        this.http = http;
    }

    /** Load the entry address (or scanned login link) and decide which step is needed. */
    Result begin(String url) throws DshHttp.DshException {
        pendingEntry = url;
        String entry = url;
        int hash = url.indexOf('#');
        if (url.contains("login=qr") && hash > 0 && hash < url.length() - 1) {
            String token = url.substring(hash + 1);
            String endpoint = url.substring(0, hash);
            DshHttp.Response redeemed = http.postText(endpoint, token);
            if (redeemed.status == 410) return new Result(State.DSH_LOGIN, null, "login link expired or used", url);
            if (redeemed.status < 200 || redeemed.status >= 300) {
                return new Result(State.ERROR, null, "login link refused", url);
            }
            entry = endpoint;
        } else if (hash > 0) {
            entry = url.substring(0, hash);
        }
        DshHttp.Response response = http.open(entry);
        return analyze(response, entry);
    }

    /** Submit the gateway sign-in form; after success reopen the pending link if there was one. */
    Result loginGateway(String user, String password) throws DshHttp.DshException {
        if (gatewayForm == null) return new Result(State.ERROR, null, "no sign-in form", null);
        Map<String, String> fields = new LinkedHashMap<>(gatewayForm.hidden);
        if (gatewayForm.userField != null && !gatewayForm.userField.isEmpty()) fields.put(gatewayForm.userField, user == null ? "" : user);
        if (gatewayForm.passField != null) fields.put(gatewayForm.passField, password == null ? "" : password);
        DshHttp.Response response = http.postForm(gatewayForm.action, fields);
        Result result = analyze(response, gatewayForm.action);
        if (result.state == State.GATEWAY_FORM && pendingEntry != null && !pendingEntry.equals(gatewayForm.action)
                && response.status < 400) {
            // The gateway accepted the form but answered with its own page: follow the original link.
            DshHttp.Response again = http.open(pendingEntry);
            Result retried = analyze(again, pendingEntry);
            if (retried.state != State.GATEWAY_FORM) return retried;
            return new Result(retried.state, result.form, "sign in was not accepted", retried.url);
        }
        return result;
    }

    private Result analyze(DshHttp.Response response, String sourceUrl) throws DshHttp.DshException {
        String html = response.text();
        String lower = html.toLowerCase(Locale.ROOT);
        if (response.status == 401 || response.status == 403) {
            Form form = parseForm(html, response.url);
            if (form != null) {
                gatewayForm = form;
                return new Result(State.GATEWAY_FORM, form, "sign in required", response.url);
            }
            // DSH itself answers 401 text/plain when its own browser sign-in is still needed.
            return new Result(State.DSH_LOGIN, null, "sign in required", response.url);
        }
        if (response.status >= 400) {
            return new Result(State.ERROR, null, "http " + response.status, response.url);
        }
        if (looksBooted(html)) return new Result(State.READY, null, "", response.url);
        if (lower.contains("id=\"token-form\"") || lower.contains("id='token-form'") || lower.contains("id=token-form")
                || lower.contains("<dsh-device-pairing")) {
            // DSH's own login page has a token/pairing form, not the gateway password form.
            return new Result(State.DSH_LOGIN, null, "", response.url);
        }
        Form form = parseForm(html, response.url);
        if (form != null && form.passField != null) {
            gatewayForm = form;
            return new Result(State.GATEWAY_FORM, form, "", response.url);
        }
        if (lower.contains("request to pair") || lower.contains("connect to this host")
                || lower.contains("pairing request") || lower.contains("waiting for approval")) {
            return new Result(State.PAIRING, null, "", response.url);
        }
        if (lower.contains("login") || lower.contains("sign in") || lower.contains("token")) {
            return new Result(State.DSH_LOGIN, null, "", response.url);
        }
        return new Result(State.DSH_LOGIN, null, "unrecognised response", response.url);
    }

    static boolean looksBooted(String html) {
        if (html == null || html.isEmpty()) return false;
        String lower = html.toLowerCase(Locale.ROOT);
        return lower.contains("__dsh_boot__") || lower.contains("__dsh_") || lower.contains("assets/index-");
    }

    /** Parse the first password form in a page, resolving its action against the page URL. */
    static Form parseForm(String html, String pageUrl) {
        if (html == null) return null;
        String lower = html.toLowerCase(Locale.ROOT);
        int pos = 0;
        while (true) {
            int start = lower.indexOf("<form", pos);
            if (start < 0) return null;
            int openEnd = findTagEnd(html, start + 5);
            if (openEnd < 0) return null;
            int close = lower.indexOf("</form", openEnd);
            if (close < 0) close = html.length();
            String chunk = html.substring(openEnd + 1, close);
            Map<String, String> attrs = attributes(html.substring(start + 5, openEnd));
            String method = attrs.getOrDefault("method", "post").trim().toLowerCase(Locale.ROOT);
            String action = attrs.get("action");
            if (action == null || action.isEmpty()) action = pageUrl;
            else {
                try { action = new URL(new URL(pageUrl), action).toString(); } catch (Exception bad) { action = pageUrl; }
            }
            String passField = null;
            String userField = null;
            Map<String, String> hidden = new LinkedHashMap<>();
            int p = 0;
            String lowChunk = chunk.toLowerCase(Locale.ROOT);
            while (true) {
                int input = lowChunk.indexOf("<input", p);
                if (input < 0) break;
                int end = findTagEnd(chunk, input + 6);
                if (end < 0) break;
                Map<String, String> in = attributes(chunk.substring(input + 6, end));
                p = end + 1;
                String type = in.getOrDefault("type", "text").toLowerCase(Locale.ROOT);
                String name = in.get("name");
                if (name == null || name.isEmpty()) continue;
                if (type.equals("password")) { if (passField == null) passField = name; }
                else if (type.equals("hidden")) hidden.put(name, in.getOrDefault("value", ""));
                else if ((type.equals("text") || type.equals("email") || type.equals("tel") || type.isEmpty())
                        && userField == null && !name.toLowerCase(Locale.ROOT).contains("search")) {
                    userField = name;
                }
            }
            if (passField != null) return new Form(action, method, userField, passField, hidden);
            pos = openEnd + 1;
        }
    }

    private static int findTagEnd(String html, int start) {
        char quote = 0;
        for (int i = start; i < html.length(); i++) {
            char c = html.charAt(i);
            if (quote != 0) { if (c == quote) quote = 0; }
            else if (c == '"' || c == '\'') quote = c;
            else if (c == '>') return i;
            else if (c == '<') return -1;
        }
        return -1;
    }

    private static Map<String, String> attributes(String text) {
        Map<String, String> out = new LinkedHashMap<>();
        int i = 0;
        int n = text.length();
        while (i < n) {
            while (i < n && Character.isWhitespace(text.charAt(i))) i++;
            if (i >= n) break;
            int nameStart = i;
            while (i < n && !Character.isWhitespace(text.charAt(i)) && text.charAt(i) != '=') i++;
            String name = text.substring(nameStart, i).toLowerCase(Locale.ROOT);
            while (i < n && Character.isWhitespace(text.charAt(i))) i++;
            String value = "";
            if (i < n && text.charAt(i) == '=') {
                i++;
                while (i < n && Character.isWhitespace(text.charAt(i))) i++;
                if (i < n && (text.charAt(i) == '"' || text.charAt(i) == '\'')) {
                    char q = text.charAt(i++);
                    int vs = i;
                    while (i < n && text.charAt(i) != q) i++;
                    value = text.substring(vs, Math.min(i, n));
                    if (i < n) i++;
                } else {
                    int vs = i;
                    while (i < n && !Character.isWhitespace(text.charAt(i))) i++;
                    value = text.substring(vs, i);
                }
            }
            if (!name.isEmpty()) out.put(name, unescape(value));
        }
        return out;
    }

    private static String unescape(String value) {
        return value.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">");
    }
}
