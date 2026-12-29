package ir.aturzone.dshremote;

/**
 * What one connection may tell the user. One that was made ahead is quiet: it keeps its last state for the moment when
 * the user opens the server, and it is over as soon as the server wants a sign-in or cannot be reached. Pure Java;
 * every method can be called from any thread.
 */
final class HarnessWarm {
    /** Which server to connect to ahead. Used on one thread. */
    static final class Plan {
        private long id;
        private String base = "";

        long id() { return id; }

        String base() { return base; }

        void want(long serverId, String address) {
            id = serverId;
            base = address;
        }

        void drop() { want(0, ""); }

        /** Whether to connect now. {@code busy}: there is a connection already, of any kind. */
        boolean starts(boolean shown, boolean busy) { return id != 0 && shown && !busy; }
    }

    private boolean quiet;
    private boolean over;
    private String auth;
    private String sync;

    HarnessWarm(boolean quiet) { this.quiet = quiet; }

    synchronized boolean quiet() { return quiet; }

    /** A line for the sign-in. False when nobody may see it yet. */
    synchronized boolean auth(HarnessAdapter.Step step, String line) {
        if (!quiet) return true;
        auth = line;
        if (step != HarnessAdapter.Step.CHECKING && step != HarnessAdapter.Step.READY) over = true;
        return false;
    }

    /** A line for the state of the connection. False when nobody may see it yet. */
    synchronized boolean sync(String state, String line) {
        if (!quiet) return true;
        sync = line;
        if (!state.equals(SessionSync.LIVE) && !state.equals(SessionSync.CONNECTING)) over = true;
        return false;
    }

    /** Whether the sign-in of the web view may be used. A quiet connection that would need it is over. */
    synchronized boolean borrow() {
        if (quiet) over = true;
        return !quiet;
    }

    /** A quiet connection that has nothing to do any more. */
    synchronized boolean over() { return quiet && over; }

    /**
     * The user opened the server. Returns the last two lines, of which each can be null, or null when a new connection
     * has to be made.
     */
    synchronized String[] adopt() {
        if (!quiet || over) return null;
        quiet = false;
        return new String[] {auth, sync};
    }
}
