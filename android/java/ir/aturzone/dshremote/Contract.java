package ir.aturzone.dshremote;

/**
 * Wire numbers shared by Blood, bridge.c, NativeBridge and the Java host for v0.0.3.
 * Existing 0.0.2 numbers (ops 1..11, events 1..9, reads 1..3) stay in NativeBridge.
 */
final class Contract {
    private Contract() {}

    static final int OP_DOCK = 12;
    static final int OP_DOCK_READY = 13;
    static final int OP_OPEN_SESSION = 14;
    static final int OP_NEW_SESSION = 15;
    static final int OP_SESSION_ACTION = 16;
    static final int OP_ROWS = 17;
    static final int OP_SYNC = 18;
    static final int OP_PICK_IMAGE = 19;
    static final int OP_CLEAR_IMAGE = 20;
    static final int OP_COPY = 21;
    static final int OP_PRESENT = 22;
    static final int OP_VOICE = 23;
    static final int OP_SETTING = 24;
    static final int OP_SEARCH = 25;

    static final int ON_DOCK = 10;
    static final int ON_ROWS = 11;
    static final int ON_SYNC = 12;
    static final int ON_SERVERS = 13;
    static final int ON_SESSION_SHOWN = 14;
    static final int ON_NAV_RESULT = 15;
    static final int ON_IMAGE = 16;
    static final int ON_VOICE = 17;
    static final int ON_VOICE_LEVEL = 18;
    static final int ON_VOICE_TEXT = 19;
    static final int ON_LINK = 20;
    static final int ON_PAGE_PROGRESS = 21;
    static final int ON_PAGE_READY = 22;
    static final int ON_SEARCH = 23;
    static final int ON_TRIM = 24;

    static final int Q_SERVER_IMAGE = 1;
    static final int Q_SETTINGS = 2;
    static final int Q_UI_STATE = 3;
    static final int Q_ROWS_CACHED = 4;
}
