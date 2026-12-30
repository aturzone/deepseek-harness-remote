package ir.aturzone.dshremote;

/**
 * What came from outside and waits for the user: the link of a widget or a shared text. The newest one wins. Neither
 * is told while the app is locked. A link is told once. A shared text stays until the user chose a session or
 * closed the sheet, so it survives a new Activity. Pure Java, main thread only.
 */
final class Arrivals {
    private String link = "";
    private SharedText share;
    private boolean told;

    /** {@code eventText} is the text of ON_LINK. */
    void link(String eventText) {
        link = eventText;
        // Blood closes the sheet of a text that it already shows, and reports that.
        if (!told) share = null;
    }

    void share(SharedText text) {
        link = "";
        share = text;
        told = false;
    }

    /** The link to follow now, or an empty text. */
    String takeLink() {
        String now = link;
        link = "";
        return now;
    }

    /** The text to show now, or null when there is none or it is on the screen already. */
    SharedText tellShare() {
        if (told || share == null) return null;
        told = true;
        return share;
    }

    /** What a saved state must keep, or null. */
    SharedText waiting() { return share; }

    String waitingLink() { return link; }

    /** The user chose where the text goes. */
    SharedText takeShare() {
        SharedText now = share;
        endShare();
        return now;
    }

    void endShare() {
        share = null;
        told = false;
    }
}
