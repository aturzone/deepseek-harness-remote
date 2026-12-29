package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure merge rules for one server's workspaces, sessions, reading status and live state.
 *
 * <p>All state is keyed by the server id passed to the batch; a batch for another server is
 * rejected without touching the state. Every baseline, full session list or status baseline is a
 * full replacement and raises the store generation by one. Partial session chunks, deltas, status
 * changes and state polls merge into the existing rows. Ids must match
 * {@code [A-Za-z0-9_.:-]{1,128}}, titles are bounded to 512 UTF-16 units and a server holds at most
 * 5,000 sessions. The merge itself uses no Android types and is tested on a plain JVM.
 */
final class SessionMerge {
    private SessionMerge() {}

    static final int MAX_SESSIONS = 5000;
    static final int MAX_WORKSPACES = 1000;
    static final int MAX_TITLE = 512;
    static final int MAX_PATH = 1024;
    static final int MAX_CWD = 2048;
    static final int MAX_ORIGIN = 64;
    static final int MAX_UPDATED_TEXT = 64;
    static final int MAX_PENDING = 3;

    static final String STATE_INPUT = "input";
    static final String STATE_RUNNING = "running";
    static final String STATE_UNREAD = "unread";
    static final String STATE_FAILED = "failed";
    static final String STATE_IDLE = "idle";

    static final String WORKSPACE_BASELINE = "baseline";
    static final String WORKSPACE_REPLACE = "replace";
    static final String WORKSPACE_UPSERT = "upsert";
    static final String WORKSPACE_REMOVE = "remove";
    static final String WORKSPACE_ORDER = "order";
    static final String WORKSPACE_ARCHIVED = "archived";
    static final String WORKSPACE_PINNED = "pinned";

    static final String SESSION_FULL = "full";
    static final String SESSION_PART = "part";
    static final String SESSION_LAST = "last";

    static final String STATUS_BASELINE = "baseline";
    static final String STATUS_CHANGED = "changed";

    private static final Pattern ID = Pattern.compile("^[A-Za-z0-9_.:-]{1,128}$");

    /** Whether an id may be stored and shown by the drawer, bridge and widget snapshot. */
    static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    /** Bound a string to at most {@code max} UTF-16 units without splitting a surrogate pair. */
    static String bound(String value, int max) {
        if (value == null) return "";
        if (value.length() <= max) return value;
        int end = max;
        if (end > 0 && Character.isHighSurrogate(value.charAt(end - 1))
                && end < value.length() && Character.isLowSurrogate(value.charAt(end))) {
            end--;
        }
        return value.substring(0, end);
    }

    private static long nonNegative(long value) {
        return Math.max(0L, value);
    }

    static final class Workspace {
        String id = "";
        String title = "";
        String path = "";
        int position;
        String updatedAt = "";
        /** Parsed sessionIds of one incoming workspace item; not persisted on the row itself. */
        List<String> sessionIds = Collections.emptyList();

        Workspace() {}

        Workspace(String id, String title, String path, int position, String updatedAt) {
            this.id = id;
            this.title = title;
            this.path = path;
            this.position = position;
            this.updatedAt = updatedAt;
        }
    }

    static final class Session {
        String id = "";
        String workspaceId;
        int position;
        String title = "";
        long titleAsOf;
        String cwd = "";
        long updatedAt;
        boolean running;
        boolean blank;
        /** Canonical comma-separated subset of approval, question, other; empty when none. */
        String pendingInput = "";
        long completedTurn;
        long readTurn;
        boolean manualUnread;
        boolean failed;
        boolean pinned;
        boolean archived;
        String parentId;
        String origin;

        Session() {}

        Session(String id) {
            this.id = id;
        }

        boolean needsInput() {
            return pendingInput != null && !pendingInput.isEmpty();
        }

        boolean unread() {
            return manualUnread || completedTurn > readTurn;
        }

        /** Priority order of the row mark: input, running, unread, failed, idle. */
        String stateName() {
            if (needsInput()) return STATE_INPUT;
            if (running) return STATE_RUNNING;
            if (unread()) return STATE_UNREAD;
            if (failed) return STATE_FAILED;
            return STATE_IDLE;
        }

        /** One-letter wire code of {@link #stateName()}: i, r, u, f or -. */
        char stateCode() {
            switch (stateName()) {
                case STATE_INPUT:
                    return 'i';
                case STATE_RUNNING:
                    return 'r';
                case STATE_UNREAD:
                    return 'u';
                case STATE_FAILED:
                    return 'f';
                default:
                    return '-';
            }
        }
    }

