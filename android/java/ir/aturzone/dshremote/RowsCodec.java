package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Encodes one page of the drawer rows in the v1 text format consumed by Blood.
 *
 * <p>Line 1 is {@code V1 server generation syncState freshness total offset running unread input}.
 * Grouped rows follow as {@code G label}, {@code W workspaceId title count expanded},
 * {@code S sessionId workspaceId state flags timeLabel title subtitle} and
 * {@code M workspaceId hiddenCount}. State codes are {@code i} input, {@code r} running,
 * {@code u} unread, {@code f} failed and {@code -} idle. Tabs, carriage returns and line feeds in
 * values become spaces; every line ends in a single line feed. At most 200 session rows are
 * emitted per page; pinned rows lead, then workspaces in registry order, then ungrouped sessions.
 * A workspace shows no session rows until its id is in the query's expanded set; an expanded
 * workspace shows its first five matching sessions unless its id carries the {@code !} suffix, and
 * {@code M} reports rows hidden by collapse, preview or paging. The codec uses no Android types.
 */
final class RowsCodec {
    private RowsCodec() {}

    static final String VERSION = "V1";
    static final int MAX_ROWS = 200;
    static final int PREVIEW_ROWS = 5;

    static final String FILTER_ALL = "all";
    static final String FILTER_RUNNING = "running";
    static final String FILTER_UNREAD = "unread";
    static final String FILTER_INPUT = "input";
    static final String FILTER_FAILED = "failed";
    static final String FILTER_PINNED = "pinned";
    static final String FILTER_ARCHIVED = "archived";

