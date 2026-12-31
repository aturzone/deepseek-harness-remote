package ir.aturzone.openhub.bridge;

/** Bridge op numbers. core/port/frame.blood holds the same names and numbers. */
public final class Ops {
    /** Java to Blood. Payload: 1 when the system appearance is dark, else 0. */
    public static final int SYSTEM_THEME = 1;
    /** Blood to Java. Payload: 1 when the system bars need dark icons, else 0. */
    public static final int SYSTEM_BARS = 2;
    /** Blood to Java, with the id of the request to cancel. No payload and no answer of its own. */
    public static final int SYSTEM_CANCEL = 3;
    /** The good end of a request. Payload: the result of its op. */
    public static final int SYSTEM_DONE = 4;
    /** The bad end of a request. Payload: a code of {@link Failures} as u16. */
    public static final int SYSTEM_FAIL = 5;
    /** Java to Blood. Payload: the BCP-47 tag of the system language, UTF-8. */
    public static final int SYSTEM_LOCALE = 6;
    /** Blood to Java. Payload: UTF-8 text to put on the clipboard. */
    public static final int SYSTEM_CLIPBOARD = 7;
    /** Blood to Java. Payload: one byte, 0 for a light tap and 1 for a stronger one. */
    public static final int SYSTEM_HAPTIC = 8;
    /** Java to Blood. Payload: 1 while another window covers the app, else 0. */
    public static final int SYSTEM_COVERED = 9;
    /** Java to Blood. Payload: 1 while the phone is in battery saver, else 0. */
    public static final int SYSTEM_POWER_SAVE = 10;
    /** Java to Blood. Payload: 1 when the phone gets a network, 0 when it loses it. */
    public static final int SYSTEM_NETWORK = 11;
    /** Opens one page outside the app. Payload: its address, UTF-8. Done: empty, once another app has it. */
    public static final int SYSTEM_OPEN_LINK = 12;
    /** To Blood: minutes east of UTC now, plus one day so that the number is not negative. */
    public static final int SYSTEM_ZONE = 13;
    /** From Blood: 1 while a secret is on the screen, so that it is in no picture of the screen, else 0. */
    public static final int SYSTEM_SECURE = 14;
    /** Opens the page of this app in the settings of the phone. No payload. Done: empty, once it is there. */
    public static final int SYSTEM_SETTINGS = 15;

    /** One statement without rows. Done: changed rows, u64. */
    public static final int DB_EXEC = 16;
    /** One statement with rows. Done: the rows. */
    public static final int DB_QUERY = 17;
    /** Several statements in one transaction. Done: changed rows, u64. */
    public static final int DB_TX = 18;
    /** DB_TX on a copy of the file, which replaces the file only on success. Done: changed rows, u64. */
    public static final int DB_MIGRATE = 19;
    /** Moves a damaged database and its sidecars aside. No payload; Done: empty. */
    public static final int DB_DISCARD = 20;

    /** One HTTP exchange. Answers: NET_HEAD, then NET_CHUNK or NET_EVENTS. Done: empty. */
    public static final int NET_HTTP = 32;
    /** Java to Blood, with the id of the request. The status and headers of the answer. */
    public static final int NET_HEAD = 33;
    /** Java to Blood, with the id of the request. The next bytes of the body. */
    public static final int NET_CHUNK = 34;
    /** Java to Blood, with the id of the request. One or more server-sent events. */
    public static final int NET_EVENTS = 35;
    /** Blood to Java, with the id of the request. How many payload bytes Blood has taken, u32. */
    public static final int NET_TAKEN = 36;
    /** One WebSocket. Answers: NET_HEAD when it is open, then NET_MESSAGE. Done: it was closed. */
    public static final int NET_SOCKET = 37;
    /** Blood to Java, with the id of the socket. One message: its kind, u8, then its bytes. */
    public static final int NET_SEND = 38;
    /** Java to Blood, with the id of the socket. One message: its kind, u8, then its bytes. */
    public static final int NET_MESSAGE = 39;

    /** Seals bytes for one place. Done: the sealed bytes. */
    public static final int VAULT_SEAL = 48;
    /** Opens what VAULT_SEAL made for the same place. Done: the bytes. */
    public static final int VAULT_OPEN = 49;
    /** Destroys a key and with it everything it sealed. Done: empty. */
    public static final int VAULT_FORGET = 50;
    /** Bytes that nobody can guess. Payload: how many, u32, at most 64. Done: the bytes. */
    public static final int VAULT_RANDOM = 51;

    /** The user chooses one file. Payload: the most bytes, u32. Done: name, type and bytes, or nothing. */
    public static final int FILE_PICK = 64;
    /** Makes pixels of one picture. Payload: its size and the limits, u32 each. Done: width, height, RGBA. */
    public static final int FILE_DECODE = 65;
    /** Blood to Java, with the id of an open FILE_DECODE or FILE_SAVE. The next bytes of it. */
    public static final int FILE_PART = 66;
    /** The user chooses where to save one file. Payload: size, name, type. Done: 1 when saved, else nothing. */
    public static final int FILE_SAVE = 67;

    /** Looks for codes with the camera until it is cancelled. Payload: 1 when the user may be asked for it, else 0. */
    public static final int CAMERA_SCAN = 80;
    /** Java to Blood, with the id of the scan. 0 while the user is asked, 1 with a picture, 2 with a light too. */
    public static final int CAMERA_STATE = 81;
    /** Java to Blood, with the id of the scan. The text of a code, UTF-8, or nothing when it has none of use. */
    public static final int CAMERA_TEXT = 82;
    /** Blood to Java, with the id of the scan. Left, top, width, height and corner, u32 sixteenths of a dp. */
    public static final int CAMERA_PLACE = 83;
    /** Blood to Java, with the id of the scan. 1 to switch the light on, else 0. */
    public static final int CAMERA_TORCH = 84;

    /** Java to headless Blood. A widget has to be painted. Payload: sizes, and what the phone is like. */
    public static final int WIDGET_SHOW = 96;
    /** Measures texts in the real fonts. Done: width, characters that fit, ascent and descent of each. */
    public static final int WIDGET_MEASURE = 97;
    /** Headless Blood to Java. The pictures, or none. It ends the run. */
    public static final int WIDGET_PAINT = 98;
    /** Blood to Java. What the widgets show has changed. No payload. */
    public static final int WIDGET_CHANGED = 99;
    /** Java to Blood. The user pressed a place of a widget. Payload: which one, UTF-8, as Blood wrote it. */
    public static final int WIDGET_OPEN = 100;

    private Ops() {}
}
