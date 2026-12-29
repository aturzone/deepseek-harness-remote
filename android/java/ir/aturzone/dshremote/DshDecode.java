package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Decodes DSH session lists and stream frames to {@link SessionMerge.Batch}. Unknown frames give null, so a newer
 * DSH does not break an older app. {@link SessionMerge} checks and shortens every field. Pure Java.
 */
final class DshDecode {
    private DshDecode() {}

    /** The items of {@code session/list}. The batch replaces the whole list. */
    static SessionMerge.Batch sessions(long serverId, List<?> items, long nowMs) {
        List<Object> rows = new ArrayList<>();
        for (Object raw : items) {
            Map<?, ?> summary = Json.map(raw);
            if (summary == null) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            copy(summary, "sessionId", row, "sessionId");
            copy(summary, "updatedAt", row, "updatedAt");
            copy(summary, "running", row, "running");
            copy(summary, "blank", row, "blank");
            copy(summary, "cwd", row, "cwd");
            row.put("parentId", summary.get("parentSessionId"));
            row.put("origin", summary.get("origin"));
            title(Json.map(summary.get("projections")), row);
            rows.add(row);
        }
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("t", "sessions");
        message.put("mode", SessionMerge.SESSION_FULL);
        message.put("items", rows);
        SessionMerge.Batch batch = SessionMerge.parseMessage(serverId, message);
        batch.fetchedAt = nowMs;
        return batch;
    }

    /** One item of a followed stream, or null when the app does not use it. */
    static SessionMerge.Batch item(long serverId, String endpoint, Object value) {
        Map<?, ?> frame = Json.map(value);
        String type = frame == null ? null : Json.string(frame.get("type"));
        if (type == null) return null;
        Map<String, Object> message;
        switch (endpoint) {
            case DshClient.STREAM_WORKSPACES: message = workspaces(type, frame); break;
            case DshClient.STREAM_STATUS: message = status(type, frame); break;
            case DshClient.STREAM_CONTROL: message = titles(type, frame); break;
            default: message = null; break;
        }
        return message == null ? null : SessionMerge.parseMessage(serverId, message);
    }

    private static Map<String, Object> workspaces(String type, Map<?, ?> frame) {
        Map<String, Object> message = new LinkedHashMap<>();
        switch (type) {
            case "baseline":
            case "replace": {
                Map<?, ?> value = Json.map(frame.get("value"));
                // An empty message would clear the cached workspaces.
                if (value == null || Json.list(value.get("items")) == null) return null;
                message.put("t", "workspaces");
                message.put("mode", type);
                message.put("items", value.get("items"));
                message.put("pinnedSessionIds", value.get("pinnedSessionIds"));
                message.put("archivedSessionIds", value.get("archivedSessionIds"));
                return message;
            }
            case "upsert":
                if (Json.map(frame.get("workspace")) == null) return null;
                message.put("workspace", frame.get("workspace"));
                break;
            case "remove": message.put("workspaceId", frame.get("workspaceId")); break;
            case "order": message.put("workspaceIds", frame.get("workspaceIds")); break;
            case "archived":
                if (Json.list(frame.get("archivedSessionIds")) == null) return null;
                message.put("archivedSessionIds", frame.get("archivedSessionIds"));
                break;
            case "pinned":
                if (Json.list(frame.get("pinnedSessionIds")) == null) return null;
                message.put("pinnedSessionIds", frame.get("pinnedSessionIds"));
                break;
            default: return null;
        }
        message.put("t", "workspaces.delta");
        message.put("op", type);
        return message;
    }

    private static Map<String, Object> status(String type, Map<?, ?> frame) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("t", "status");
        message.put("mode", type);
        if (type.equals("baseline")) {
            if (Json.list(frame.get("items")) == null) return null;
            message.put("items", frame.get("items"));
        } else if (type.equals("changed")) {
            if (Json.map(frame.get("state")) == null) return null;
            message.put("state", frame.get("state"));
        } else {
            return null;
        }
        return message;
    }

    /** Titles are the only projection the app shows. Most control frames carry others. */
    private static Map<String, Object> titles(String type, Map<?, ?> frame) {
        List<Object> rows = new ArrayList<>();
        if (type.equals("baseline")) {
            Map<?, ?> value = Json.map(frame.get("value"));
            Map<?, ?> projections = value == null ? null : Json.map(value.get("projections"));
            if (projections == null) return null;
            for (Map.Entry<?, ?> entry : projections.entrySet()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("sessionId", entry.getKey());
                if (title(Json.map(entry.getValue()), row)) rows.add(row);
            }
        } else if (type.equals("projection")) {
            List<?> changes = Json.list(frame.get("changes"));
            for (Object raw : changes == null ? Collections.emptyList() : changes) {
                Map<?, ?> change = Json.map(raw);
                if (change == null || !"title".equals(change.get("key"))) continue;
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("sessionId", frame.get("sessionId"));
                row.put("title", change.get("val"));
                row.put("titleAsOf", frame.get("seq"));
                rows.add(row);
            }
        }
        if (rows.isEmpty()) return null;
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("t", "sessions");
        message.put("mode", SessionMerge.SESSION_PART);
        message.put("items", rows);
        return message;
    }

    /** Copy a title. Without the key the title is unknown; with a null value the session has none yet. */
    private static boolean title(Map<?, ?> projections, Map<String, Object> row) {
        Map<?, ?> values = projections == null ? null : Json.map(projections.get("values"));
        if (values == null || !values.containsKey("title")) return false;
        row.put("title", values.get("title"));
        row.put("titleAsOf", projections.get("asOfSeq"));
        return true;
    }

    private static void copy(Map<?, ?> from, String key, Map<String, Object> to, String name) {
        if (from.containsKey(key)) to.put(name, from.get(key));
    }
}
