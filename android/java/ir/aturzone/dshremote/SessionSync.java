package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

/**
 * Sync state and refresh policy for one server's page bridge. Pure Java so the backoff, refresh
 * thresholds, hot-set ordering and search-mode rules run on a plain JVM.
 *
 * <p>Streams reconnect after 1, 2, 5, 15 and then 30 second delays. The large session list is
 * requested only when the store is empty, an unknown session id appears, or the previous list is
 * older than 24 hours. Status polling covers at most eight hot session ids, prioritizing the current
 * session, running sessions and sessions whose completion just changed, every 20 seconds while one
 * is running. Search tries the unary endpoint first and switches to the stream after HTTP 404; a
 * version or boot revision change resets the mode for a fresh test.
 */
final class SessionSync {
    private SessionSync() {}

    static final long SESSION_LIST_MAX_AGE_MS = 24L * 60L * 60L * 1000L;
    static final long HOT_POLL_MS = 20_000L;
    static final int MAX_HOT = 8;
    static final int MAX_HOT_IDS = 8;

    private static final int[] BACKOFF_SECONDS = {1, 2, 5, 15, 30};

    static final String CONNECTING = "connecting";
    static final String LIVE = "live";
    static final String OFFLINE = "offline";
    static final String UNAUTHORIZED = "unauthorized";
    static final String ERROR = "error";

    static final int SEARCH_UNKNOWN = -1;
    static final int SEARCH_UNARY = 0;
    static final int SEARCH_STREAM = 1;

    static boolean validState(String state) {
        return CONNECTING.equals(state) || LIVE.equals(state) || OFFLINE.equals(state)
                || UNAUTHORIZED.equals(state) || ERROR.equals(state);
    }

    /** Delay in milliseconds before reconnect attempt {@code attempt} (0-based). */
    static long reconnectDelayMs(int attempt) {
        int index = Math.max(0, Math.min(BACKOFF_SECONDS.length - 1, attempt));
        return BACKOFF_SECONDS[index] * 1000L;
    }

    /** Whether the large session list should be requested now. */
    static boolean shouldFetchSessionList(boolean storeEmpty, boolean unknownSession, long lastFetchedAt,
            long nowMs) {
        if (storeEmpty || unknownSession) return true;
        if (lastFetchedAt <= 0) return true;
        return nowMs - lastFetchedAt >= SESSION_LIST_MAX_AGE_MS;
    }

    /** Re-test the search mode when the reported DSH version or boot revision changed. */
    static int nextSearchMode(int currentMode, String oldVersion, String oldBootRev, String newVersion,
            String newBootRev) {
        String a = oldVersion == null ? "" : oldVersion;
        String b = newVersion == null ? "" : newVersion;
        String c = oldBootRev == null ? "" : oldBootRev;
        String d = newBootRev == null ? "" : newBootRev;
        if (!a.equals(b) || !c.equals(d)) return SEARCH_UNKNOWN;
        if (currentMode == SEARCH_UNARY || currentMode == SEARCH_STREAM) return currentMode;
        return SEARCH_UNKNOWN;
    }

    static int searchModeAfterUnarySuccess() {
        return SEARCH_UNARY;
    }

    static int searchModeAfterUnary404() {
        return SEARCH_STREAM;
    }

    /** Whether an HTTP status is a sign-in failure. */
    static boolean isUnauthorized(int status) {
        return status == 401;
    }

    /** Whether an HTTP status means the endpoint is absent (unary search fallback). */
    static boolean isNotFound(int status) {
        return status == 404;
    }

    /**
     * At most eight hot session ids in priority order: current session, sessions marked running,
     * then sessions whose completion or prompt time just changed.
     */
    static List<String> hotSet(String currentSessionId, List<String> runningIds, List<String> changedIds,
            int max) {
        int limit = Math.max(1, Math.min(MAX_HOT, max));
        Set<String> out = new LinkedHashSet<>();
        addId(out, currentSessionId, limit);
        if (runningIds != null) {
            for (String id : runningIds) addId(out, id, limit);
        }
        if (changedIds != null) {
            for (String id : changedIds) addId(out, id, limit);
        }
        return new ArrayList<>(out);
    }

    private static void addId(Set<String> out, String id, int limit) {
        if (out.size() >= limit) return;
        if (SessionMerge.validId(id)) out.add(id);
    }

    /** Polling interval for the hot set; zero means no timer while nothing runs. */
    static long pollIntervalMs(boolean anyRunningOrPending) {
        return anyRunningOrPending ? HOT_POLL_MS : 0L;
    }

    static String freshnessLabel(String state, long fetchedAt, long nowMs, TimeZone zone) {
        return RowsCodec.freshnessLabel(state == null ? "" : state, fetchedAt, nowMs, zone);
    }

    /** Mutable per-server state tracked by the native session. */
    static final class State {
        final long serverId;
        String state = CONNECTING;
        long code;
        long lastFetchAt;
        long lastOkAt;
        long lastStateChangeAt;
        long generation;
        int reconnectAttempt;
        String dshVersion = "";
        String bootRev = "";
        int searchMode = SEARCH_UNKNOWN;

        State(long serverId) {
            this.serverId = serverId;
        }

        void setState(String next, long code, long nowMs) {
            if (!validState(next)) next = ERROR;
            if (next.equals(state) && code == this.code) return;
            state = next;
            this.code = code;
            lastStateChangeAt = nowMs;
            if (LIVE.equals(next)) {
                lastOkAt = nowMs;
                reconnectAttempt = 0;
            }
        }

        void onOffline(long nowMs) {
            setState(OFFLINE, 0, nowMs);
        }

        void onUnauthorized(long httpStatus, long nowMs) {
            setState(UNAUTHORIZED, httpStatus, nowMs);
        }

        void onError(long nowMs) {
            setState(ERROR, 0, nowMs);
        }

        boolean isLive() {
            return LIVE.equals(state);
        }

        boolean isUnauthorized() {
            return UNAUTHORIZED.equals(state);
        }

        String freshness(long nowMs, TimeZone zone) {
            return freshnessLabel(state, lastFetchAt, nowMs, zone);
        }

        long nextReconnectMs() {
            long delay = reconnectDelayMs(reconnectAttempt);
            if (reconnectAttempt < BACKOFF_SECONDS.length - 1) reconnectAttempt++;
            return delay;
        }

        void resetReconnect() {
            reconnectAttempt = 0;
        }

        void markListFetched(long nowMs) {
            lastFetchAt = nowMs;
            lastOkAt = nowMs;
        }

        void updateBoot(String version, String rev, long nowMs) {
            searchMode = nextSearchMode(searchMode, dshVersion, bootRev, version, rev);
            dshVersion = version == null ? "" : version;
            bootRev = rev == null ? "" : rev;
        }

        void onSearchResult(boolean unarySuccess, boolean notFound) {
            if (unarySuccess) searchMode = searchModeAfterUnarySuccess();
            else if (notFound) searchMode = searchModeAfterUnary404();
        }
    }
}