    /** All cached rows of one server. Mutable inside a merge and owned by one store transaction. */
    static final class State {
        final long serverId;
        long generation;
        final LinkedHashMap<String, Workspace> workspaces = new LinkedHashMap<>();
        final LinkedHashMap<String, Session> sessions = new LinkedHashMap<>();

        State(long serverId, long generation) {
            this.serverId = serverId;
            this.generation = Math.max(0, generation);
        }

        Workspace workspace(String id) {
            return workspaces.get(id);
        }

        Session session(String id) {
            return sessions.get(id);
        }

        List<Workspace> sortedWorkspaces() {
            List<Workspace> out = new ArrayList<>(workspaces.values());
            Collections.sort(out, new Comparator<Workspace>() {
                @Override
                public int compare(Workspace a, Workspace b) {
                    if (a.position != b.position) return Integer.compare(a.position, b.position);
                    return a.id.compareTo(b.id);
                }
            });
            return out;
        }

        List<Session> sortedSessions() {
            List<Session> out = new ArrayList<>(sessions.values());
            Collections.sort(out, new Comparator<Session>() {
                @Override
                public int compare(Session a, Session b) {
                    if (a.updatedAt != b.updatedAt) return Long.compare(b.updatedAt, a.updatedAt);
                    if (a.position != b.position) return Integer.compare(a.position, b.position);
                    return a.id.compareTo(b.id);
                }
            });
            return out;
        }
    }

    /** One typed batch of bridge updates. */
    static final class Batch {
        final long serverId;
        String stream = "";
        long fetchedAt;
        WorkspacesUpdate workspaces;
        SessionsUpdate sessions;
        StatusUpdate status;
        StateUpdate state;

        Batch(long serverId) {
            this.serverId = serverId;
        }

        boolean isEmpty() {
            return workspaces == null && sessions == null && status == null && state == null;
        }

        boolean fullReplacement() {
            if (workspaces != null && (WORKSPACE_BASELINE.equals(workspaces.op)
                    || WORKSPACE_REPLACE.equals(workspaces.op))) {
                return true;
            }
            if (sessions != null && SESSION_FULL.equals(sessions.mode)) return true;
            return status != null && STATUS_BASELINE.equals(status.mode);
        }
    }

    static final class WorkspacesUpdate {
        String op;
        List<Workspace> items = Collections.emptyList();
        Workspace item;
        String workspaceId;
        List<String> ids = Collections.emptyList();
        boolean pinnedPresent;
        boolean archivedPresent;
        List<String> pinned = Collections.emptyList();
        List<String> archived = Collections.emptyList();
    }

    static final class SessionsUpdate {
        String mode;
        List<SessionItem> items = Collections.emptyList();
        List<String> removed = Collections.emptyList();
    }

    static final class SessionItem {
        String id;
        boolean hasTitle;
        String title;
        boolean hasTitleAsOf;
        long titleAsOf;
        boolean hasCwd;
        String cwd;
        boolean hasUpdatedAt;
        long updatedAt;
        boolean hasRunning;
        boolean running;
        boolean hasBlank;
        boolean blank;
        boolean hasParentId;
        String parentId;
        boolean hasOrigin;
        String origin;
    }

    static final class StatusUpdate {
        String mode;
        List<StatusItem> items = Collections.emptyList();
    }

    static final class StatusItem {
        String id;
        long completedTurn;
        long readTurn;
        boolean failed;
        boolean manualUnread;
    }

    static final class StateUpdate {
        String id;
        boolean hasRunning;
        boolean running;
        boolean hasPendingInput;
        List<String> pendingInput = Collections.emptyList();
    }

    /** Row-level delta from applying one batch to a state. */
    static final class Result {
        boolean accepted;
        boolean fullReplacement;
        long generation;
        final List<Workspace> upsertedWorkspaces = new ArrayList<>();
        final List<String> removedWorkspaces = new ArrayList<>();
        final List<Session> upsertedSessions = new ArrayList<>();
        final List<String> removedSessions = new ArrayList<>();
    }

    // ---------------------------------------------------------------------------------------------
    // Parsing

    /**
     * Parse one wrapper, message or array of batches for {@code serverId}. A {@code server}/{@code sid}
     * field that names another server rejects the input; empty input gives an empty list.
     */
    static List<Batch> parseBatches(long serverId, String json) {
        if (json == null || json.trim().isEmpty()) return Collections.emptyList();
        Object root;
        try {
            root = Json.parse(json);
        } catch (Json.ParseException invalid) {
            return Collections.emptyList();
        }
        List<Batch> out = new ArrayList<>();
        if (root instanceof List) {
            for (Object item : (List<?>) root) {
                if (item instanceof Map) parseInto(serverId, (Map<?, ?>) item, out);
            }
            return out;
        }
        if (root instanceof Map) parseInto(serverId, (Map<?, ?>) root, out);
        return out;
    }

