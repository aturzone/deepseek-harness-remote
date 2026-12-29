package ir.aturzone.dshremote;

/**
 * The colours of a home-screen widget in the three looks of the app, from core/tokens.blood. Pure Java. The tile
 * under a server mark is dark in every look, because the dots of a mark are light.
 */
final class WidgetLook {
    static final int OBSIDIAN = 0;
    static final int DAMDAST = 1;
    static final int NIGHT_MINT = 2;

    private static final WidgetLook[] ALL = {
        new WidgetLook(OBSIDIAN, 0xFF212123, 0xFF2C2C2E, 0xFF1B1B1C, 0xFFF9FAFB, 0xFFCFD3D6, 0xFFADB2B8, 0xFFF59E0B,
                0xFF7FE0C2, 0xFFF25A5A, 0xFF22C55E, 0xFF81858C, 0xFF4ED17E, 0xFFF7AD31),
        new WidgetLook(DAMDAST, 0xFFFFFFFF, 0xFFF1F0EA, 0xFF1F1E1D, 0xFF1F1E1D, 0xFF3F3E3B, 0xFF5C5B57, 0xFFA85B00,
                0xFF0B7558, 0xFFB92C2C, 0xFF0B7F59, 0xFF676662, 0xFF0B7F59, 0xFF865400),
        new WidgetLook(NIGHT_MINT, 0xFF19221D, 0xFF24302A, 0xFF0F1512, 0xFFF4FAF7, 0xFFCDD9D2, 0xFFA6B6AD, 0xFFF59E0B,
                0xFF5BE6BC, 0xFFF25A5A, 0xFF22C55E, 0xFF82938A, 0xFF4ED17E, 0xFFF7AD31),
    };

    final int id;
    final int surface;
    /** Behind the label of a button. */
    final int raised;
    final int markTile;
    final int title;
    final int body;
    final int quiet;
    final int input;
    final int running;
    final int failed;
    final int unread;
    final int idle;
    final int online;
    final int warning;

    private WidgetLook(int id, int surface, int raised, int markTile, int title, int body, int quiet, int input,
            int running, int failed, int unread, int idle, int online, int warning) {
        this.id = id;
        this.surface = surface;
        this.raised = raised;
        this.markTile = markTile;
        this.title = title;
        this.body = body;
        this.quiet = quiet;
        this.input = input;
        this.running = running;
        this.failed = failed;
        this.unread = unread;
        this.idle = idle;
        this.online = online;
        this.warning = warning;
    }

    /** The look with this number in the Book, or Obsidian. */
    static WidgetLook of(long id) { return ALL[WidgetSnapshot.choice(id)]; }

    int state(WidgetRenderer.State state) {
        switch (state) {
            case INPUT: return input;
            case RUNNING: return running;
            case FAILED: return failed;
            case UNREAD: return unread;
            default: return idle;
        }
    }

    int health(WidgetRenderer.Health health) {
        switch (health) {
            case OK: return online;
            case SIGNIN: return warning;
            case ERROR: return failed;
            default: return idle;
        }
    }
}
