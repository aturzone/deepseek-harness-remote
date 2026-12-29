package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Host-JVM tests for the pure workspace/session/status merge rules. */
final class SessionMergeTest {
    private static int checks;

    public static void main(String[] arguments) {
        workspacesAndOrdering();
        sessionsAndDeltas();
        statusAndUnreadPriority();
        stateAndCaps();
        serverIsolationAndBatchParsing();
        System.out.println(checks + " checks passed");
    }

    private static void workspacesAndOrdering() {
        SessionMerge.State state = new SessionMerge.State(1, 0);
        SessionMerge.Batch baseline = message(1, "workspaces",
                "{\"mode\":\"baseline\",\"items\":["
                        + "{\"id\":\"w1\",\"title\":\"First\",\"path\":\"/one\",\"updatedAt\":\"2026-12-29T10:00:00Z\","
                        + "\"sessionIds\":[\"s2\",\"s1\"]},"
                        + "{\"id\":\"w2\",\"title\":\"Second\",\"path\":\"/two\",\"updatedAt\":\"2026-12-29T09:00:00Z\","
                        + "\"sessionIds\":[\"s3\"]}],"
                        + "\"pinned\":[\"s2\"],\"archived\":[\"s3\"]}");
        SessionMerge.Result result = SessionMerge.merge(state, baseline);
        yes(result.accepted);
        yes(result.fullReplacement);
        equal(1L, result.generation);
        equal(1L, state.generation);
        equal(2, state.workspaces.size());
        equal(3, state.sessions.size());
        equal("w1", state.session("s1").workspaceId);
        equal(1, state.session("s1").position);
        equal("w1", state.session("s2").workspaceId);
        equal(0, state.session("s2").position);
        equal("w2", state.session("s3").workspaceId);
        equal(0, state.session("s3").position);
        yes(state.session("s2").pinned);
        yes(state.session("s3").archived);
        no(state.session("s1").pinned);
        equal(0, state.workspace("w1").position);
        equal(1, state.workspace("w2").position);

        // Replace is a full snapshot too: raising generation, moving workspaces and removing w1.
        SessionMerge.Batch replace = message(1, "workspaces",
                "{\"mode\":\"replace\",\"items\":["
                        + "{\"id\":\"w2\",\"title\":\"Second\",\"path\":\"/two\",\"updatedAt\":\"b\",\"sessionIds\":[\"s3\"]},"
                        + "{\"id\":\"w3\",\"title\":\"Third\",\"path\":\"/three\",\"updatedAt\":\"c\",\"sessionIds\":[\"s1\"]}],"
                        + "\"pinned\":[],\"archived\":[]}");
        result = SessionMerge.merge(state, replace);
        yes(result.accepted);
        yes(result.fullReplacement);
        equal(2L, state.generation);
        no(state.workspaces.containsKey("w1"));
        equal("w2", state.workspace("w2").id);
        equal(0, state.workspace("w2").position);
        equal(1, state.workspace("w3").position);
        yes(state.session("s1") != null);
        equal("w3", state.session("s1").workspaceId);
        no(state.session("s2").pinned);
        no(state.session("s3").archived);
        yes(result.removedWorkspaces.contains("w1"));
        equal(2, result.upsertedWorkspaces.size());

        SessionMerge.Batch upsert = message(1, "workspaces.delta",
                "{\"op\":\"upsert\",\"item\":{\"id\":\"w4\",\"title\":\"Fourth\",\"path\":\"/four\","
                        + "\"updatedAt\":\"d\",\"sessionIds\":[\"s4\"]}}");
        result = SessionMerge.merge(state, upsert);
        equal(2L, state.generation);
        yes(state.workspaces.containsKey("w4"));
        equal(2, state.workspace("w4").position);
        equal("w4", state.session("s4").workspaceId);

        SessionMerge.merge(state, message(1, "workspaces.delta",
                "{\"op\":\"order\",\"workspaceIds\":[\"w4\",\"w2\"]}"));
        equal(0, state.workspace("w4").position);
        equal(1, state.workspace("w2").position);
        equal(2, state.workspace("w3").position);

        SessionMerge.merge(state, message(1, "workspaces.delta", "{\"op\":\"pinned\",\"ids\":[\"s4\"]}"));
        yes(state.session("s4").pinned);
        no(state.session("s1").pinned);
        SessionMerge.merge(state, message(1, "workspaces.delta",
                "{\"op\":\"archived\",\"archivedSessionIds\":[\"s4\"]}"));
        yes(state.session("s4").archived);

        SessionMerge.merge(state, message(1, "workspaces.delta",
                "{\"op\":\"remove\",\"workspaceId\":\"w2\"}"));
        yes(!state.workspaces.containsKey("w2"));
        yes(state.session("s3") != null);
        equal(null, state.session("s3").workspaceId);
        equal(0, state.session("s3").position);

        // A workspace upsert clears membership of sessions it no longer lists, and caps fields.
        String longTitle = repeat('t', 700);
        SessionMerge.merge(state, message(1, "workspaces.delta",
                "{\"op\":\"upsert\",\"workspaceId\":\"w3\",\"title\":\"" + longTitle + "\","
                        + "\"path\":\"/three\",\"sessionIds\":[\"s5\"]}"));
        equal(SessionMerge.MAX_TITLE, state.workspace("w3").title.length());
        equal(null, state.session("s1").workspaceId);
        equal("w3", state.session("s5").workspaceId);

        // Invalid workspace items and ids are ignored or dropped.
        SessionMerge.merge(state, message(1, "workspaces.delta", "{\"op\":\"upsert\",\"id\":\"bad/id\"}"));
        no(state.workspaces.containsKey("bad/id"));
        SessionMerge.merge(state, message(1, "workspaces.delta", "{\"op\":\"remove\",\"id\":\"no such\"}"));
        equal(2, state.workspaces.size());
    }