    /** Parse one wrapper or message; returns an empty batch when the input is not a valid batch. */
    static Batch parseBatch(long serverId, String json) {
        List<Batch> batches = parseBatches(serverId, json);
        if (batches.isEmpty()) return new Batch(serverId);
        return batches.get(0);
    }

    /** Parse a JSON batch string for an already validated server; malformed fields become an empty batch. */
    static Batch parseBatchForServer(long serverId, String json) {
        List<Batch> batches = parseBatches(serverId, json);
        Batch merged = new Batch(serverId);
        for (Batch batch : batches) {
            if (batch.workspaces != null) merged.workspaces = batch.workspaces;
            if (batch.sessions != null) merged.sessions = batch.sessions;
            if (batch.status != null) merged.status = batch.status;
            if (batch.state != null) merged.state = batch.state;
            if (!batch.stream.isEmpty()) merged.stream = batch.stream;
            if (batch.fetchedAt > 0) merged.fetchedAt = batch.fetchedAt;
        }
        return merged;
    }

    private static void parseInto(long serverId, Map<?, ?> map, List<Batch> out) {
        if (map == null) return;
        Object serverField = map.get("server");
        if (!(serverField instanceof Number)) serverField = map.get("sid");
        if (serverField instanceof Number) {
            long other = Json.longValue(serverField, 0);
            if (other > 0 && other != serverId) {
                throw new IllegalArgumentException("server mismatch");
            }
        }
        if (map.get("batches") instanceof List) {
            for (Object item : (List<?>) map.get("batches")) {
                if (item instanceof Map) parseInto(serverId, (Map<?, ?>) item, out);
            }
            return;
        }
        if (map.get("t") instanceof String) {
            Batch batch = parseMessage(serverId, map);
            if (batch != null && !batch.isEmpty()) out.add(batch);
            return;
        }
        Batch batch = new Batch(serverId);
        if (map.get("stream") instanceof String) batch.stream = bound((String) map.get("stream"), 64);
        batch.fetchedAt = nonNegative(Json.longValue(map.get("fetchedAt"), 0));
        Object workspaces = map.get("workspaces");
        if (workspaces instanceof Map) {
            Map<?, ?> ws = (Map<?, ?>) workspaces;
            if (ws.get("op") instanceof String) {
                batch.workspaces = parseWorkspacesDelta(ws);
            } else {
                batch.workspaces = parseWorkspaces(ws);
            }
        }
        Object sessions = map.get("sessions");
        if (sessions instanceof Map) {
            batch.sessions = parseSessions((Map<?, ?>) sessions);
        }
        Object status = map.get("status");
        if (status instanceof Map) {
            batch.status = parseStatus((Map<?, ?>) status);
        }
        Object state = map.get("state");
        if (state instanceof Map) {
            batch.state = parseState((Map<?, ?>) state);
        }
        if (!batch.isEmpty()) out.add(batch);
    }

    /** Parse one bridge page message object (already envelope-validated by the caller). */
    static Batch parseMessage(long serverId, Map<?, ?> message) {
        if (message == null) return null;
        String type = Json.string(message.get("t"));
        if (type == null) return null;
        Batch batch = new Batch(serverId);
        switch (type) {
            case "workspaces":
                batch.stream = "workspace/follow";
                batch.workspaces = parseWorkspaces(message);
                break;
            case "workspaces.delta":
                batch.stream = "workspace/follow";
                batch.workspaces = parseWorkspacesDelta(message);
                break;
            case "sessions":
                batch.stream = "session/list";
                batch.sessions = parseSessions(message);
                break;
            case "sessions.delta":
                batch.stream = "session/control";
                batch.sessions = parseSessionsDelta(message);
                break;
            case "status":
                batch.stream = "sessionStatus/follow";
                batch.status = parseStatus(message);
                break;
            case "state":
                batch.stream = "session/state";
                batch.state = parseState(message);
                break;
            default:
                return null;
        }
        return batch.isEmpty() ? null : batch;
    }

