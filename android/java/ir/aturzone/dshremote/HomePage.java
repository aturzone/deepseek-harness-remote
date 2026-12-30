package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Builds the native Home page in the row format of {@link RowsCodec}: {@code Needs you}, {@code Running} and
 * {@code Pinned} groups, then every workspace with its newest sessions, then {@code Ungrouped}. A session appears
 * once. The freshness field of the header holds the time of the last list, and is empty when there was none.
 *
 * <p>Home leaves out archived sessions, sub-agents, and blank sessions that DSH itself hides. Pure Java.
 */
final class HomePage {
    private HomePage() {}

    static final int MAX_NEEDS = 20;
    static final int MAX_RUNNING = 30;
    static final int MAX_PINNED = 30;
    static final int PREVIEW = 5;
    /** Rows of one workspace after "Show all". The web view has the rest. */
    static final int MAX_WORKSPACE = 60;
    static final int MAX_ROWS = 200;

    /** What the user folded or opened. The text is {@code id} for a folded workspace, {@code id!} for a full one. */
    static final class View {
        final Set<String> folded = new HashSet<>();
        final Set<String> full = new HashSet<>();

        static View parse(String text) {
            View view = new View();
            if (text == null) return view;
            for (String part : text.split(",")) {
                boolean all = part.endsWith("!");
                String id = all ? part.substring(0, part.length() - 1) : part;
                if (SessionMerge.validId(id)) (all ? view.full : view.folded).add(id);
            }
            return view;
        }
    }

    static String build(RowsCodec.Input data, View view, long now, TimeZone zone) {
        Map<String, SessionMerge.Workspace> workspaces = new LinkedHashMap<>();
        List<SessionMerge.Workspace> order = new ArrayList<>(data.workspaces);
        order.sort(Comparator.comparingInt((SessionMerge.Workspace w) -> w.position).thenComparing(w -> w.id));
        for (SessionMerge.Workspace workspace : order) workspaces.putIfAbsent(workspace.id, workspace);

        List<SessionMerge.Session> needs = new ArrayList<>();
        List<SessionMerge.Session> running = new ArrayList<>();
        List<SessionMerge.Session> pinned = new ArrayList<>();
        List<SessionMerge.Session> loose = new ArrayList<>();
        Map<String, List<SessionMerge.Session>> grouped = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        int total = 0;
        int unread = 0;
        int input = 0;
        for (SessionMerge.Session session : data.sessions) {
            if (!shown(session)) continue;
            total++;
            if (session.unread()) unread++;
            if (session.needsInput()) input++;
            SessionMerge.Workspace workspace = session.workspaceId == null ? null : workspaces.get(session.workspaceId);
            if (workspace != null) counts.merge(workspace.id, 1, Integer::sum);
            if (session.needsInput() || (session.unread() && !session.running)) needs.add(session);
            else if (session.running) running.add(session);
            else if (session.pinned) pinned.add(session);
            else if (workspace == null) loose.add(session);
            else grouped.computeIfAbsent(workspace.id, id -> new ArrayList<>()).add(session);
        }
        int runningCount = running.size();
        needs.sort(Comparator.comparingInt(HomePage::urgency).thenComparing(RowsCodec.recentFirst()));
        for (List<SessionMerge.Session> group : Arrays.asList(running, pinned, loose)) group.sort(RowsCodec.recentFirst());
        spill(needs, MAX_NEEDS, workspaces, grouped, loose);
        spill(running, MAX_RUNNING, workspaces, grouped, loose);
        spill(pinned, MAX_PINNED, workspaces, grouped, loose);

        StringBuilder out = new StringBuilder(4096);
        RowsCodec.line(out, RowsCodec.VERSION, Long.toString(data.serverId), Long.toString(data.generation),
                data.syncState, clock(data.fetchedAt, now, zone), Integer.toString(total), "0",
                Integer.toString(runningCount), Integer.toString(unread), Integer.toString(input));
        int left = MAX_ROWS;
        left -= group(out, "Needs you", needs, left, workspaces, now, zone);
        left -= group(out, "Running", running, left, workspaces, now, zone);
        left -= group(out, "Pinned", pinned, left, workspaces, now, zone);
        for (SessionMerge.Workspace workspace : workspaces.values()) {
            List<SessionMerge.Session> rows = grouped.getOrDefault(workspace.id, Collections.emptyList());
            rows.sort(RowsCodec.recentFirst());
            boolean folded = view.folded.contains(workspace.id);
            RowsCodec.line(out, "W", workspace.id, name(workspace),
                    Integer.toString(counts.getOrDefault(workspace.id, 0)), folded ? "0" : "1");
            if (folded) continue;
            int limit = Math.min(left, view.full.contains(workspace.id) ? MAX_WORKSPACE : PREVIEW);
            int take = Math.min(limit, rows.size());
            for (SessionMerge.Session session : rows.subList(0, take)) row(out, session, "", now, zone);
            left -= take;
            if (take < rows.size()) RowsCodec.line(out, "M", workspace.id, Integer.toString(rows.size() - take));
        }
        group(out, "Ungrouped", loose, left, workspaces, now, zone);
        return out.toString();
    }

