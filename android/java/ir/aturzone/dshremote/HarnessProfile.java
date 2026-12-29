package ir.aturzone.dshremote;

import java.io.File;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * One kind of server: what the app has to know about it before it connects, and the factory of its connection. The ids
 * are those of {@code core/profile.blood}, which has the words for the screens. docs/plans/HARNESS-PROFILES.md tells
 * how to add one. Pure Java.
 */
final class HarnessProfile {
    /** How the user signs in. */
    enum Login {
        /** The server says which one: a user name and password, a login link, or an approval on the computer. */
        SERVER_CHOOSES,
        /** Only a page in the web view can do it. */
        WEB
    }

    /** What the native client can do with the server. */
    enum Capability { SESSIONS, CHAT, ASKS }

    /** Makes no network call. Fails when the address cannot be used. */
    interface Factory {
        HarnessAccess open(long serverId, String address, File cookies, LongSupplier clock)
                throws HarnessFailure.HarnessException;
    }

    static final String DSH = "dsh";
    /** The kind of a server whose saved id is damaged. No profile may use this id. */
    static final String UNKNOWN = "unknown";
    static final int MAX_ID = 32;

    private static final Map<String, HarnessProfile> KNOWN = new LinkedHashMap<>();

    static {
        add(new HarnessProfile(DSH, "DeepSeek Harness", 0, Login.SERVER_CHOOSES, EnumSet.allOf(Capability.class), DshAccess::new));
    }

    final String id;
    final String name;
    /** The identity of a new server, as in {@code core/identity.blood}. */
    final int theme;
    final Login login;
    final Set<Capability> capabilities;
    private final Factory factory;

    private HarnessProfile(String id, String name, int theme, Login login, Set<Capability> capabilities, Factory factory) {
        this.id = id;
        this.name = name;
        this.theme = theme;
        this.login = login;
        this.capabilities = Collections.unmodifiableSet(capabilities);
        this.factory = factory;
    }

    private static void add(HarnessProfile profile) { KNOWN.put(profile.id, profile); }

    /**
     * The profile for a saved id. No id means DSH, because older lists have none. An id that this version does not know
     * gets a profile without a native client, so that no server is addressed with the protocol of another kind.
     */
    static HarnessProfile of(String id) {
        String clean = cleanId(id);
        HarnessProfile known = KNOWN.get(clean);
        return known != null ? known
                : new HarnessProfile(clean, "Another harness", 0, Login.WEB, EnumSet.noneOf(Capability.class), null);
    }

    /** The id to keep for {@code id}, as {@code harness_id} in Blood gives it. */
    static String cleanId(String id) {
        String clean = id == null ? "" : id.trim();
        return clean.isEmpty() ? DSH : clean.length() > MAX_ID ? UNKNOWN : clean;
    }

    /** Whether this version has a native client for the server. */
    boolean connects() { return factory != null; }

    HarnessAccess open(long serverId, String address, File cookies, LongSupplier clock)
            throws HarnessFailure.HarnessException {
        if (factory == null) throw new HarnessFailure.HarnessException(HarnessFailure.VERSION, "");
        return factory.open(serverId, address, cookies, clock);
    }
}