    private static WorkspacesUpdate parseWorkspaces(Map<?, ?> map) {
        WorkspacesUpdate update = new WorkspacesUpdate();
        String mode = Json.string(map.get("mode"));
        update.op = WORKSPACE_REPLACE.equals(mode) ? WORKSPACE_REPLACE : WORKSPACE_BASELINE;
        List<Workspace> items = new ArrayList<>();
        if (map.get("items") instanceof List) {
            for (Object raw : (List<?>) map.get("items")) {
                if (items.size() >= MAX_WORKSPACES) break;
                Workspace workspace = parseWorkspace(raw instanceof Map ? (Map<?, ?>) raw : null);
                if (workspace != null) items.add(workspace);
            }
        }
        update.items = items;
        if (map.containsKey("pinned") || map.containsKey("pinnedSessionIds")) {
            update.pinnedPresent = true;
            update.pinned = parseIds(map.containsKey("pinned") ? map.get("pinned") : map.get("pinnedSessionIds"));
        } else {
            update.pinnedPresent = true;
            update.pinned = Collections.emptyList();
        }
        if (map.containsKey("archived") || map.containsKey("archivedSessionIds")) {
            update.archivedPresent = true;
            update.archived = parseIds(map.containsKey("archived") ? map.get("archived") : map.get("archivedSessionIds"));
        } else {
            update.archivedPresent = true;
            update.archived = Collections.emptyList();
        }
        return update;
    }

    private static WorkspacesUpdate parseWorkspacesDelta(Map<?, ?> map) {
        WorkspacesUpdate update = new WorkspacesUpdate();
        String op = Json.string(map.get("op"));
        update.op = op;
        if (WORKSPACE_UPSERT.equals(op)) {
            Map<?, ?> itemMap = null;
            if (map.get("item") instanceof Map) itemMap = (Map<?, ?>) map.get("item");
            else if (map.get("workspace") instanceof Map) itemMap = (Map<?, ?>) map.get("workspace");
            else itemMap = map;
            update.item = parseWorkspace(itemMap);
        } else if (WORKSPACE_REMOVE.equals(op)) {
            String id = Json.string(map.get("id"));
            if (id == null) id = Json.string(map.get("workspaceId"));
            update.workspaceId = id;
        } else if (WORKSPACE_ORDER.equals(op)) {
            Object raw = map.containsKey("ids") ? map.get("ids") : map.get("workspaceIds");
            update.ids = parseIds(raw);
        } else if (WORKSPACE_ARCHIVED.equals(op)) {
            update.archivedPresent = true;
            Object raw = map.containsKey("ids") ? map.get("ids")
                    : map.containsKey("archived") ? map.get("archived") : map.get("archivedSessionIds");
            update.archived = parseIds(raw);
        } else if (WORKSPACE_PINNED.equals(op)) {
            update.pinnedPresent = true;
            Object raw = map.containsKey("ids") ? map.get("ids")
                    : map.containsKey("pinned") ? map.get("pinned") : map.get("pinnedSessionIds");
            update.pinned = parseIds(raw);
        }
        return update;
    }

    private static List<String> parseIds(Object raw) {
        List<String> out = new ArrayList<>();
        if (!(raw instanceof List)) return out;
        Set<String> seen = new HashSet<>();
        for (Object value : (List<?>) raw) {
            if (out.size() >= MAX_SESSIONS) break;
            String id = Json.string(value);
            if (validId(id) && seen.add(id)) out.add(id);
        }
        return out;
    }

    private static Workspace parseWorkspace(Map<?, ?> map) {
        if (map == null) return null;
        String id = Json.string(map.get("id"));
        if (id == null) id = Json.string(map.get("workspaceId"));
        if (!validId(id)) return null;
        Workspace workspace = new Workspace();
        workspace.id = id;
        workspace.title = bound(Json.string(map.get("title")) == null ? "" : Json.string(map.get("title")), MAX_TITLE);
        String path = Json.string(map.get("path"));
        workspace.path = bound(path == null ? "" : path, MAX_PATH);
        String updated = Json.string(map.get("updatedAt"));
        workspace.updatedAt = bound(updated == null ? "" : updated, MAX_UPDATED_TEXT);
        List<String> sessionIds = new ArrayList<>();
        if (map.get("sessionIds") instanceof List) {
            Set<String> seen = new HashSet<>();
            for (Object raw : (List<?>) map.get("sessionIds")) {
                if (sessionIds.size() >= MAX_SESSIONS) break;
                String sessionId = Json.string(raw);
                if (validId(sessionId) && seen.add(sessionId)) sessionIds.add(sessionId);
            }
        }
        workspace.sessionIds = sessionIds;
        return workspace;
    }

    private static SessionsUpdate parseSessions(Map<?, ?> map) {
        SessionsUpdate update = new SessionsUpdate();
        String mode = Json.string(map.get("mode"));
        if (SESSION_PART.equals(mode) || SESSION_LAST.equals(mode)) update.mode = mode;
        else update.mode = SESSION_FULL;
        update.items = parseSessionItems(map.get("items"));
        update.removed = Collections.emptyList();
        return update;
    }

