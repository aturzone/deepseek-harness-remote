package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The session that is open on the screen, and the messages that the server has not confirmed yet. It turns every
 * change into a small text for the native screen.
 *
 * <p>Pure Java. Every method can be called from any thread and returns at once. Messages are only in memory: this
 * class never writes a transcript to a file or to a log.
 *
 * <p>{@link #take} gives lines whose fields are separated by tabs, with {@code \\n}, {@code \\t} and {@code \\\\}
 * escaped:
 * <pre>
 * C1 server session phase failure flags keep     flags: r running, s stopping, m older messages are left out
 * R  id kind state name text result              kind: u a t c e n; state: empty, or some of the letters below
 * A  id text                                     more text for the end of a row
 * </pre>
 * The first {@code keep} rows of the page before stay, and the lines give every row after them. Row states: {@code l}
 * live, {@code x} failed, {@code p} not sent yet, {@code q} held by the server, {@code c} cut.
 */
final class ChatRoom {
    static final String VERSION = "C1";
    /** Limits of one page. A window that is over a limit goes down to half of it, so that it does not move with every word. */
    static final int MAX_ROWS = 160;
    static final int MAX_PAGE_TEXT = 160_000;
    static final int MAX_ROW_TEXT = 12_000;
    /** Sessions whose last transcript stays in memory. */
    static final int KEPT = 6;

    private static final int SENDING = 0;
    private static final int HELD = 1;
    private static final int REFUSED = 2;

    /** A message of the user. The request id is set before the first try and never changes. */
    static final class Prompt {
        final String session;
        final String request;
        final String text;
        /** Used by the worker that sends. */
        int tries;
        private int state = SENDING;
        private int failure = HarnessFailure.NONE;
        private int heldAt;

        private Prompt(String session, String request, String text) {
            this.session = session;
            this.request = request;
            this.text = text;
        }
    }

    private static final class Row {
        final String id;
        final char kind;
        final String state;
        final String name;
        final String text;
        final String result;

        Row(String id, char kind, String state, String name, String text, String result) {
            this.id = id;
            this.kind = kind;
            this.state = state;
            this.name = name;
            this.text = text;
            this.result = result;
        }

        boolean samePlace(Row other) {
            return id.equals(other.id) && kind == other.kind && state.equals(other.state) && name.equals(other.name)
                    && result.equals(other.result);
        }

        boolean same(Row other) { return samePlace(other) && text.equals(other.text); }
    }

    private final long serverId;
    private final Map<String, ChatDecode.View> kept = new LinkedHashMap<>();
    private final List<Prompt> prompts = new ArrayList<>();
    private String session;
    private ChatDecode.View view = ChatDecode.View.EMPTY;
    /** Changes with every subscription, so that a late event of an earlier one is ignored. */
    private int ticket;
    private boolean live;
    private boolean stopping;
    private int failure = HarnessFailure.NONE;
    private String from = "";
    private List<Row> sent = new ArrayList<>();
    private String sentHead = "";

    ChatRoom(long serverId) { this.serverId = serverId; }

    /** The open session, or null. */
    synchronized String session() { return session; }

    /** Show a session. The next page is complete. False when its updates are already on their way. */
    synchronized boolean open(String id) {
        boolean same = id.equals(session);
        sent = new ArrayList<>();
        sentHead = "";
        if (same && live) return false;
        session = id;
        if (!same) {
            view = kept.getOrDefault(id, ChatDecode.View.EMPTY);
            from = "";
            stopping = false;
        }
        reset();
        return true;
    }

    synchronized boolean close(String id) {
        if (!id.equals(session)) return false;
        session = null;
        view = ChatDecode.View.EMPTY;
        reset();
        return true;
    }

    /** The connection ended. The rows stay. */
    synchronized boolean pause() {
        boolean changed = live || stopping;
        stopping = false;
        reset();
        return changed && session != null;
    }

    private void reset() {
        ticket++;
        live = false;
        failure = HarnessFailure.NONE;
    }

    /** A new subscription starts. */
    synchronized int subscribe() {
        reset();
        return ticket;
    }

    synchronized boolean current(int number) { return number == ticket && session != null; }

    /** Whether the open session has no subscription that works. */
    synchronized boolean waiting() { return !live; }

    synchronized boolean update(int number, ChatDecode.View next) {
        if (number != ticket || session == null) return false;
        boolean first = !live;
        live = true;
        failure = HarnessFailure.NONE;
        view = next;
        if (!next.running) stopping = false;
        kept.remove(session);
        kept.put(session, next);
        if (kept.size() > KEPT) kept.remove(kept.keySet().iterator().next());
        Set<String> shown = new HashSet<>();
        for (ChatDecode.Entry entry : next.entries) if (!entry.request.isEmpty()) shown.add(entry.request);
        for (Iterator<Prompt> all = prompts.iterator(); all.hasNext();) {
            Prompt prompt = all.next();
            if (!prompt.session.equals(session)) continue;
            // The server had this one before the subscription. If it does not hold it now, the message is history.
            boolean past = first && prompt.state == HELD && prompt.heldAt < number && !next.queued.contains(prompt.request);
            if (shown.contains(prompt.request) || past) all.remove();
        }
        return true;
    }

    synchronized boolean fail(int number, int why) {
        if (number != ticket || session == null) return false;
        live = false;
        failure = why;
        return true;
    }

    /** Keep a message until the server confirms it. False when the id is known. */
    synchronized boolean add(String id, String text, String request) {
        for (Prompt prompt : prompts) if (prompt.request.equals(request)) return false;
        prompts.add(new Prompt(id, request, text));
        return true;
    }

    /** The oldest message that has to go out, or null. */
    synchronized Prompt next() {
        for (Prompt prompt : prompts) if (prompt.state == SENDING) return prompt;
        return null;
    }

    synchronized void held(Prompt prompt) {
        prompt.state = HELD;
        prompt.heldAt = ticket;
    }

    synchronized void refused(Prompt prompt, int why) {
        prompt.state = REFUSED;
        prompt.failure = why;
    }

    /** Send a refused message again with the same id. */
    synchronized boolean again(String request) {
        for (Prompt prompt : prompts) {
            if (prompt.state != REFUSED || !prompt.request.equals(request)) continue;
            prompt.state = SENDING;
            prompt.failure = HarnessFailure.NONE;
            prompt.tries = 0;
            return true;
        }
        return false;
    }

    synchronized boolean stopping(String id, boolean value) {
        if (!id.equals(session) || stopping == value) return false;
        stopping = value && view.running;
        return true;
    }

    /** What changed since the last call, or null. */
    synchronized String take() {
        if (session == null) return null;
        List<Row> rows = rows();
        boolean cut = view.more || !from.isEmpty();
        String head = live ? "live" : failure == HarnessFailure.NONE ? "wait" : "failed";
        head = VERSION + "\t" + serverId + "\t" + session + "\t" + head + "\t" + failure + "\t"
                + (view.running ? "r" : "") + (stopping ? "s" : "") + (cut ? "m" : "") + "\t";
        int keep = 0;
        int most = Math.min(rows.size(), sent.size());
        while (keep < most && rows.get(keep).same(sent.get(keep))) keep++;
        if (keep == rows.size() && keep == sent.size() && head.equals(sentHead)) return null;
        StringBuilder out = new StringBuilder(head).append(keep).append('\n');
        for (int i = keep; i < rows.size(); i++) {
            Row row = rows.get(i);
            Row old = i < sent.size() ? sent.get(i) : null;
            if (old != null && extend(old, row)) {
                out.append("A\t").append(row.id).append('\t');
                escape(out, row.text.substring(old.text.length()));
            } else {
                out.append("R\t").append(row.id).append('\t').append(row.kind).append('\t').append(row.state);
                for (String field : new String[] {row.name, row.text, row.result}) escape(out.append('\t'), field);
            }
            out.append('\n');
        }
        sent = rows;
        sentHead = head;
        return out.toString();
    }

    private static boolean extend(Row old, Row row) {
        boolean half = !old.text.isEmpty() && Character.isHighSurrogate(old.text.charAt(old.text.length() - 1));
        return !half && row.samePlace(old) && row.text.startsWith(old.text);
    }

    private List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        for (ChatDecode.Entry entry : view.entries) {
            boolean cut = entry.text.length() > MAX_ROW_TEXT;
            String state = (entry.streaming ? "l" : "") + (entry.failed ? "x" : "") + (cut ? "c" : "");
            rows.add(new Row(entry.id, kind(entry.kind), state, entry.name, ChatDecode.cut(entry.text, MAX_ROW_TEXT),
                    entry.result));
        }
        int start = 0;
        if (!from.isEmpty()) {
            for (int i = 0; i < rows.size(); i++) if (rows.get(i).id.equals(from)) start = i;
        }
        if (over(rows, start, 1)) {
            while (start < rows.size() - 1 && over(rows, start, 2)) start++;
        }
        from = start == 0 ? "" : rows.get(start).id;
        rows = new ArrayList<>(rows.subList(start, rows.size()));
        for (Prompt prompt : prompts) {
            if (!prompt.session.equals(session)) continue;
            String state = prompt.state == SENDING ? "p" : prompt.state == HELD ? "q" : "x";
            String text = ChatDecode.cut(prompt.text, MAX_ROW_TEXT);
            if (prompt.text.length() > MAX_ROW_TEXT) state += "c";
            rows.add(new Row(prompt.request, 'u', state,
                    prompt.state == REFUSED ? Integer.toString(prompt.failure) : "", text, ""));
        }
        return rows;
    }

    private static boolean over(List<Row> rows, int start, int part) {
        if (rows.size() - start > MAX_ROWS / part) return true;
        long size = 0;
        for (int i = start; i < rows.size(); i++) size += rows.get(i).text.length() + rows.get(i).result.length();
        return size > MAX_PAGE_TEXT / part;
    }

    private static char kind(int kind) {
        switch (kind) {
            case ChatDecode.USER: return 'u';
            case ChatDecode.THINKING: return 't';
            case ChatDecode.TOOL: return 'c';
            case ChatDecode.ERROR: return 'e';
            case ChatDecode.NOTE: return 'n';
            default: return 'a';
        }
    }

    private static void escape(StringBuilder out, String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\') out.append("\\\\");
            else if (c == '\n') out.append("\\n");
            else if (c == '\t') out.append("\\t");
            else if (c >= ' ' && c != 0x7F) out.append(c);
        }
    }
}
