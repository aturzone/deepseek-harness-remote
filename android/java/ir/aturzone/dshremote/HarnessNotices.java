package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds out what is worth a notification after the user left the app: a session that waits for the user, has finished
 * or has failed. It reads what the open connection gets anyway and asks the server for nothing.
 *
 * <p>Only a change that arrives while the app is hidden counts. A whole list or baseline is the state of before, so it
 * is remembered and never told. A session gets at most one notification of each kind until the user comes back, and an
 * approval or question is told once for good. Pure Java; every method can be called from any thread.
 */
final class HarnessNotices {
    enum Kind { NEEDS, FINISHED, FAILED }

    /** Sessions that can be told of until the user comes back. */
    static final int MAX_TOLD = 8;
    /** How long to wait after a change, because its parts come one after the other. */
    static final long SETTLE_MS = 1_500;
    static final int MAX_TITLE = 80;
    private static final int MAX_ASKS = 1_000;

    static final class Notice {
        final String session;
        final Kind kind;
        /** What the session waits for: approval, question or other. Empty for the other kinds. */
        final String input;
        private final String name;

        Notice(String session, Kind kind, String input, String name) {
            this.session = session;
            this.kind = kind;
            this.input = input;
            this.name = name;
        }

        /** {@code hide}: the user or the lock screen wants no session titles. */
        String title(boolean hide) {
            if (!hide && !name.isEmpty()) return name;
            switch (kind) {
                case NEEDS: return "A session needs you";
                case FAILED: return "A session failed";
                default: return "A session has finished";
            }
        }

        String text() {
            switch (kind) {
                case NEEDS:
                    return input.equals("approval") ? "Waits for your approval"
                            : input.equals("question") ? "Waits for your answer" : "Waits for you";
                case FAILED: return "The last run failed";
                default: return "The run has finished";
            }
        }
    }

    private static final class Known {
        String title = "";
        boolean child;
        boolean running;
        String input = "";
        long completed;
        long read;
        boolean failed;
        /** Changed while the app is hidden, and not looked at by {@link #take} yet. */
        boolean ended;
        boolean asks;
    }

    private final Map<String, Known> sessions = new HashMap<>();
    private final Set<String> changed = new LinkedHashSet<>();
    /** Session and kind of what was told since the app was hidden. */
    private final Set<String> told = new HashSet<>();
    private final Set<String> toldSessions = new HashSet<>();
    /** Ids of approvals and questions that were told. It outlives a connection. */
    private final Set<String> asked;
    private boolean hidden;

    HarnessNotices(Set<String> asked) { this.asked = asked; }

    /** The app was left while these requests waited. Returns whether {@link #take} has something to do. */
    synchronized boolean hide(List<Ask> waiting) {
        hidden = true;
        for (Ask ask : waiting) {
            synchronized (asked) {
                if (asked.size() >= MAX_ASKS) asked.clear();
                if (!asked.add(ask.id)) continue;
            }
            Known session = sessions.computeIfAbsent(ask.session, id -> new Known());
            session.input = ask.kind == Ask.APPROVAL ? "approval" : "question";
            session.asks = true;
            changed.add(ask.session);
        }
        return !changed.isEmpty();
    }

    /** The user is back, or wants no notifications. */
    synchronized void show() {
        hidden = false;
        changed.clear();
        told.clear();
        toldSessions.clear();
        for (Known session : sessions.values()) {
            session.ended = false;
            session.asks = false;
        }
    }

    /** Take in what the connection got. Returns whether {@link #take} has something to do after {@link #SETTLE_MS}. */
    synchronized boolean batches(List<SessionMerge.Batch> batches) {
        boolean found = false;
        for (SessionMerge.Batch batch : batches) {
            if (batch.sessions != null) sessions(batch.sessions);
            if (batch.status != null) found |= status(batch.status);
            if (batch.state != null) found |= state(batch.state);
        }
        return found;
    }

    private void sessions(SessionMerge.SessionsUpdate update) {
        if (SessionMerge.SESSION_FULL.equals(update.mode)) {
            Set<String> listed = new HashSet<>();
            for (SessionMerge.SessionItem item : update.items) listed.add(item.id);
            sessions.keySet().retainAll(listed);
        }
        for (SessionMerge.SessionItem item : update.items) {
            Known session = sessions.computeIfAbsent(item.id, id -> new Known());
            if (item.hasTitle) session.title = item.title == null ? "" : item.title;
            if (item.hasRunning) session.running = item.running;
            if (item.hasParentId) session.child = item.parentId != null && !item.parentId.isEmpty();
        }
        for (String id : update.removed) sessions.remove(id);
    }

    private boolean status(SessionMerge.StatusUpdate update) {
        boolean baseline = SessionMerge.STATUS_BASELINE.equals(update.mode);
        boolean found = false;
        for (SessionMerge.StatusItem item : update.items) {
            Known session = sessions.get(item.id);
            // Without the list it is not known whether this is a session of its own.
            if (session == null) continue;
            boolean ends = item.completedTurn > session.completed || (item.failed && !session.failed);
            session.completed = item.completedTurn;
            session.read = item.readTurn;
            session.failed = item.failed;
            if (baseline || !ends || !hidden) continue;
            session.ended = true;
            changed.add(item.id);
            found = true;
        }
        return found;
    }

    private boolean state(SessionMerge.StateUpdate update) {
        Known session = sessions.get(update.id);
        if (session == null) return false;
        boolean found = false;
        if (update.hasRunning) {
            if (session.running && !update.running) found = session.ended = hidden;
            session.running = update.running;
            if (update.running) session.ended = false;
        }
        if (update.hasPendingInput) {
            String input = update.pendingInput.isEmpty() ? "" : update.pendingInput.get(0);
            if (session.input.isEmpty() && !input.isEmpty() && hidden) found = session.asks = true;
            if (input.isEmpty()) session.asks = false;
            session.input = input;
        }
        if (found) changed.add(update.id);
        return found;
    }

    /** What to tell now. What was answered, read or started again in the meantime is left out. */
    synchronized List<Notice> take() {
        List<Notice> out = new ArrayList<>();
        for (String id : changed) {
            Known session = sessions.get(id);
            if (session == null || !hidden) continue;
            Kind kind = session.asks ? Kind.NEEDS : session.ended ? session.failed ? Kind.FAILED : Kind.FINISHED : null;
            boolean seen = kind == Kind.FINISHED && session.completed > 0 && session.read >= session.completed;
            session.ended = false;
            session.asks = false;
            if (kind == null || seen || session.child || told.contains(kind + id)) continue;
            if (!toldSessions.contains(id) && toldSessions.size() >= MAX_TOLD) continue;
            told.add(kind + id);
            toldSessions.add(id);
            out.add(new Notice(id, kind, kind == Kind.NEEDS ? session.input : "",
                    SessionMerge.bound(session.title.trim(), MAX_TITLE)));
        }
        changed.clear();
        return out;
    }
}
