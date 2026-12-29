package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * The approvals and questions of the open session. It takes care that each one is answered at most once, and only
 * while the server is known to wait for it.
 *
 * <p>Pure Java. Every method can be called from any thread and returns at once. Nothing here is saved or logged.
 *
 * <p>{@link #take} gives lines like those of {@link ChatRoom}, and always all of them:
 * <pre>
 * Q1 server session link failure flags        link: off wait on failed; flags: m more requests than shown
 * K id kind state failure flags title reason input rest
 *                                             kind: a approval, q questions; state: o open, s sending, c checking,
 *                                             d answered, e ended; flags: t time limit, d can be declined,
 *                                             b only the web view can answer, i input is known, c input is cut
 * C code                                      a choice of the approval before it
 * U flags header text detail                  a question of the request before it: m many answers, f free text
 * O flags label about                         an option of the question before it: a advised
 * </pre>
 */
final class AskRoom {
    static final String VERSION = "Q1";
    static final int MAX_ASKS = 20;
    static final int MAX_PAGE_TEXT = 120_000;

    private static final char OPEN = 'o';
    private static final char SENDING = 's';
    /** The connection was lost, so it is not known whether the server still waits. */
    private static final char CHECK = 'c';
    private static final char DONE = 'd';
    private static final char ENDED = 'e';

    /** An answer that the user has given and that has to go out once. */
    static final class Answer {
        final Ask ask;
        final Ask.Reply reply;

        private Answer(Ask ask, Ask.Reply reply) {
            this.ask = ask;
            this.reply = reply;
        }
    }

    private static final class Item {
        Ask ask;
        char state = OPEN;
        /** Why the last answer did not arrive, or {@link HarnessFailure#NONE}. */
        int failure = HarnessFailure.NONE;

        Item(Ask ask) { this.ask = ask; }
    }

    private final long serverId;
    private final List<Item> items = new ArrayList<>();
    /** What the current subscription has delivered. The host sends a request again only to a new one. */
    private final Set<String> seen = new HashSet<>();
    private String session;
    private int ticket;
    private String link = "off";
    private int failure = HarnessFailure.NONE;
    private boolean more;
    private String sent = "";

    AskRoom(long serverId) { this.serverId = serverId; }

    /** Show the requests of a session. The next page is complete. */
    synchronized void open(String id) {
        sent = "";
        if (id.equals(session)) return;
        clear();
        session = id;
    }

    synchronized void close(String id) {
        if (id.equals(session)) clear();
    }

    private void clear() {
        items.clear();
        session = null;
        sent = "";
        off();
    }

    private void off() {
        ticket++;
        seen.clear();
        link = "off";
        failure = HarnessFailure.NONE;
        more = false;
    }

    /** The requests that wait for the user now. */
    synchronized List<Ask> waiting() {
        List<Ask> waiting = new ArrayList<>();
        for (Item item : items) if (item.state == OPEN) waiting.add(item.ask);
        return waiting;
    }

    /** Updates stopped. No request can be answered until the server names it again. */
    synchronized boolean pause() {
        boolean changed = !link.equals("off");
        off();
        for (Item item : items) if (item.state == OPEN || item.state == SENDING) item.state = CHECK;
        return changed && session != null;
    }

    /** A new subscription starts. */
    synchronized int subscribe() {
        pause();
        link = "wait";
        return ticket;
    }

    synchronized boolean current(int number) { return number == ticket && session != null; }

    /** Whether a subscription works or is on its way. */
    synchronized boolean following() { return session != null && (link.equals("on") || link.equals("wait")); }

    /** Whether there was no place for a request. Only a new subscription brings it again. */
    synchronized boolean crowded() { return more; }

    /** The server accepted the subscription. It names every request that still waits right after this. */
    synchronized boolean ready(int number) {
        if (!current(number)) return false;
        link = "on";
        return true;
    }

    /** A request that the server did not name again after {@link #ready} has ended. */
    synchronized List<String> settle(int number) {
        List<String> ended = new ArrayList<>();
        if (!current(number) || !link.equals("on")) return ended;
        for (Item item : items) {
            if (item.state != CHECK) continue;
            item.state = ENDED;
            ended.add(item.ask.id);
        }
        return ended;
    }

    synchronized boolean fail(int number, int why) {
        if (!current(number)) return false;
        pause();
        link = "failed";
        failure = why;
        return true;
    }

    synchronized boolean add(int number, Ask ask) {
        if (!current(number) || !ask.session.equals(session) || !seen.add(ask.id)) return false;
        Item item = find(ask.id);
        if (item == null) {
            if (items.size() >= MAX_ASKS) {
                more = true;
                return true;
            }
            items.add(new Item(ask));
        } else {
            // It still waits, so an answer from before was not the one that counts.
            item.ask = ask;
            item.state = OPEN;
        }
        return true;
    }

    /** The server does not wait any more: another client answered, the turn was stopped or the time is over. */
    synchronized boolean end(int number, String id) {
        Item item = find(id);
        if (!current(number) || item == null || item.state == DONE || item.state == ENDED) return false;
        item.state = ENDED;
        return true;
    }

    /** Take the answer of the user. Null when the request can't be answered now, or the answer is not complete. */
    synchronized Answer answer(String sessionId, String id, String text) {
        // The page goes out again, so that the screen does not wait for an answer that was not taken.
        sent = "";
        Item item = sessionId.equals(session) ? find(id) : null;
        if (item == null || item.state != OPEN || !link.equals("on")) return null;
        Ask.Reply reply = item.ask.read(text);
        if (reply == null) return null;
        item.state = SENDING;
        item.failure = HarnessFailure.NONE;
        return new Answer(item.ask, reply);
    }

    /** Whether the answer may still go out. */
    synchronized boolean sending(String id) {
        Item item = find(id);
        return item != null && item.state == SENDING;
    }

    /** The server has the answer. */
    synchronized boolean sent(String id) {
        if (!sending(id)) return false;
        find(id).state = DONE;
        return true;
    }

    /** It is not known whether the answer arrived. The next subscription tells. */
    synchronized void unsure(String id, int why) {
        Item item = find(id);
        if (item == null || item.state == DONE || item.state == ENDED) return;
        item.state = CHECK;
        item.failure = why;
    }

    /** Take a request off the screen that needs nothing any more. */
    synchronized boolean drop(String id) {
        return items.removeIf(item -> item.ask.id.equals(id) && (item.state == DONE || item.state == ENDED));
    }

    private Item find(String id) {
        for (Item item : items) if (item.ask.id.equals(id)) return item;
        return null;
    }

    /** The page if it changed since the last call, or null. {@code inputs} gives the input of a tool call or null. */
    synchronized String take(Function<String, ChatDecode.Input> inputs) {
        if (session == null) return null;
        StringBuilder body = new StringBuilder();
        boolean left = more;
        for (Item item : items) {
            StringBuilder next = new StringBuilder();
            write(next, item, inputs);
            if (body.length() + next.length() > MAX_PAGE_TEXT) {
                left = true;
                break;
            }
            body.append(next);
        }
        String page = VERSION + "\t" + serverId + "\t" + session + "\t" + link + "\t" + failure + "\t" + (left ? "m" : "")
                + "\n" + body;
        if (page.equals(sent)) return null;
        sent = page;
        return page;
    }

    private static void write(StringBuilder out, Item item, Function<String, ChatDecode.Input> inputs) {
        Ask ask = item.ask;
        ChatDecode.Input input = ask.callId.isEmpty() || ask.kind != Ask.APPROVAL ? null : inputs.apply(ask.callId);
        String flags = (ask.timed ? "t" : "") + (ask.declinable ? "d" : "") + (ask.blocked ? "b" : "")
                + (input == null ? "" : input.cut ? "ic" : "i");
        row(out, "K", ask.id, String.valueOf(ask.kind), String.valueOf(item.state), Integer.toString(item.failure), flags,
                ask.title, ask.reason, input == null ? "" : input.command, input == null ? "" : input.rest);
        for (Ask.Choice choice : ask.choices) row(out, "C", String.valueOf(choice.code));
        if (ask.kind != Ask.QUESTIONS) return;
        for (Ask.Question question : ask.questions) {
            row(out, "U", (question.many ? "m" : "") + (question.free ? "f" : ""), question.header, question.text,
                    question.detail);
            for (Ask.Option option : question.options) row(out, "O", option.advised ? "a" : "", option.label, option.about);
        }
    }

    private static void row(StringBuilder out, String mark, String... fields) {
        out.append(mark);
        for (String field : fields) PageText.escape(out.append('\t'), field);
        out.append('\n');
    }
}
