package ir.aturzone.dshremote;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Java-side state of session navigation requests. The page script performs the DOM steps:
 * click {@code [data-row-key="session:<id>"]}, expand the workspace and click its show-more
 * control within 500 ms, or write {@code localStorage["dsh.sessions.current"]} and reload.
 * This tracker validates ids, remembers the pending request, correlates {@code nav.result} and
 * {@code current} messages and enforces a timeout. It uses no Android types.
 */
final class SessionNav {
    private SessionNav() {}

    static final String STORAGE_KEY = "dsh.sessions.current";
    static final String SESSION_ROW_PREFIX = "[data-row-key=\"session:";
    static final String WORKSPACE_ROW_PREFIX = "[data-row-key=\"workspace:";
    static final long EXPAND_TIMEOUT_MS = 500L;
    static final long RESULT_TIMEOUT_MS = 10_000L;

    static final String KIND_OPEN = "open";
    static final String KIND_NEW = "new";

    static final String METHOD_CLICK = "click";
    static final String METHOD_EXPAND_CLICK = "expand-click";
    static final String METHOD_RELOAD = "reload";

    static String sessionRowSelector(String sessionId) {
        if (!SessionMerge.validId(sessionId)) throw new IllegalArgumentException("bad session id");
        return SESSION_ROW_PREFIX + sessionId + "\"]";
    }

    static String storagePayload(String sessionId) {
        if (!SessionMerge.validId(sessionId)) throw new IllegalArgumentException("bad session id");
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("sessionId", sessionId);
        return Json.write(value);
    }

    static boolean validMethod(String method) {
        return METHOD_CLICK.equals(method) || METHOD_EXPAND_CLICK.equals(method) || METHOD_RELOAD.equals(method);
    }

    /** Per-server pending navigation request and the last observed current session. */
    static final class Tracker {
        final long serverId;
        private String kind;
        private String targetSessionId;
        private String workspaceId;
        private long startedAt;
        private boolean resultSeen;
        private boolean resultOk;
        private String method;
        private boolean reloading;
        private String currentSessionId = "";
        private String lastShownSessionId = "";
        private long lastShownAt;

        Tracker(long serverId) {
            this.serverId = serverId;
        }

        boolean open(String sessionId, long nowMs) {
            if (!SessionMerge.validId(sessionId)) return false;
            kind = KIND_OPEN;
            targetSessionId = sessionId;
            workspaceId = "";
            startedAt = nowMs;
            resultSeen = false;
            resultOk = false;
            method = "";
            reloading = false;
            return true;
        }

        boolean create(String workspaceId, long nowMs) {
            if (workspaceId != null && !workspaceId.isEmpty() && !SessionMerge.validId(workspaceId)) {
                return false;
            }
            kind = KIND_NEW;
            targetSessionId = "";
            this.workspaceId = workspaceId == null ? "" : workspaceId;
            startedAt = nowMs;
            resultSeen = false;
            resultOk = false;
            method = "";
            reloading = false;
            return true;
        }

        boolean hasPending() {
            return kind != null;
        }

        String pendingKind() {
            return kind;
        }

        String pendingTargetSessionId() {
            return targetSessionId == null ? "" : targetSessionId;
        }

        String pendingWorkspaceId() {
            return workspaceId == null ? "" : workspaceId;
        }

        boolean resultSeen() {
            return resultSeen;
        }

        boolean resultOk() {
            return resultOk;
        }

        String resultMethod() {
            return method == null ? "" : method;
        }

        boolean reloading() {
            return reloading;
        }

        /** Correlate one nav.result; returns whether it belongs to a pending request. */
        boolean onResult(boolean ok, String methodName, long nowMs) {
            if (kind == null) return false;
            if (!validMethod(methodName)) return false;
            resultSeen = true;
            resultOk = ok;
            method = methodName;
            reloading = ok && METHOD_RELOAD.equals(methodName);
            if (!ok && !METHOD_RELOAD.equals(methodName)) {
                // A failed click/expand request is complete; the host reports the failure.
                kind = null;
                targetSessionId = "";
                workspaceId = "";
                reloading = false;
            }
            return true;
        }

        /** Record the page's current session; clears a matching pending request. */
        boolean onCurrent(String sessionId, long nowMs) {
            if (sessionId == null || sessionId.isEmpty()) return false;
            if (!SessionMerge.validId(sessionId)) return false;
            currentSessionId = sessionId;
            lastShownSessionId = sessionId;
            lastShownAt = nowMs;
            if (kind != null && (targetSessionId.isEmpty() || targetSessionId.equals(sessionId))) {
                kind = null;
                targetSessionId = "";
                workspaceId = "";
                reloading = false;
            }
            return true;
        }

        String currentSessionId() {
            return currentSessionId == null ? "" : currentSessionId;
        }

        String lastShownSessionId() {
            return lastShownSessionId == null ? "" : lastShownSessionId;
        }

        long lastShownAt() {
            return lastShownAt;
        }

        /** Report and clear a request whose result did not arrive within the timeout. */
        boolean timedOut(long nowMs) {
            if (kind == null) return false;
            if (nowMs - startedAt < RESULT_TIMEOUT_MS) return false;
            if (reloading && !resultSeen) return false;
            if (reloading && resultSeen) {
                // A reload may take long on a slow link; PageBridge clears it on close/reload.
                return false;
            }
            kind = null;
            targetSessionId = "";
            workspaceId = "";
            return true;
        }

        void clear() {
            kind = null;
            targetSessionId = "";
            workspaceId = "";
            resultSeen = false;
            resultOk = false;
            method = "";
            reloading = false;
        }
    }
}