    private static SessionsUpdate parseSessionsDelta(Map<?, ?> map) {
        SessionsUpdate update = new SessionsUpdate();
        update.mode = "delta";
        update.items = parseSessionItems(map.get("items"));
        Object raw = map.containsKey("removed") ? map.get("removed")
                : map.containsKey("removedIds") ? map.get("removedIds") : map.get("removedSessionIds");
        update.removed = parseIds(raw);
        return update;
    }

    private static List<SessionItem> parseSessionItems(Object raw) {
        List<SessionItem> items = new ArrayList<>();
        if (!(raw instanceof List)) return items;
        for (Object value : (List<?>) raw) {
            if (!(value instanceof Map)) continue;
            SessionItem item = parseSessionItem((Map<?, ?>) value);
            if (item != null) items.add(item);
        }
        return items;
    }

    private static SessionItem parseSessionItem(Map<?, ?> map) {
        String id = Json.string(map.get("id"));
        if (id == null) id = Json.string(map.get("sessionId"));
        if (!validId(id)) return null;
        SessionItem item = new SessionItem();
        item.id = id;
        if (map.containsKey("title")) {
            item.hasTitle = true;
            String title = Json.string(map.get("title"));
            item.title = bound(title == null ? "" : title, MAX_TITLE);
        }
        if (map.containsKey("titleAsOf")) {
            item.hasTitleAsOf = true;
            item.titleAsOf = nonNegative(Json.longValue(map.get("titleAsOf"), 0));
        }
        if (map.containsKey("cwd")) {
            item.hasCwd = true;
            String cwd = Json.string(map.get("cwd"));
            item.cwd = bound(cwd == null ? "" : cwd, MAX_CWD);
        }
        if (map.containsKey("updatedAt")) {
            item.hasUpdatedAt = true;
            item.updatedAt = nonNegative(Json.longValue(map.get("updatedAt"), 0));
        }
        if (map.containsKey("running")) {
            item.hasRunning = true;
            item.running = Json.booleanValue(map.get("running"), false);
        }
        if (map.containsKey("blank")) {
            item.hasBlank = true;
            item.blank = Json.booleanValue(map.get("blank"), false);
        }
        if (map.containsKey("parentId")) {
            item.hasParentId = true;
            String parent = Json.string(map.get("parentId"));
            item.parentId = validId(parent) ? parent : null;
        }
        if (map.containsKey("origin")) {
            item.hasOrigin = true;
            String origin = Json.string(map.get("origin"));
            item.origin = origin == null ? null : bound(origin, MAX_ORIGIN);
        }
        return item;
    }

    private static StatusUpdate parseStatus(Map<?, ?> map) {
        StatusUpdate update = new StatusUpdate();
        String mode = Json.string(map.get("mode"));
        update.mode = STATUS_CHANGED.equals(mode) ? STATUS_CHANGED : STATUS_BASELINE;
        List<StatusItem> items = new ArrayList<>();
        Object rawItems = map.get("items");
        if (rawItems instanceof List) {
            for (Object raw : (List<?>) rawItems) {
                if (items.size() >= MAX_SESSIONS) break;
                if (!(raw instanceof Map)) continue;
                StatusItem item = parseStatusItem((Map<?, ?>) raw);
                if (item != null) items.add(item);
            }
        } else if (map.get("state") instanceof Map) {
            StatusItem item = parseStatusItem((Map<?, ?>) map.get("state"));
            if (item != null) items.add(item);
        }
        update.items = items;
        return update;
    }

    private static StatusItem parseStatusItem(Map<?, ?> map) {
        String id = Json.string(map.get("id"));
        if (id == null) id = Json.string(map.get("sessionId"));
        if (!validId(id)) return null;
        StatusItem item = new StatusItem();
        item.id = id;
        item.completedTurn = nonNegative(Json.longValue(map.get("completedTurn"), 0));
        item.readTurn = nonNegative(Json.longValue(map.get("readTurn"), 0));
        item.failed = Json.booleanValue(map.get("failed"), false);
        item.manualUnread = Json.booleanValue(map.get("manualUnread"), false);
        return item;
    }

    private static StateUpdate parseState(Map<?, ?> map) {
        String id = Json.string(map.get("id"));
        if (id == null) id = Json.string(map.get("sessionId"));
        if (!validId(id)) return null;
        StateUpdate update = new StateUpdate();
        update.id = id;
        if (map.containsKey("running")) {
            update.hasRunning = true;
            update.running = Json.booleanValue(map.get("running"), false);
        }
        if (map.containsKey("pendingInput")) {
            update.hasPendingInput = true;
            update.pendingInput = parsePendingInput(map.get("pendingInput"));
        }
        return update;
    }