    static boolean shown(SessionMerge.Session session) {
        if (session.archived || "subagent".equals(session.origin)) return false;
        if (session.running || session.needsInput()) return true;
        // A workspace can name a session before the session list has it.
        boolean unknown = session.updatedAt <= 0 && session.title.isEmpty();
        return !session.blank && !unknown;
    }

    private static int urgency(SessionMerge.Session session) {
        return session.needsInput() ? 0 : session.failed ? 1 : 2;
    }

    /** Move the rows over the limit of a top group to their workspaces. */
    private static void spill(List<SessionMerge.Session> group, int limit, Map<String, SessionMerge.Workspace> workspaces,
            Map<String, List<SessionMerge.Session>> grouped, List<SessionMerge.Session> loose) {
        if (group.size() <= limit) return;
        List<SessionMerge.Session> rest = group.subList(limit, group.size());
        for (SessionMerge.Session session : rest) {
            if (session.workspaceId == null || !workspaces.containsKey(session.workspaceId)) loose.add(session);
            else grouped.computeIfAbsent(session.workspaceId, id -> new ArrayList<>()).add(session);
        }
        rest.clear();
    }

    private static int group(StringBuilder out, String label, List<SessionMerge.Session> rows, int left,
            Map<String, SessionMerge.Workspace> workspaces, long now, TimeZone zone) {
        int take = Math.min(left, rows.size());
        if (take == 0) return 0;
        RowsCodec.line(out, "G", label);
        for (SessionMerge.Session session : rows.subList(0, take)) {
            SessionMerge.Workspace workspace = session.workspaceId == null ? null : workspaces.get(session.workspaceId);
            row(out, session, workspace == null ? "" : name(workspace), now, zone);
        }
        return take;
    }

    private static void row(StringBuilder out, SessionMerge.Session session, String place, long now, TimeZone zone) {
        RowsCodec.line(out, "S", session.id, session.workspaceId == null ? "" : session.workspaceId,
                String.valueOf(code(session)), RowsCodec.flags(session), RowsCodec.timeLabel(session.updatedAt, now, zone),
                title(session), about(session, place));
    }

    static String title(SessionMerge.Session session) {
        String title = session.title.trim();
        return !title.isEmpty() ? title : session.blank ? "New session" : "Untitled session";
    }

    /** The state in words and the workspace, or the one that there is. */
    static String about(SessionMerge.Session session, String place) {
        String state = words(session);
        return state.isEmpty() || place.isEmpty() ? state + place : state + " · " + place;
    }

    /** As {@link SessionMerge.Session#stateCode}, but an unseen failure shows as a failure. */
    static char code(SessionMerge.Session session) {
        if (session.needsInput()) return 'i';
        if (session.running) return 'r';
        if (session.failed) return 'f';
        return session.unread() ? 'u' : '-';
    }

    private static String words(SessionMerge.Session session) {
        if (session.needsInput()) {
            if (session.pendingInput.contains("approval")) return "Needs approval";
            return session.pendingInput.contains("question") ? "Needs an answer" : "Needs input";
        }
        if (session.running) return "Running";
        if (session.failed) return "Failed";
        if (session.completedTurn > session.readTurn) return "Finished";
        return session.manualUnread ? "Unread" : "";
    }

    /** The title of a workspace, or the last part of its path. */
    static String name(SessionMerge.Workspace workspace) {
        if (!workspace.title.trim().isEmpty()) return workspace.title;
        String[] parts = workspace.path.split("[/\\\\]");
        return parts.length == 0 || parts[parts.length - 1].isEmpty() ? RowsCodec.displayWorkspace(workspace) : parts[parts.length - 1];
    }

    /** A time that stays true while it is on the screen, unlike "now". */
    static String clock(long at, long now, TimeZone zone) {
        return RowsCodec.timeLabel(at, Math.max(now, at + 60_000), zone);
    }
}