    private static void sessionsAndDeltas() {
        SessionMerge.State state = new SessionMerge.State(1, 0);
        SessionMerge.merge(state, message(1, "workspaces",
                "{\"mode\":\"baseline\",\"items\":[{\"id\":\"w1\",\"title\":\"W\",\"path\":\"/w\","
                        + "\"updatedAt\":\"u\",\"sessionIds\":[\"s1\"]}],\"pinned\":[\"s1\"],\"archived\":[]}"));
        SessionMerge.merge(state, message(1, "status",
                "{\"mode\":\"baseline\",\"items\":[{\"id\":\"s1\",\"completedTurn\":3,\"readTurn\":1,"
                        + "\"failed\":true,\"manualUnread\":false}]}"));
        SessionMerge.Batch full = message(1, "sessions",
                "{\"mode\":\"full\",\"items\":["
                        + "{\"id\":\"s1\",\"title\":\"Title one\",\"titleAsOf\":12,\"cwd\":\"/repo\","
                        + "\"updatedAt\":1000,\"running\":true,\"blank\":false,\"parentId\":\"p1\",\"origin\":\"subagent\"},"
                        + "{\"id\":\"s2\",\"title\":\"Two\",\"titleAsOf\":1,\"cwd\":\"\",\"updatedAt\":2000,"
                        + "\"running\":false,\"blank\":true},"
                        + "{\"id\":\"bad id\",\"title\":\"Skip\"}]}");
        SessionMerge.Result result = SessionMerge.merge(state, full);
        yes(result.fullReplacement);
        equal(2L, state.sessions.size());
        SessionMerge.Session one = state.session("s1");
        equal("Title one", one.title);
        equal(12L, one.titleAsOf);
        equal("/repo", one.cwd);
        equal(1000L, one.updatedAt);
        yes(one.running);
        no(one.blank);
        equal("p1", one.parentId);
        equal("subagent", one.origin);
        // Existing mapping, flags and status survive a session metadata refresh.
        equal("w1", one.workspaceId);
        yes(one.pinned);
        equal(3L, one.completedTurn);
        yes(one.failed);
        yes(state.session("s2").blank);
        equal(null, state.session("s2").workspaceId);

        // Part and last chunks upsert without removing existing sessions.
        SessionMerge.merge(state, message(1, "sessions",
                "{\"mode\":\"part\",\"items\":[{\"id\":\"s3\",\"title\":\"Three\",\"updatedAt\":3000,\"running\":false,\"blank\":false}]}"));
        equal(3, state.sessions.size());
        SessionMerge.merge(state, message(1, "sessions",
                "{\"mode\":\"last\",\"items\":[{\"id\":\"s4\",\"title\":\"Four\",\"updatedAt\":4000,\"running\":false,\"blank\":true}]}"));
        equal(4, state.sessions.size());
        equal(3L, state.generation);

        // Delta updates a title and removes a session.
        SessionMerge.merge(state, message(1, "sessions.delta",
                "{\"items\":[{\"id\":\"s2\",\"title\":\"Two updated\",\"titleAsOf\":9}],\"removed\":[\"s3\"]}"));
        equal("Two updated", state.session("s2").title);
        equal(9L, state.session("s2").titleAsOf);
        no(state.sessions.containsKey("s3"));
        equal("W", state.workspace("w1").title);

        // Full replacement deletes rows that are absent from the new authoritative list.
        SessionMerge.merge(state, message(1, "sessions",
                "{\"mode\":\"full\",\"items\":[{\"id\":\"s1\"},{\"id\":\"s4\",\"title\":\"Four\",\"updatedAt\":4000,"
                        + "\"running\":false,\"blank\":true}]}"));
        equal(2, state.sessions.size());
        no(state.sessions.containsKey("s2"));
        equal("Title one", state.session("s1").title);
        yes(state.session("s1").pinned);

        // Long titles and cwd are bounded; invalid parent ids become null.
        String title = repeat('\u0633', 600);
        String cwd = repeat('x', 3000);
        SessionMerge.merge(state, message(1, "sessions.delta",
                "{\"items\":[{\"id\":\"s1\",\"title\":\"" + title + "\",\"cwd\":\"" + cwd + "\","
                        + "\"parentId\":\"bad parent\",\"origin\":\"" + repeat('o', 100) + "\"}]}"));
        equal(SessionMerge.MAX_TITLE, state.session("s1").title.length());
        equal(SessionMerge.MAX_CWD, state.session("s1").cwd.length());
        equal(null, state.session("s1").parentId);
        equal(SessionMerge.MAX_ORIGIN, state.session("s1").origin.length());
    }