    static List<String> parsePendingInput(Object raw) {
        List<String> out = new ArrayList<>();
        if (!(raw instanceof List)) return out;
        for (Object value : (List<?>) raw) {
            String token = Json.string(value);
            if (token == null) continue;
            if (!"approval".equals(token) && !"question".equals(token) && !"other".equals(token)) continue;
            if (!out.contains(token)) out.add(token);
            if (out.size() >= MAX_PENDING) break;
        }
        return out;
    }

    static String joinPendingInput(List<String> tokens) {
        if (tokens == null || tokens.isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        for (String token : tokens) {
            if (!"approval".equals(token) && !"question".equals(token) && !"other".equals(token)) continue;
            if (out.length() > 0) out.append(',');
            out.append(token);
        }
        return out.toString();
    }

    // ---------------------------------------------------------------------------------------------
    // Merge

    /** Apply one batch to a mutable state and report the rows that changed. */
    static Result merge(State state, Batch batch) {
        Result result = new Result();
        result.generation = state.generation;
        if (state == null || batch == null || state.serverId <= 0 || batch.serverId <= 0
                || state.serverId != batch.serverId) {
            result.accepted = false;
            return result;
        }
        result.accepted = true;
        result.fullReplacement = batch.fullReplacement();
        if (result.fullReplacement) state.generation++;
        result.generation = state.generation;

        Set<String> changedWorkspaces = new LinkedHashSet<>();
        Set<String> deletedWorkspaces = new LinkedHashSet<>();
        Set<String> changedSessions = new LinkedHashSet<>();
        Set<String> deletedSessions = new LinkedHashSet<>();

        if (batch.sessions != null) applySessions(state, batch.sessions, changedSessions, deletedSessions);
        if (batch.status != null) applyStatus(state, batch.status, changedSessions);
        if (batch.workspaces != null) {
            applyWorkspaces(state, batch.workspaces, changedWorkspaces, deletedWorkspaces,
                    changedSessions, deletedSessions);
        }
        if (batch.state != null) applyState(state, batch.state, changedSessions);
        enforceSessionCap(state, changedSessions, deletedSessions);

        for (String id : deletedWorkspaces) {
            result.removedWorkspaces.add(id);
        }
        for (String id : changedWorkspaces) {
            if (deletedWorkspaces.contains(id)) continue;
            Workspace workspace = state.workspaces.get(id);
            if (workspace != null) result.upsertedWorkspaces.add(workspace);
        }
        for (String id : deletedSessions) result.removedSessions.add(id);
        for (String id : changedSessions) {
            if (deletedSessions.contains(id)) continue;
            Session session = state.sessions.get(id);
            if (session != null) result.upsertedSessions.add(session);
        }
        return result;
    }

    private static Session ensureSession(State state, String id, Set<String> changed) {
        Session session = state.sessions.get(id);
        if (session == null) {
            session = new Session(id);
            state.sessions.put(id, session);
            changed.add(id);
        }
        return session;
    }

    private static void applySessions(State state, SessionsUpdate update, Set<String> changed,
            Set<String> deleted) {
        boolean full = SESSION_FULL.equals(update.mode);
        Set<String> seen = new HashSet<>();
        for (SessionItem item : update.items) {
            if (!validId(item.id) || !seen.add(item.id)) continue;
            Session session = ensureSession(state, item.id, changed);
            applySessionItem(session, item);
            changed.add(session.id);
        }
        if (full) {
            List<String> remove = new ArrayList<>();
            for (String id : state.sessions.keySet()) {
                if (!seen.contains(id)) remove.add(id);
            }
            for (String id : remove) {
                state.sessions.remove(id);
                changed.remove(id);
                deleted.add(id);
            }
        } else {
            for (String id : update.removed) {
                if (!validId(id)) continue;
                if (state.sessions.remove(id) != null) {
                    changed.remove(id);
                    deleted.add(id);
                }
            }
        }
    }

    private static void applySessionItem(Session session, SessionItem item) {
        if (item.hasTitle) session.title = bound(item.title, MAX_TITLE);
        if (item.hasTitleAsOf) session.titleAsOf = item.titleAsOf;
        if (item.hasCwd) session.cwd = bound(item.cwd, MAX_CWD);
        if (item.hasUpdatedAt) session.updatedAt = item.updatedAt;
        if (item.hasRunning) session.running = item.running;
        if (item.hasBlank) session.blank = item.blank;
        if (item.hasParentId) session.parentId = item.parentId;
        if (item.hasOrigin) session.origin = item.origin;
    }

    private static void applyStatus(State state, StatusUpdate update, Set<String> changed) {
        if (STATUS_BASELINE.equals(update.mode)) {
            for (Session session : state.sessions.values()) {
                if (session.completedTurn != 0 || session.readTurn != 0 || session.failed
                        || session.manualUnread) {
                    session.completedTurn = 0;
                    session.readTurn = 0;
                    session.failed = false;
                    session.manualUnread = false;
                    changed.add(session.id);
                }
            }
        }
        for (StatusItem item : update.items) {
            if (!validId(item.id)) continue;
            Session session = ensureSession(state, item.id, changed);
            session.completedTurn = Math.max(0, item.completedTurn);
            session.readTurn = Math.max(0, item.readTurn);
            session.failed = item.failed;
            session.manualUnread = item.manualUnread;
            changed.add(session.id);
        }
    }

    private static void applyWorkspaces(State state, WorkspacesUpdate update, Set<String> changedWorkspaces,
            Set<String> deletedWorkspaces, Set<String> changedSessions, Set<String> deletedSessions) {
        if (WORKSPACE_BASELINE.equals(update.op) || WORKSPACE_REPLACE.equals(update.op)) {
            LinkedHashMap<String, Workspace> next = new LinkedHashMap<>();
            int position = 0;
            for (Workspace parsed : update.items) {
                if (!validId(parsed.id)) continue;
                Workspace workspace = next.get(parsed.id);
                if (workspace == null) {
                    workspace = new Workspace();
                    workspace.id = parsed.id;
                    next.put(parsed.id, workspace);
                }
                workspace.title = bound(parsed.title, MAX_TITLE);
                workspace.path = bound(parsed.path, MAX_PATH);
                workspace.updatedAt = bound(parsed.updatedAt, MAX_UPDATED_TEXT);
                workspace.position = position++;
                workspace.sessionIds = parsed.sessionIds;
            }
            List<String> removed = new ArrayList<>();
            for (String id : state.workspaces.keySet()) {
                if (!next.containsKey(id)) removed.add(id);
            }
            for (String id : removed) {
                state.workspaces.remove(id);
                changedWorkspaces.remove(id);
                deletedWorkspaces.add(id);
            }
            for (Workspace workspace : next.values()) {
                state.workspaces.put(workspace.id, workspace);
                changedWorkspaces.add(workspace.id);
            }
            // Rebuild every session's workspace mapping from the full workspace snapshot.
            for (Session session : state.sessions.values()) {
                String oldWorkspace = session.workspaceId;
                int oldPosition = session.position;
                session.workspaceId = null;
                session.position = 0;
                if (oldWorkspace != null || oldPosition != 0) changedSessions.add(session.id);
            }
            for (Workspace workspace : next.values()) {
                List<String> sessionIds = workspace.sessionIds;
                for (int i = 0; i < sessionIds.size(); i++) {
                    Session session = ensureSession(state, sessionIds.get(i), changedSessions);
                    if (!workspace.id.equals(session.workspaceId) || session.position != i) {
                        session.workspaceId = workspace.id;
                        session.position = i;
                        changedSessions.add(session.id);
                    }
                }
            }
            if (update.pinnedPresent) applyFlag(state, update.pinned, true, changedSessions);
            if (update.archivedPresent) applyFlag(state, update.archived, false, changedSessions);
            return;
        }
        if (WORKSPACE_UPSERT.equals(update.op)) {
            Workspace parsed = update.item;
            if (parsed == null || !validId(parsed.id)) return;
            Workspace workspace = state.workspaces.get(parsed.id);
            boolean created = workspace == null;
            if (created) {
                workspace = new Workspace();
                workspace.id = parsed.id;
                workspace.position = nextWorkspacePosition(state);
                state.workspaces.put(workspace.id, workspace);
            }
            workspace.title = bound(parsed.title, MAX_TITLE);
            workspace.path = bound(parsed.path, MAX_PATH);
            workspace.updatedAt = bound(parsed.updatedAt, MAX_UPDATED_TEXT);
            changedWorkspaces.add(workspace.id);
            List<String> sessionIds = parsed.sessionIds;
            Set<String> listed = new HashSet<>(sessionIds);
            for (Session session : state.sessions.values()) {
                if (workspace.id.equals(session.workspaceId) && !listed.contains(session.id)) {
                    session.workspaceId = null;
                    session.position = 0;
                    changedSessions.add(session.id);
                }
            }
            for (int i = 0; i < sessionIds.size(); i++) {
                Session session = ensureSession(state, sessionIds.get(i), changedSessions);
                if (!workspace.id.equals(session.workspaceId) || session.position != i) {
                    session.workspaceId = workspace.id;
                    session.position = i;
                    changedSessions.add(session.id);
                }
            }
            return;
        }
        if (WORKSPACE_REMOVE.equals(update.op)) {
            if (!validId(update.workspaceId)) return;
            if (state.workspaces.remove(update.workspaceId) != null) {
                changedWorkspaces.remove(update.workspaceId);
                deletedWorkspaces.add(update.workspaceId);
            }
            for (Session session : state.sessions.values()) {
                if (update.workspaceId.equals(session.workspaceId)) {
                    session.workspaceId = null;
                    session.position = 0;
                    changedSessions.add(session.id);
                }
            }
            return;
        }
        if (WORKSPACE_ORDER.equals(update.op)) {
            LinkedHashSet<String> ordered = new LinkedHashSet<>();
            for (String id : update.ids) {
                if (validId(id) && state.workspaces.containsKey(id)) ordered.add(id);
            }
            List<Workspace> rest = new ArrayList<>();
            for (Workspace workspace : state.workspaces.values()) {
                if (!ordered.contains(workspace.id)) rest.add(workspace);
            }
            Collections.sort(rest, new Comparator<Workspace>() {
                @Override
                public int compare(Workspace a, Workspace b) {
                    if (a.position != b.position) return Integer.compare(a.position, b.position);
                    return a.id.compareTo(b.id);
                }
            });
            int position = 0;
            for (String id : ordered) {
                Workspace workspace = state.workspaces.get(id);
                if (workspace.position != position) {
                    workspace.position = position;
                    changedWorkspaces.add(id);
                }
                position++;
            }
            for (Workspace workspace : rest) {
                if (workspace.position != position) {
                    workspace.position = position;
                    changedWorkspaces.add(workspace.id);
                }
                position++;
            }
            return;
        }
        if (WORKSPACE_PINNED.equals(update.op)) {
            applyFlag(state, update.pinned, true, changedSessions);
            return;
        }
        if (WORKSPACE_ARCHIVED.equals(update.op)) {
            applyFlag(state, update.archived, false, changedSessions);
        }
    }

    private static int nextWorkspacePosition(State state) {
        int max = -1;
        for (Workspace workspace : state.workspaces.values()) {
            if (workspace.position > max) max = workspace.position;
        }
        return max + 1;
    }

    private static void applyFlag(State state, List<String> ids, boolean pinned, Set<String> changed) {
        Set<String> listed = new HashSet<>(ids);
        for (Session session : state.sessions.values()) {
            boolean next = listed.contains(session.id);
            if (pinned) {
                if (session.pinned != next) {
                    session.pinned = next;
                    changed.add(session.id);
                }
            } else {
                if (session.archived != next) {
                    session.archived = next;
                    changed.add(session.id);
                }
            }
        }
        for (String id : ids) {
            if (!validId(id)) continue;
            Session session = state.sessions.get(id);
            if (session == null) {
                session = ensureSession(state, id, changed);
                if (pinned) session.pinned = true;
                else session.archived = true;
                changed.add(id);
            }
        }
    }

    private static void applyState(State state, StateUpdate update, Set<String> changed) {
        if (!validId(update.id)) return;
        Session session = ensureSession(state, update.id, changed);
        if (update.hasRunning) session.running = update.running;
        if (update.hasPendingInput) session.pendingInput = joinPendingInput(update.pendingInput);
        changed.add(session.id);
    }

    private static void enforceSessionCap(State state, Set<String> changed, Set<String> deleted) {
        int overflow = state.sessions.size() - MAX_SESSIONS;
        if (overflow <= 0) return;
        List<Session> all = new ArrayList<>(state.sessions.values());
        Collections.sort(all, new Comparator<Session>() {
            @Override
            public int compare(Session a, Session b) {
                int priorityA = keepPriority(a);
                int priorityB = keepPriority(b);
                if (priorityA != priorityB) return Integer.compare(priorityA, priorityB);
                if (a.updatedAt != b.updatedAt) return Long.compare(a.updatedAt, b.updatedAt);
                return b.id.compareTo(a.id);
            }
        });
        for (int i = 0; i < overflow && i < all.size(); i++) {
            Session victim = all.get(i);
            state.sessions.remove(victim.id);
            changed.remove(victim.id);
            deleted.add(victim.id);
        }
    }

    private static int keepPriority(Session session) {
        int score = 0;
        if (session.pinned) score += 1000;
        if (session.needsInput()) score += 500;
        if (session.running) score += 300;
        if (session.unread()) score += 200;
        if (session.failed) score += 100;
        return score;
    }

    /** Build an empty state for tests and store loads. */
    static State empty(long serverId, long generation) {
        return new State(serverId, generation);
    }
}