    private static final String[] WEEKDAYS = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
    private static final String[] MONTHS = {
        "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    };

    /** One row query from Blood: filter, local search, offset, limit and expanded workspaces. */
    static final class Query {
        final String filter;
        final String search;
        final int offset;
        final int limit;
        final LinkedHashSet<String> expanded;
        final LinkedHashSet<String> expandedAll;

        Query(String filter, String search, int offset, int limit, Set<String> expanded,
                Set<String> expandedAll) {
            this.filter = normalizeFilter(filter);
            this.search = search == null ? "" : search.trim();
            this.offset = Math.max(0, offset);
            this.limit = limit <= 0 ? MAX_ROWS : Math.min(MAX_ROWS, limit);
            this.expanded = new LinkedHashSet<>();
            if (expanded != null) {
                for (String id : expanded) {
                    if (SessionMerge.validId(id)) this.expanded.add(id);
                }
            }
            this.expandedAll = new LinkedHashSet<>();
            if (expandedAll != null) {
                for (String id : expandedAll) {
                    if (SessionMerge.validId(id)) this.expandedAll.add(id);
                }
            }
        }

        static Query defaults() {
            return new Query(FILTER_ALL, "", 0, MAX_ROWS, null, null);
        }

        /** Parse {@code filter\tquery\toffset\tlimit\texpandedIds}; missing fields use defaults. */
        static Query parse(String payload) {
            if (payload == null) return defaults();
            String[] fields = payload.split("\t", -1);
            String filter = fields.length > 0 ? fields[0] : FILTER_ALL;
            String search = fields.length > 1 ? fields[1] : "";
            int offset = fields.length > 2 ? parseInt(fields[2], 0) : 0;
            int limit = fields.length > 3 ? parseInt(fields[3], MAX_ROWS) : MAX_ROWS;
            Set<String> expanded = new LinkedHashSet<>();
            Set<String> expandedAll = new LinkedHashSet<>();
            if (fields.length > 4 && !fields[4].isEmpty()) {
                for (String raw : fields[4].split(",")) {
                    String id = raw.trim();
                    if (id.isEmpty()) continue;
                    boolean all = id.endsWith("!");
                    if (all) id = id.substring(0, id.length() - 1);
                    if (!SessionMerge.validId(id)) continue;
                    expanded.add(id);
                    if (all) expandedAll.add(id);
                }
            }
            return new Query(filter, search, offset, limit, expanded, expandedAll);
        }

        String format() {
            StringBuilder out = new StringBuilder();
            out.append(filter).append('\t').append(search).append('\t').append(offset).append('\t').append(limit)
                    .append('\t');
            boolean first = true;
            for (String id : expanded) {
                if (!first) out.append(',');
                first = false;
                out.append(id);
                if (expandedAll.contains(id)) out.append('!');
            }
            return out.toString();
        }

        Query withFilter(String value) {
            return new Query(value, search, offset, limit, expanded, expandedAll);
        }

        Query withSearch(String value) {
            return new Query(filter, value, offset, limit, expanded, expandedAll);
        }

        Query withPage(int newOffset, int newLimit) {
            return new Query(filter, search, newOffset, newLimit, expanded, expandedAll);
        }

        Query withExpanded(Set<String> ids) {
            return new Query(filter, search, offset, limit, ids, expandedAll);
        }

        boolean isDefault() {
            return FILTER_ALL.equals(filter) && search.isEmpty() && offset == 0 && limit == MAX_ROWS
                    && expanded.isEmpty();
        }
    }

    /** Exact store data needed to build a page; pure and independent of Android. */
    static final class Input {
        long serverId;
        long generation;
        String syncState = "";
        long fetchedAt;
        List<SessionMerge.Workspace> workspaces = Collections.emptyList();
        List<SessionMerge.Session> sessions = Collections.emptyList();
    }

    static String build(Input input, Query query, long nowMs) {
        return build(input, query, nowMs, TimeZone.getDefault());
    }

    static String build(Input input, Query query, long nowMs, TimeZone timeZone) {
        Input data = input == null ? new Input() : input;
        Query q = query == null ? Query.defaults() : query;
        TimeZone zone = timeZone == null ? TimeZone.getDefault() : timeZone;
        long now = nowMs > 0 ? nowMs : System.currentTimeMillis();

        Map<String, SessionMerge.Workspace> workspaceById = new HashMap<>();
        List<SessionMerge.Workspace> workspaces = new ArrayList<>();
        if (data.workspaces != null) {
            for (SessionMerge.Workspace workspace : data.workspaces) {
                if (workspace == null || !SessionMerge.validId(workspace.id)) continue;
                if (workspaceById.put(workspace.id, workspace) != null) continue;
                workspaces.add(workspace);
            }
        }
        Collections.sort(workspaces, new Comparator<SessionMerge.Workspace>() {
            @Override
            public int compare(SessionMerge.Workspace a, SessionMerge.Workspace b) {
                if (a.position != b.position) return Integer.compare(a.position, b.position);
                return a.id.compareTo(b.id);
            }
        });
        List<SessionMerge.Session> sessions = new ArrayList<>();
        if (data.sessions != null) {
            Set<String> seen = new HashSet<>();
            for (SessionMerge.Session session : data.sessions) {
                if (session == null || !SessionMerge.validId(session.id) || !seen.add(session.id)) continue;
                sessions.add(session);
            }
        }

        int runningCount = 0;
        int unreadCount = 0;
        int inputCount = 0;
        for (SessionMerge.Session session : sessions) {
            if (session.archived) continue;
            if (session.running) runningCount++;
            if (session.unread()) unreadCount++;
            if (session.needsInput()) inputCount++;
        }

        Set<String> expanded = q.expanded;
        Set<String> expandedAll = q.expandedAll;
        List<SessionMerge.Session> matching = new ArrayList<>();
        for (SessionMerge.Session session : sessions) {
            if (matches(session, workspaceById, q)) matching.add(session);
        }
        int total = matching.size();

        // Pinned rows lead. Workspace rows exclude pinned sessions so a session id appears once.
        List<SessionMerge.Session> pinned = new ArrayList<>();
        Map<String, List<SessionMerge.Session>> byWorkspace = new HashMap<>();
        List<SessionMerge.Session> orphans = new ArrayList<>();
        for (SessionMerge.Session session : matching) {
            if (session.pinned) {
                pinned.add(session);
                continue;
            }
            SessionMerge.Workspace workspace = session.workspaceId == null ? null : workspaceById.get(session.workspaceId);
            if (workspace == null) orphans.add(session);
            else {
                List<SessionMerge.Session> list = byWorkspace.get(workspace.id);
                if (list == null) {
                    list = new ArrayList<>();
                    byWorkspace.put(workspace.id, list);
                }
                list.add(session);
            }
        }
        Collections.sort(pinned, recentFirst());
        Collections.sort(orphans, recentFirst());

        List<Block> blocks = new ArrayList<>();
        if (!pinned.isEmpty()) {
            Block block = new Block();
            block.kind = BlockKind.PINNED;
            block.rows = pinned;
            block.total = pinned.size();
            blocks.add(block);
        }
        boolean showEmptyWorkspaces = q.offset == 0 && FILTER_ALL.equals(q.filter) && q.search.isEmpty();
        for (SessionMerge.Workspace workspace : workspaces) {
            List<SessionMerge.Session> list = byWorkspace.get(workspace.id);
            if (list == null) list = Collections.emptyList();
            boolean isExpanded = expanded.contains(workspace.id);
            if (list.isEmpty() && !showEmptyWorkspaces) continue;
            List<SessionMerge.Session> ordered = new ArrayList<>(list);
            Collections.sort(ordered, workspaceOrder());
            Block block = new Block();
            block.kind = BlockKind.WORKSPACE;
            block.workspace = workspace;
            block.total = ordered.size();
            block.expanded = isExpanded;
            if (isExpanded) {
                int take = expandedAll.contains(workspace.id) ? ordered.size()
                        : Math.min(PREVIEW_ROWS, ordered.size());
                block.rows = new ArrayList<>(ordered.subList(0, take));
            } else {
                block.rows = Collections.emptyList();
            }
            blocks.add(block);
        }
        if (!orphans.isEmpty()) {
            Block block = new Block();
            block.kind = BlockKind.UNGROUPED;
            block.rows = orphans;
            block.total = orphans.size();
            blocks.add(block);
        }

        // Flatten candidate rows to apply offset and the 200-row limit across blocks.
        List<Positioned> flat = new ArrayList<>();
        for (int b = 0; b < blocks.size(); b++) {
            Block block = blocks.get(b);
            for (SessionMerge.Session session : block.rows) {
                Positioned p = new Positioned();
                p.blockIndex = b;
                p.session = session;
                flat.add(p);
            }
        }
        int from = Math.min(q.offset, flat.size());
        int to = Math.min(flat.size(), from + q.limit);
        Map<Integer, List<SessionMerge.Session>> emitted = new HashMap<>();
        for (int i = from; i < to; i++) {
            Positioned p = flat.get(i);
            List<SessionMerge.Session> list = emitted.get(p.blockIndex);
            if (list == null) {
                list = new ArrayList<>();
                emitted.put(p.blockIndex, list);
            }
            list.add(p.session);
        }

        StringBuilder out = new StringBuilder(512);
        out.append(VERSION).append('\t')
                .append(data.serverId).append('\t')
                .append(data.generation).append('\t')
                .append(clean(data.syncState)).append('\t')
                .append(clean(freshnessLabel(data.syncState, data.fetchedAt, now, zone))).append('\t')
                .append(total).append('\t')
                .append(q.offset).append('\t')
                .append(runningCount).append('\t')
                .append(unreadCount).append('\t')
                .append(inputCount).append('\n');

        for (int b = 0; b < blocks.size(); b++) {
            Block block = blocks.get(b);
            List<SessionMerge.Session> rows = emitted.get(b);
            if (block.kind == BlockKind.PINNED) {
                if (rows == null || rows.isEmpty()) continue;
                line(out, "G", "Pinned");
                appendSessions(out, rows, block, workspaceById, now, zone);
            } else if (block.kind == BlockKind.UNGROUPED) {
                if (rows == null || rows.isEmpty()) continue;
                line(out, "G", "Ungrouped");
                appendSessions(out, rows, block, workspaceById, now, zone);
            } else {
                int visible = rows == null ? 0 : rows.size();
                if (visible == 0 && !showEmptyWorkspaces) continue;
                line(out, "W", block.workspace.id,
                        displayWorkspace(block.workspace), Integer.toString(block.total),
                        block.expanded ? "1" : "0");
                if (visible > 0) appendSessions(out, rows, block, workspaceById, now, zone);
                int hidden = block.total - visible;
                if (hidden > 0) line(out, "M", block.workspace.id, Integer.toString(hidden));
            }
        }
        return out.toString();
    }

    private static void appendSessions(StringBuilder out, List<SessionMerge.Session> rows, Block block,
            Map<String, SessionMerge.Workspace> workspaceById, long now, TimeZone zone) {
        for (SessionMerge.Session session : rows) {
            String workspaceId = session.workspaceId == null ? "" : session.workspaceId;
            line(out, "S", session.id, workspaceId, String.valueOf(session.stateCode()), flags(session),
                    timeLabel(session.updatedAt, now, zone), clean(SessionMerge.bound(session.title, SessionMerge.MAX_TITLE)),
                    subtitle(session, block, workspaceById));
        }
    }

    private static void line(StringBuilder out, String tag, String... fields) {
        out.append(tag);
        for (String field : fields) out.append('\t').append(clean(field));
        out.append('\n');
    }

    private static Comparator<SessionMerge.Session> recentFirst() {
        return new Comparator<SessionMerge.Session>() {
            @Override
            public int compare(SessionMerge.Session a, SessionMerge.Session b) {
                if (a.updatedAt != b.updatedAt) return Long.compare(b.updatedAt, a.updatedAt);
                return a.id.compareTo(b.id);
            }
        };
    }

    private static Comparator<SessionMerge.Session> workspaceOrder() {
        return new Comparator<SessionMerge.Session>() {
            @Override
            public int compare(SessionMerge.Session a, SessionMerge.Session b) {
                if (a.position != b.position) return Integer.compare(a.position, b.position);
                if (a.updatedAt != b.updatedAt) return Long.compare(b.updatedAt, a.updatedAt);
                return a.id.compareTo(b.id);
            }
        };
    }

    private static boolean matches(SessionMerge.Session session,
            Map<String, SessionMerge.Workspace> workspaceById, Query query) {
        boolean archivedFilter = FILTER_ARCHIVED.equals(query.filter);
        if (archivedFilter) {
            if (!session.archived) return false;
        } else if (session.archived) {
            return false;
        }
        switch (query.filter) {
            case FILTER_RUNNING:
                if (!session.running) return false;
                break;
            case FILTER_UNREAD:
                if (!session.unread()) return false;
                break;
            case FILTER_INPUT:
                if (!session.needsInput()) return false;
                break;
            case FILTER_FAILED:
                if (!session.failed) return false;
                break;
            case FILTER_PINNED:
                if (!session.pinned) return false;
                break;
            default:
                break;
        }
        if (query.search.isEmpty()) return true;
        String needle = query.search.toLowerCase(Locale.ROOT);
        if (contains(session.title, needle) || contains(session.cwd, needle)) return true;
        SessionMerge.Workspace workspace = session.workspaceId == null ? null : workspaceById.get(session.workspaceId);
        return workspace != null && (contains(workspace.title, needle) || contains(workspace.path, needle));
    }

    private static boolean contains(String text, String lowerNeedle) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(lowerNeedle);
    }