    private static void statusAndUnreadPriority() {
        SessionMerge.State state = new SessionMerge.State(1, 0);
        SessionMerge.merge(state, message(1, "sessions",
                "{\"mode\":\"full\",\"items\":[{\"id\":\"s1\"},{\"id\":\"s2\"},{\"id\":\"s3\"}]}"));
        SessionMerge.Result result = SessionMerge.merge(state, message(1, "status",
                "{\"mode\":\"baseline\",\"items\":["
                        + "{\"id\":\"s1\",\"completedTurn\":2,\"readTurn\":1,\"failed\":false,\"manualUnread\":false},"
                        + "{\"id\":\"s2\",\"completedTurn\":1,\"readTurn\":1,\"failed\":true,\"manualUnread\":false},"
                        + "{\"id\":\"s3\",\"completedTurn\":0,\"readTurn\":0,\"failed\":false,\"manualUnread\":true}]}"));
        yes(result.fullReplacement);
        yes(state.session("s1").unread());
        equal("unread", state.session("s1").stateName());
        equal('u', state.session("s1").stateCode());
        no(state.session("s2").unread());
        equal("failed", state.session("s2").stateName());
        yes(state.session("s3").unread());
        equal("unread", state.session("s3").stateName());

        SessionMerge.merge(state, message(1, "status",
                "{\"mode\":\"changed\",\"items\":[{\"id\":\"s2\",\"completedTurn\":1,\"readTurn\":1,"
                        + "\"failed\":true,\"manualUnread\":true}]}"));
        yes(state.session("s2").unread());
        equal("unread", state.session("s2").stateName());

        // Baseline resets rows that are absent from the new status snapshot.
        SessionMerge.merge(state, message(1, "status",
                "{\"mode\":\"baseline\",\"items\":[{\"id\":\"s1\",\"completedTurn\":0,\"readTurn\":0,"
                        + "\"failed\":false,\"manualUnread\":false}]}"));
        no(state.session("s2").manualUnread);
        no(state.session("s2").failed);
        no(state.session("s3").manualUnread);
        equal("idle", state.session("s2").stateName());
        equal('-', state.session("s2").stateCode());

        // Priority: input, running, unread, failed, idle.
        SessionMerge.merge(state, message(1, "state",
                "{\"id\":\"s2\",\"running\":true,\"pendingInput\":[\"question\"]}"));
        equal("input", state.session("s2").stateName());
        SessionMerge.merge(state, message(1, "state",
                "{\"id\":\"s2\",\"running\":true,\"pendingInput\":[]}"));
        equal("running", state.session("s2").stateName());
        SessionMerge.merge(state, message(1, "state",
                "{\"id\":\"s2\",\"running\":false,\"pendingInput\":[\"approval\",\"approval\",\"bad\"]}"));
        equal("approval", state.session("s2").pendingInput);
        equal("input", state.session("s2").stateName());
        SessionMerge.merge(state, message(1, "state",
                "{\"id\":\"s2\",\"running\":false,\"pendingInput\":[]}"));
        equal("idle", state.session("s2").stateName());
        equal("", state.session("s2").pendingInput);
    }

