package ir.aturzone.dshremote;

/**
 * Wire numbers shared by Blood, bridge.c, NativeBridge and the Java host.
 * Existing 0.0.2 numbers (ops 1..11, events 1..9, reads 1..3) stay in NativeBridge.
 *
 * <p>Native client requests carry the server id. Ops: {@link #OP_CONNECT} (a = login link or
 * empty, b = base address),
 * {@link #OP_LOGIN} (a = user, b = password), {@link #OP_DISCONNECT}, {@link #OP_OPEN_WEB}
 * (a = base address),
 * {@link #OP_NEW_SESSION} (a = workspace id or empty), {@link #OP_ROWS} (a = {@link HomePage.View} text) and
 * {@link #OP_SYNC} (refresh, or connect again now).
 *
 * <p>Session requests have a = session id: {@link #OP_OPEN_SESSION} (follow it, or send its whole page again),
 * {@link #OP_CLOSE_SESSION}, {@link #OP_PROMPT} (b = text), {@link #OP_PROMPT_AGAIN} (b = id of a refused message) and
 * {@link #OP_STOP}. {@link #OP_ANSWER} has a = {@code session id\nrequest id} and b = the text for {@link Ask#read}.
 * {@link #OP_DRAFT} has b = the text of the composer. {@link #OP_PROMPT_EDIT} and {@link #OP_PROMPT_REMOVE} have
 * b = id of a message that the server does not have.
 *
 * <p>Events: {@link #ON_AUTH} is {@code id\nstep\nfailure\ndetail}, {@link #ON_SYNC} is
 * {@code id\nstate\nfailure\ntime of the last update}, {@link #ON_ROWS} is a {@link HomePage} page and {@link #ON_NAV_RESULT} is
 * {@code id\nfailure\nsession id}. {@link #ON_CHAT} is a page of {@link ChatRoom} and
 * {@link #ON_ASKS} one of {@link AskRoom}. {@link #ON_DRAFT} is {@code id\nsession id\nkind\ntext} for the composer; kind is
 * {@code r} for the text of an earlier start, {@code e} for a message to edit and {@code s} for a shared text.
 * {@link #ON_LINK} is {@code action\nserver\nsession\nworkspace} of a home-screen widget, checked by {@link Links}; server is
 * 0 for the current one and an id is empty when the link has none. Failures are {@link HarnessFailure} numbers.
 *
 * <p>Voice typing belongs to the app and has id 0. {@link #OP_VOICE} has a = a command of {@link VoiceController}.
 * {@link #ON_VOICE} is a {@link VoiceEvents.State} line, {@link #ON_VOICE_LEVEL} has one byte for each level, oldest first, and
 * {@link #ON_VOICE_TEXT} is {@link VoiceEvents#formatText}.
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
    static final int OP_CONNECT = 26;
    static final int OP_LOGIN = 27;
    /** Reserved for native pairing. */
    static final int OP_PAIR = 28;
    static final int OP_DISCONNECT = 29;
    static final int OP_OPEN_WEB = 30;
    static final int OP_CLOSE_SESSION = 31;
    static final int OP_PROMPT = 32;
    static final int OP_PROMPT_AGAIN = 33;
    static final int OP_STOP = 34;
    /** The page behind the system bars is light (id 1) or dark (id 0). */
    static final int OP_BARS = 35;
    static final int OP_ANSWER = 36;
    static final int OP_PROMPT_EDIT = 37;
    static final int OP_PROMPT_REMOVE = 38;
    static final int OP_DRAFT = 39;
    /** Connect to a server ahead: id and address. Id 0 ends that. */
    static final int OP_PREWARM = 40;
    /** Ask for the permission to notify. {@link #ON_NOTIFY} answers. */
    static final int OP_NOTIFY = 41;
    /**
     * App lock: a = {@code open}, {@code on} or {@code off} asks for the screen lock of the phone, and
     * {@code settings} opens the settings that have it. {@link #ON_LOCK} answers.
     */
    static final int OP_LOCK = 42;
    /** The shared text goes to session a of server id. {@link #ON_DRAFT} of kind {@code s} brings it. */
    static final int OP_SHARE_INTO = 43;
    /** The user closed the sheet of the shared text. */
    static final int OP_SHARE_DONE = 44;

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
    static final int ON_AUTH = 25;
    static final int ON_CHAT = 26;
    static final int ON_ASKS = 27;
    static final int ON_DRAFT = 28;
    /** {@code on} or {@code off}. */
    static final int ON_NOTIFY = 29;
    /**
     * One word: {@code locked} or {@code open} when the state changed, {@code on} or {@code off} when the user
     * confirmed the setting, {@code cancel}, {@code missing} (the phone has no screen lock) or {@code failed}.
     */
    static final int ON_LOCK = 30;
    /** {@link SharedText#eventText}. */
    static final int ON_SHARE = 31;
    /** {@link ShareTargets}. */
    static final int ON_SHARE_ROWS = 32;

    // Reads 1 to 3 belong to NativeBridge: book, version and web version.
    static final int Q_ROWS_CACHED = 4;
    static final int Q_SERVER_IMAGE = 5;
    static final int Q_SETTINGS = 6;
    static final int Q_UI_STATE = 7;
    // Read 8 is the app lock, in NativeBridge.
}
