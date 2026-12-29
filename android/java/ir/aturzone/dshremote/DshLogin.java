package ir.aturzone.dshremote;

import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Native sign-in for one DSH server. It recognises a gateway password form, DSH's own sign-in or pairing page and the
 * DSH application, posts the gateway form, and redeems a scanned token or QR link. Pure Java; no page content, link
 * or password appears in a result, an error or a log. Not thread-safe: use one instance on one worker thread.
 *
 * <p>{@link State#READY} always means that {@code session/list} has just succeeded.
 */
final class DshLogin {
    enum State {
        /** Signed in: {@code session/list} succeeded. */
        READY,
        /** The gateway wants a user name and password; see {@link Result#form}. */
        GATEWAY_FORM,
        /** DSH itself wants sign-in: scan a new link or pair the device. */
        DSH_LOGIN,
        /** An earlier DSH version shows its pairing page. */
        PAIRING,
        /** Sign-in cannot continue here; {@link Result#code} has the reason. */
        ERROR,
        /** The gateway refused the user name or password; {@link Result#form} is the form for the next try. */
        WRONG_PASSWORD
    }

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
        /** The address without the login token. */
        final String url;
        /**
         * A stable reason, empty for {@code READY}, {@code GATEWAY_FORM} and {@code PAIRING}.
         * {@code WRONG_PASSWORD}: {@code auth/wrong-password}. {@code DSH_LOGIN}: {@code auth/sign-in}, or for a link
         * {@code login/expired} (used or expired), {@code login/refused} (wrong token), {@code login/invalid} (not a
         * DSH link). {@code ERROR}: {@code auth/basic}, {@code auth/forbidden}, {@code login/no-form},
         * {@code server/not-dsh}, {@code server/unsupported}, {@code http/<status>}, or the DSH error code of
         * {@code session/list}.
         */
        final String code;

        Result(State state, Form form, String message, String url, String code) {
            this.state = state;
            this.form = form;
            this.message = message;
            this.url = url;
            this.code = code;
        }
    }

    /** A scanned link, split into the address and the secret. */
    private static final class Link {
        /** The address without the token, the {@code login=qr} marker and the fragment. */
        final String entry;
        final String token;
        final String qr;
        final boolean malformed;

        private Link(String entry, String token, String qr, boolean malformed) {
            this.entry = entry;
            this.token = token;
            this.qr = qr;
            this.malformed = malformed;
        }

        boolean redeemable() { return token != null || qr != null; }

        static Link parse(String url) {
            int hash = url.indexOf('#');
            String fragment = hash < 0 ? "" : url.substring(hash + 1);
            String address = hash < 0 ? url : url.substring(0, hash);
            int question = address.indexOf('?');
            String path = question < 0 ? address : address.substring(0, question);
            StringBuilder query = new StringBuilder();
            String token = null;
            boolean marked = false;
            if (question >= 0) {
                for (String pair : address.substring(question + 1).split("&")) {
                    if (pair.equals("login=qr")) marked = true;
                    else if (pair.startsWith("token=")) token = pair.substring("token=".length());
                    else if (!pair.isEmpty()) query.append(query.length() == 0 ? '?' : '&').append(pair);
                }
            }
            // DSH's own page also accepts the fragment without the marker.
            String qr = QR_TOKEN.matcher(fragment).matches() ? fragment : null;
            if (token != null && token.isEmpty()) token = null;
            return new Link(path + query, qr == null ? token : null, qr, marked && qr == null);
        }

        /** The entry with one more query item. */
        String with(String pair) { return entry + (entry.indexOf('?') < 0 ? '?' : '&') + pair; }
    }

    private static final Pattern QR_TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");

    private final DshHttp http;
    private Form gatewayForm;
    private String entry;
    /** The scanned link until its secret has been sent. */
    private Link pending;

    DshLogin(DshHttp http) {
        this.http = http;
    }

    /**
     * Load the entry address or a scanned login link and decide which step is needed. The secret of a link is sent at
     * most once, and only after the server has moved to https, if it does, and the gateway has accepted the user. If
     * the client is already signed in, the link stays unused.
     */
    Result begin(String url) throws DshHttp.DshException {
        Link link = Link.parse(url == null || url.trim().isEmpty() ? http.baseUri().toString() : url.trim());
        gatewayForm = null;
        entry = link.entry;
        pending = link.redeemable() ? link : null;
        if (link.malformed) return dshLogin("login/invalid", "login link is not valid");
        return settle(http.open(entry), false);
    }

    /** Submit the gateway sign-in form, then redeem the scanned link if there is one. */
    Result loginGateway(String user, String password) throws DshHttp.DshException {
        Form form = gatewayForm;
        if (form == null) return error("login/no-form", "no sign-in form");
        Map<String, String> fields = new LinkedHashMap<>(form.hidden);
        if (form.userField != null && !form.userField.isEmpty()) fields.put(form.userField, user == null ? "" : user);
        if (form.passField != null) fields.put(form.passField, password == null ? "" : password);
        DshHttp.Response answer = http.postForm(form.action, fields);
        Page page = classify(answer);
        if (page.kind == Kind.GATEWAY && answer.status >= 400) return settle(answer, true);
        // After a redirect, an error can come from a page outside DSH, such as the root of the gateway.
        boolean direct = answer.url.equals(form.action);
        if (direct && (page.kind == Kind.FORBIDDEN || page.kind == Kind.FAILED)) return settle(answer, true);
        // Every other answer is ambiguous: gateways reply to a wrong password with 200 or a redirect, too. The entry
        // address shows whether the gateway now lets this client through.
        return settle(http.open(entry), true);
    }

    private enum Kind { GATEWAY, DSH_LOGIN, PAIRING, BASIC, FORBIDDEN, FAILED, BOOTED, OTHER }

    private static final class Page {
        final Kind kind;
        final Form form;

        Page(Kind kind, Form form) {
            this.kind = kind;
            this.form = form;
        }
    }

    private static Page classify(DshHttp.Response response) {
        String html = response.text();
        String lower = html.toLowerCase(Locale.ROOT);
        // DSH's own page has a password input for the token, so this check comes before the gateway form.
        if (isDshLogin(lower)) return new Page(Kind.DSH_LOGIN, null);
        boolean refused = response.status == 401 || response.status == 403;
        if (refused || response.status < 400) {
            Form form = looksBooted(html) ? null : parseForm(html, response.url);
            if (form != null) return new Page(Kind.GATEWAY, form);
        }
        if (response.status == 401) return new Page(response.authScheme.isEmpty() ? Kind.DSH_LOGIN : Kind.BASIC, null);
        if (response.status == 403) return new Page(Kind.FORBIDDEN, null);
        if (response.status < 200 || response.status >= 300) return new Page(Kind.FAILED, null);
        if (looksBooted(html)) return new Page(Kind.BOOTED, null);
        if (lower.contains("request to pair") || lower.contains("connect to this host")
                || lower.contains("pairing request") || lower.contains("waiting for approval")) {
            return new Page(Kind.PAIRING, null);
        }
        return new Page(Kind.OTHER, null);
    }

    /** Decide the next step from the page at the entry address. */
    private Result settle(DshHttp.Response response, boolean submitted) throws DshHttp.DshException {
        Page page = classify(response);
        switch (page.kind) {
            case GATEWAY:
                gatewayForm = page.form;
                return submitted
                        ? new Result(State.WRONG_PASSWORD, page.form, "sign in was not accepted", entry, "auth/wrong-password")
                        : new Result(State.GATEWAY_FORM, page.form, "sign in required", entry, "");
            case BASIC: return error("auth/basic", "unsupported sign-in method");
            case FORBIDDEN: return error("auth/forbidden", "access refused");
            case FAILED: return error("http/" + response.status, "http " + response.status);
            case DSH_LOGIN: return pending != null ? redeem() : dshLogin("auth/sign-in", "sign in required");
            case PAIRING:
                return pending != null ? redeem() : new Result(State.PAIRING, null, "", entry, "");
            default: return confirm(page.kind == Kind.BOOTED);
        }
    }

    /** Ask DSH itself whether this client is signed in. */
    private Result confirm(boolean booted) throws DshHttp.DshException {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("request", new LinkedHashMap<String, Object>());
        try {
            http.rpc("session/list", args);
        } catch (DshHttp.DshException failed) {
            if (failed.code.equals("auth/sign-in")) {
                return pending != null ? redeem() : dshLogin("auth/sign-in", "sign in required");
            }
            boolean unknownRoute = failed.code.equals("http/404") || failed.code.equals("http/405");
            if (unknownRoute || failed.code.startsWith("rpc/bad-")) {
                return booted ? error("server/unsupported", "unsupported DSH version")
                        : error("server/not-dsh", "not a DSH server");
            }
            if (failed.code.startsWith("network/")) throw failed;
            return error(failed.code, "session list failed");
        }
        pending = null;
        return new Result(State.READY, null, "", entry, "");
    }

    /** Send the secret of the scanned link. It is forgotten first, so that no path sends it twice. */
    private Result redeem() throws DshHttp.DshException {
        Link link = pending;
        pending = null;
        if (link.token != null) {
            DshHttp.Response opened = http.open(link.with("token=" + link.token));
            Kind kind = classify(opened).kind;
            if (kind == Kind.DSH_LOGIN) return dshLogin("login/refused", "login link refused");
            return settle(opened, false);
        }
        DshHttp.Response redeemed = http.postText(link.with("login=qr"), link.qr);
        switch (redeemed.status) {
            case 200:
            case 204: return confirm(true);
            case 400:
            case 413: return dshLogin("login/invalid", "login link is not valid");
            case 401: return dshLogin("login/refused", "login link refused");
            case 403: return error("auth/forbidden", "access refused");
            case 410: return dshLogin("login/expired", "login link expired or used");
            default: return error("http/" + redeemed.status, "http " + redeemed.status);
        }
    }

    private Result dshLogin(String code, String message) { return new Result(State.DSH_LOGIN, null, message, entry, code); }

    private Result error(String code, String message) { return new Result(State.ERROR, null, message, entry, code); }

    private static boolean isDshLogin(String lower) {
        return lower.contains("id=\"token-form\"") || lower.contains("id='token-form'") || lower.contains("id=token-form")
                || lower.contains("<dsh-device-pairing");
    }

    /** Whether this is the page of the DSH application. The page alone does not show that the client is signed in. */
    static boolean looksBooted(String html) {
        return html != null && html.toLowerCase(Locale.ROOT).contains("__dsh_boot__");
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
                try { action = DshHttp.clean(new URL(new URL(pageUrl), action.trim()).toString()); } catch (Exception bad) { action = pageUrl; }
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