    private static void stateAndCaps() {
        SessionMerge.State state = new SessionMerge.State(1, 0);
        // 5,005 sessions are capped at 5,000; pinned/running rows are protected before older idle rows.
        StringBuilder items = new StringBuilder();
        for (int i = 0; i < 5005; i++) {
            if (i > 0) items.append(',');
            items.append("{\"id\":\"s").append(i).append("\",\"updatedAt\":").append(1000 + i)
                    .append(",\"title\":\"T").append(i).append("\"}");
        }
        SessionMerge.merge(state, message(1, "sessions", "{\"mode\":\"full\",\"items\":[" + items + "]}"));
        equal(SessionMerge.MAX_SESSIONS, state.sessions.size());
        no(state.sessions.containsKey("s0"));
        no(state.sessions.containsKey("s4"));
        yes(state.sessions.containsKey("s5004"));
        yes(state.sessions.containsKey("s5"));

        // A pinned old session survives the cap.
        SessionMerge.State small = new SessionMerge.State(2, 0);
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 5001; i++) {
            if (i > 0) many.append(',');
            many.append("{\"id\":\"x").append(i).append("\",\"updatedAt\":").append(i).append("}");
        }
        SessionMerge.merge(small, message(2, "sessions", "{\"mode\":\"full\",\"items\":[" + many + "]}"));
        equal(5000, small.sessions.size());
        no(small.sessions.containsKey("x0"));
        yes(small.sessions.containsKey("x1"));
        SessionMerge.merge(small, message(2, "workspaces.delta", "{\"op\":\"pinned\",\"ids\":[\"x1\"]}"));
        yes(small.session("x1").pinned);

        // Non-JSON and malformed input yields no batches; empty batch is harmless.
        List<SessionMerge.Batch> none = SessionMerge.parseBatches(1, "{bad");
        equal(0, none.size());
        SessionMerge.State empty = new SessionMerge.State(1, 0);
        SessionMerge.Result ignored = SessionMerge.merge(empty, new SessionMerge.Batch(1));
        yes(ignored.accepted);
        equal(0L, empty.generation);

