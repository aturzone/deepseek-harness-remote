package ir.aturzone.dshremote;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Which servers are read for a widget now, and when a server was last read. Kept in memory only: after a new start of
 * the process the first periodic update reads the server again. Pure Java.
 */
final class WidgetSync {
    /** The least time between two reads that the user did not ask for. */
    static final long AUTOMATIC_MS = 10 * 60_000L;

    private static final Set<Long> READING = new HashSet<>();
    private static final Set<Long> SHOWN = new HashSet<>();
    private static final Map<Long, Long> TRIED = new HashMap<>();
    /** The native client is on the screen and reads the server itself. */
    private static volatile boolean appShown;

    private WidgetSync() {}

    static void appShown(boolean shown) { appShown = shown; }

    /** Whether to read the server now. After true, call {@link #end}. {@code now} never goes back. */
    static synchronized boolean begin(long serverId, boolean manual, long now) {
        if (serverId <= 0 || appShown || READING.contains(serverId)) return false;
        Long tried = TRIED.get(serverId);
        if (!manual && tried != null && now - tried < AUTOMATIC_MS) return false;
        TRIED.put(serverId, now);
        READING.add(serverId);
        if (manual) SHOWN.add(serverId);
        return true;
    }

    /** Whether the widgets say that the server is read. */
    static synchronized boolean running(long serverId) { return SHOWN.contains(serverId); }

    /** The widgets do not wait for the answer any longer. */
    static synchronized void hide(long serverId) { SHOWN.remove(serverId); }

    static synchronized void end(long serverId) {
        READING.remove(serverId);
        SHOWN.remove(serverId);
    }
}