    private static String flags(SessionMerge.Session session) {
        StringBuilder out = new StringBuilder(4);
        if (session.pinned) out.append('p');
        if (session.archived) out.append('a');
        if (session.blank) out.append('b');
        if (session.manualUnread) out.append('m');
        return out.length() == 0 ? "-" : out.toString();
    }

    private static String subtitle(SessionMerge.Session session, Block block,
            Map<String, SessionMerge.Workspace> workspaceById) {
        if (session.needsInput()) {
            if (session.pendingInput.contains("approval")) return "Needs approval";
            if (session.pendingInput.contains("question")) return "Needs answer";
            return "Needs input";
        }
        if (session.failed) return "Failed";
        if (block.kind == BlockKind.PINNED) {
            SessionMerge.Workspace workspace = session.workspaceId == null ? null : workspaceById.get(session.workspaceId);
            return workspace == null ? "" : clean(SessionMerge.bound(displayWorkspace(workspace), SessionMerge.MAX_PATH));
        }
        return "";
    }

    private static String displayWorkspace(SessionMerge.Workspace workspace) {
        if (workspace.title != null && !workspace.title.isEmpty()) return workspace.title;
        if (workspace.path != null && !workspace.path.isEmpty()) return workspace.path;
        return workspace.id;
    }

    private static String clean(String value) {
        if (value == null) return "";
        StringBuilder out = null;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\t' || c == '\r' || c == '\n') {
                if (out == null) {
                    out = new StringBuilder(value.length());
                    out.append(value, 0, i);
                }
                out.append(' ');
            } else if (out != null) {
                out.append(c);
            }
        }
        return out == null ? value : out.toString();
    }

    /** Format a session time label: now, HH:mm, Mon, or 12 Dec. */
    static String timeLabel(long updatedAt, long nowMs, TimeZone timeZone) {
        if (updatedAt <= 0) return "";
        long now = nowMs > 0 ? nowMs : System.currentTimeMillis();
        if (updatedAt >= now - 59_999L) return "now";
        TimeZone zone = timeZone == null ? TimeZone.getDefault() : timeZone;
        Calendar at = Calendar.getInstance(zone, Locale.ENGLISH);
        at.setTimeInMillis(updatedAt);
        Calendar nowCal = Calendar.getInstance(zone, Locale.ENGLISH);
        nowCal.setTimeInMillis(now);
        if (at.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR)
                && at.get(Calendar.DAY_OF_YEAR) == nowCal.get(Calendar.DAY_OF_YEAR)) {
            return two(at.get(Calendar.HOUR_OF_DAY)) + ":" + two(at.get(Calendar.MINUTE));
        }
        long days = dayIndex(nowCal) - dayIndex(at);
        if (days >= 1 && days <= 6) {
            int weekday = at.get(Calendar.DAY_OF_WEEK) - 1;
            if (weekday < 0 || weekday >= WEEKDAYS.length) weekday = 0;
            return WEEKDAYS[weekday];
        }
        int month = at.get(Calendar.MONTH);
        if (month < 0 || month >= MONTHS.length) month = 0;
        return at.get(Calendar.DAY_OF_MONTH) + " " + MONTHS[month];
    }

    private static long dayIndex(Calendar local) {
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ENGLISH);
        utc.clear();
        utc.set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH));
        return utc.getTimeInMillis() / 86_400_000L;
    }

    private static String two(int value) {
        return value < 10 ? "0" + value : Integer.toString(value);
    }

    /** Freshness caption of the drawer header. */
    static String freshnessLabel(String syncState, long fetchedAt, long nowMs, TimeZone timeZone) {
        String state = syncState == null ? "" : syncState;
        if ("live".equals(state)) return "";
        if ("unauthorized".equals(state) || "signin".equals(state)) return "Sign in again";
        String clock = fetchedAt > 0 ? timeLabel(fetchedAt, nowMs, timeZone) : "";
        if ("offline".equals(state)) {
            return clock.isEmpty() ? "Offline" : "Offline \u00b7 updated " + clock;
        }
        if ("error".equals(state)) return "Couldn't refresh";
        if ("connecting".equals(state)) return clock.isEmpty() ? "Connecting" : "Updated " + clock;
        return clock.isEmpty() ? "" : "Updated " + clock;
    }

    static String normalizeFilter(String value) {
        if (value == null) return FILTER_ALL;
        String lower = value.trim().toLowerCase(Locale.ROOT);
        switch (lower) {
            case FILTER_RUNNING:
            case FILTER_UNREAD:
            case FILTER_FAILED:
            case FILTER_PINNED:
            case FILTER_ARCHIVED:
                return lower;
            case FILTER_INPUT:
            case "needsinput":
            case "needs-input":
            case "needs_input":
                return FILTER_INPUT;
            default:
                return FILTER_ALL;
        }
    }

    private static int parseInt(String value, int fallback) {
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException invalid) {
            return fallback;
        }
    }

    private enum BlockKind { PINNED, WORKSPACE, UNGROUPED }

    private static final class Block {
        BlockKind kind;
        SessionMerge.Workspace workspace;
        List<SessionMerge.Session> rows = Collections.emptyList();
        int total;
        boolean expanded;
    }

    private static final class Positioned {
        int blockIndex;
        SessionMerge.Session session;
    }

    // Kept for callers that want an ordered snapshot map of workspaces by id.
    static Map<String, SessionMerge.Workspace> indexWorkspaces(List<SessionMerge.Workspace> workspaces) {
        Map<String, SessionMerge.Workspace> out = new LinkedHashMap<>();
        if (workspaces == null) return out;
        for (SessionMerge.Workspace workspace : workspaces) {
            if (workspace != null && SessionMerge.validId(workspace.id)) out.put(workspace.id, workspace);
        }
        return out;
    }
}