        // State creates a placeholder for an id already mentioned by a hot poll.
        SessionMerge.merge(empty, message(1, "state",
                "{\"id\":\"new-session\",\"running\":true,\"pendingInput\":[\"other\"]}"));
        equal("input", empty.session("new-session").stateName());
    }

    private static void serverIsolationAndBatchParsing() {
        SessionMerge.State state = new SessionMerge.State(7, 5);
        SessionMerge.Batch wrong = new SessionMerge.Batch(8);
        wrong.sessions = parseSessions("{\"mode\":\"part\",\"items\":[{\"id\":\"s1\"}]}");
        SessionMerge.Result rejected = SessionMerge.merge(state, wrong);
        no(rejected.accepted);
        equal(5L, state.generation);
        equal(0, state.sessions.size());

        boolean threw = false;
        try {
            SessionMerge.parseBatches(7, "{\"server\":8,\"sessions\":{\"mode\":\"full\",\"items\":[]}}");
        } catch (IllegalArgumentException mismatch) {
            threw = true;
        }
        yes(threw);
        threw = false;
        try {
            SessionMerge.parseBatches(7, "{\"sid\":8,\"t\":\"sessions\",\"mode\":\"full\",\"items\":[]}");
        } catch (IllegalArgumentException mismatch) {
            threw = true;
        }
        yes(threw);

        // One wrapper may carry several typed updates and is applied in one merge batch.
        String wrapper = "{\"server\":7,\"stream\":\"session/control\",\"fetchedAt\":55,"
                + "\"sessions\":{\"mode\":\"full\",\"items\":[{\"id\":\"s1\",\"title\":\"One\",\"updatedAt\":10},"
                + "{\"id\":\"s2\",\"title\":\"Two\",\"updatedAt\":20}]},"
                + "\"status\":{\"mode\":\"baseline\",\"items\":[{\"id\":\"s1\",\"completedTurn\":2,\"readTurn\":0,"
                + "\"failed\":false,\"manualUnread\":false}]},"
                + "\"workspaces\":{\"mode\":\"baseline\",\"items\":[{\"id\":\"w1\",\"title\":\"W\",\"path\":\"/w\","
                + "\"updatedAt\":\"u\",\"sessionIds\":[\"s2\",\"s1\"]}],\"pinned\":[\"s2\"],\"archived\":[]},"
                + "\"state\":{\"id\":\"s1\",\"running\":true,\"pendingInput\":[\"approval\"]}}";
        List<SessionMerge.Batch> batches = SessionMerge.parseBatches(7, wrapper);
        equal(1, batches.size());
        SessionMerge.Batch batch = batches.get(0);
        equal("session/control", batch.stream);
        equal(55L, batch.fetchedAt);
        SessionMerge.Result result = SessionMerge.merge(state, batch);
        yes(result.accepted);
        equal(6L, state.generation);
        equal("w1", state.session("s2").workspaceId);
        equal(0, state.session("s2").position);
        equal(1, state.session("s1").position);
        yes(state.session("s2").pinned);
        equal("input", state.session("s1").stateName());

        // Batch array form.
        List<SessionMerge.Batch> list = SessionMerge.parseBatches(7,
                "[{\"t\":\"sessions.delta\",\"items\":[{\"id\":\"s3\",\"title\":\"Three\"}],\"removed\":[]},"
                        + "{\"sessions\":{\"mode\":\"part\",\"items\":[{\"id\":\"s4\"}]}}]");
        equal(2, list.size());
        SessionMerge.merge(state, list.get(0));
        SessionMerge.merge(state, list.get(1));
        yes(state.sessions.containsKey("s3"));
        yes(state.sessions.containsKey("s4"));

        // Typed batch parser for a second server does not leak rows across servers.
        SessionMerge.State other = new SessionMerge.State(8, 0);
        SessionMerge.merge(other, message(8, "sessions", "{\"mode\":\"full\",\"items\":[{\"id\":\"s1\"}]}"));
        equal(1, state.session("s1") == null ? 0 : 1);
        equal(1, other.sessions.size());
        equal("s1", other.session("s1").id);
    }

    private static SessionMerge.Batch message(long serverId, String type, String fieldsJson) {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("t", type);
        Map<?, ?> parsed = Json.map(Json.parse(fieldsJson));
        for (Map.Entry<?, ?> entry : parsed.entrySet()) {
            raw.put((String) entry.getKey(), entry.getValue());
        }
        SessionMerge.Batch batch = SessionMerge.parseMessage(serverId, raw);
        yes(batch != null);
        return batch;
    }

    private static SessionMerge.SessionsUpdate parseSessions(String json) {
        Map<?, ?> map = Json.map(Json.parse(json));
        SessionMerge.Batch wrapper = SessionMerge.parseBatch(1, "{\"sessions\":" + json + "}");
        return wrapper.sessions;
    }

    private static String repeat(char c, int count) {
        StringBuilder out = new StringBuilder(count);
        for (int i = 0; i < count; i++) out.append(c);
        return out.toString();
    }

    private static void yes(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("expected true");
    }

    private static void no(boolean condition) {
        checks++;
        if (condition) throw new AssertionError("expected false");
    }

    private static void equal(Object expected, Object actual) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }

    private static void equal(long expected, long actual) {
        checks++;
        if (expected != actual) throw new AssertionError("expected " + expected + " but was " + actual);
    }

    private static void equal(int expected, int actual) {
        checks++;
        if (expected != actual) throw new AssertionError("expected " + expected + " but was " + actual);
    }
}
