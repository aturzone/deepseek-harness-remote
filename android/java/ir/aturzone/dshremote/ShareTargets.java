package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/**
 * The sessions that can take a shared text, for ON_SHARE_ROWS. Each line is {@code server, session, workspace,
 * state, time, title, subtitle}, separated by tabs. The rows of a server come together, newest first, and leave out
 * what {@link HomePage} leaves out. Pure Java.
 */
final class ShareTargets {
    static final int MAX_ROWS = 60;
    /** Every server shows its newest sessions, however many servers there are. */
    static final int LEAST_ROWS = 5;

    private ShareTargets() {}

    static String build(List<RowsCodec.Input> servers, long now, TimeZone zone) {
        StringBuilder out = new StringBuilder(1024);
        if (servers.isEmpty()) return "";
        int each = Math.max(LEAST_ROWS, MAX_ROWS / servers.size());
        for (RowsCodec.Input server : servers) {
            List<SessionMerge.Session> rows = new ArrayList<>();
            for (SessionMerge.Session session : server.sessions) if (HomePage.shown(session)) rows.add(session);
            rows.sort(RowsCodec.recentFirst());
            for (SessionMerge.Session session : rows.subList(0, Math.min(each, rows.size()))) {
                String place = "";
                for (SessionMerge.Workspace workspace : server.workspaces) {
                    if (workspace.id.equals(session.workspaceId)) place = HomePage.name(workspace);
                }
                RowsCodec.line(out, Long.toString(server.serverId), session.id,
                        session.workspaceId == null ? "" : session.workspaceId, String.valueOf(HomePage.code(session)),
                        RowsCodec.timeLabel(session.updatedAt, now, zone), HomePage.title(session), HomePage.about(session, place));
            }
        }
        return out.toString();
    }
}
