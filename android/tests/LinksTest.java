package ir.aturzone.dshremote;

import ir.aturzone.dshremote.Links.Action;
import ir.aturzone.dshremote.Links.LinkTarget;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Host-JVM tests for the links that widgets send to MainActivity. Any app can send such a link, so most of
 * this file is links that must be refused.
 */
final class LinksTest {
    private static final String TOKEN = "0123456789abcdef0123456789abcdef";
    private static final Links.Servers SERVERS = Links.among(new HashSet<>(Arrays.asList(1L, 3L, 42L)));
    private static int checks;

    public static void main(String[] arguments) {
        actions();
        accepted();
        tokens();
        servers();
        ids();
        malformed();
        hostile();
        written();
        sameAsWidgets();
        System.out.println(checks + " checks passed");
    }

    /** Parse with the right token, so that only the link itself decides. */
    private static LinkTarget parse(String link) {
        return Links.parse(link, TOKEN, TOKEN, SERVERS);
    }

    private static void accepts(String link, Action action, long server, String session, String workspace) {
        LinkTarget target = parse(link);
        if (target == null) throw new AssertionError("refused " + link);
        equal(action, target.action);
        equal(server, target.serverId);
        equal(session, target.sessionId);
        equal(workspace, target.workspaceId);
    }

    private static void refuses(String link) {
        checks++;
        if (parse(link) != null) throw new AssertionError("accepted " + link);
    }

    private static void actions() {
        equal(5, Action.values().length);
        equal(Action.OPEN, Action.of("open"));
        equal(Action.NEW, Action.of("new"));
        equal(Action.SEARCH, Action.of("search"));
        equal(Action.DICTATE, Action.of("dictate"));
        equal(Action.SCAN, Action.of("scan"));
        for (String unknown : new String[] {null, "", "Open", "OPEN", "open ", "delete", "close", "new\n"}) {
            equal(null, Action.of(unknown));
        }
        // Only the two actions that change something or record sound need the token.
        yes(Action.NEW.guarded && Action.DICTATE.guarded);
        no(Action.OPEN.guarded || Action.SEARCH.guarded || Action.SCAN.guarded);
        equal("dshremote", Links.SCHEME);
        equal("widget.token", Links.EXTRA_TOKEN);
        equal("widget", Links.PREFERENCES);
        equal("token", Links.KEY_TOKEN);
    }

    private static void accepted() {
        accepts("dshremote://open", Action.OPEN, 0, "", "");
        accepts("dshremote://open?server=3", Action.OPEN, 3, "", "");
        accepts("dshremote://open?server=3&session=ses_01HZX", Action.OPEN, 3, "ses_01HZX", "");
        accepts("dshremote://open?server=3&session=a.b:c-d_E9&ws=ws:1", Action.OPEN, 3, "a.b:c-d_E9", "ws:1");
        // The keys may come in any order.
        accepts("dshremote://open?ws=w&session=s&server=42", Action.OPEN, 42, "s", "w");
        accepts("dshremote://new?server=1&ws=workspace-7", Action.NEW, 1, "", "workspace-7");
        accepts("dshremote://new", Action.NEW, 0, "", "");
        accepts("dshremote://search?server=1", Action.SEARCH, 1, "", "");
        accepts("dshremote://dictate?server=1&session=s1", Action.DICTATE, 1, "s1", "");
        accepts("dshremote://scan", Action.SCAN, 0, "", "");
        // Scanning names no server; what the link says about one is checked and then left out.
        accepts("dshremote://scan?server=3&session=s", Action.SCAN, 0, "", "");
        equal("open\n3\nses_1\nws_2", Links.eventText(parse("dshremote://open?server=3&session=ses_1&ws=ws_2")));
        equal("scan\n0\n\n", Links.eventText(parse("dshremote://scan")));
        equal("new\n1\n\nw", Links.eventText(parse("dshremote://new?server=1&ws=w")));
    }

    /** new and dictate need the token of this install; the other actions never look at it. */
    private static void tokens() {
        for (String link : new String[] {"dshremote://new?server=1", "dshremote://new",
                "dshremote://dictate?server=1&session=s", "dshremote://dictate"}) {
            yes(Links.parse(link, TOKEN, TOKEN, SERVERS) != null);
            for (String wrong : new String[] {null, "", " ", TOKEN + "0", TOKEN.substring(1), TOKEN.toUpperCase(),
                    "0123456789abcdef0123456789abcdeg", " " + TOKEN, TOKEN + "\n", "null", "true"}) {
                yes(Links.parse(link, wrong, TOKEN, SERVERS) == null);
            }
            // No token was ever created on this install: nothing matches, not even nothing.
            yes(Links.parse(link, "", "", SERVERS) == null);
            yes(Links.parse(link, null, null, SERVERS) == null);
            yes(Links.parse(link, TOKEN, "", SERVERS) == null);
            yes(Links.parse(link, TOKEN, null, SERVERS) == null);
        }
        for (String link : new String[] {"dshremote://open?server=1&session=s", "dshremote://search?server=1",
                "dshremote://scan", "dshremote://open"}) {
            yes(Links.parse(link, null, TOKEN, SERVERS) != null);
            yes(Links.parse(link, "wrong", TOKEN, SERVERS) != null);
            yes(Links.parse(link, null, "", SERVERS) != null);
        }
        // The token never makes a bad link good.
        yes(Links.parse("dshremote://new?server=2", TOKEN, TOKEN, SERVERS) == null);
        yes(Links.parse("dshremote://dictate?session=s", TOKEN, TOKEN, SERVERS) == null);
        yes(Links.tokenMatches(TOKEN, TOKEN));
        no(Links.tokenMatches("\u00e9", "e"));
        no(Links.tokenMatches("a", "ab"));
    }

    private static void servers() {
        refuses("dshremote://open?server=2");
        refuses("dshremote://open?server=4&session=s");
        refuses("dshremote://scan?server=2");
        refuses("dshremote://search?server=421");
        // Without a list of servers no server exists.
        yes(Links.parse("dshremote://open?server=1", TOKEN, TOKEN, null) == null);
        yes(Links.parse("dshremote://open?server=1", TOKEN, TOKEN, Links.among(new HashSet<>())) == null);
        yes(Links.parse("dshremote://open", TOKEN, TOKEN, null) != null);
        // A number is written the one way Links.uri writes it.
        for (String number : new String[] {"0", "00", "01", "001", "-1", "+1", "1.0", "1e0", "0x1", " 1", "1 ", "",
                "one", "\u0661", "\u0663", "\uff11", "1,3", "1;3", "9223372036854775807", "9223372036854775808",
                "18446744073709551617", "99999999999999999999999999", "1\u0000"}) {
            refuses("dshremote://open?server=" + number);
        }
        // Ids of a session and a workspace belong to a server.
        refuses("dshremote://open?session=s");
        refuses("dshremote://new?ws=w");
        refuses("dshremote://open?session=s&ws=w");
        // The largest id that is read.
        Set<Long> large = new HashSet<>(Arrays.asList(999_999_999_999_999_999L));
        yes(Links.parse("dshremote://open?server=999999999999999999", null, TOKEN, Links.among(large)) != null);
        yes(Links.parse("dshremote://open?server=1000000000000000000", null, TOKEN, id -> true) == null);
    }

    private static void ids() {
        String longest = repeat('a', 128);
        accepts("dshremote://open?server=1&session=" + longest + "&ws=" + longest, Action.OPEN, 1, longest, longest);
        refuses("dshremote://open?server=1&session=" + longest + "a");
        refuses("dshremote://open?server=1&ws=" + longest + "a");
        refuses("dshremote://open?server=1&session=");
        refuses("dshremote://open?server=1&ws=");
        yes(Links.validId("A-Za-z0-9_.:-"));
        yes(Links.validId("0"));
        yes(Links.validId(longest));
        no(Links.validId(null));
        no(Links.validId(""));
        no(Links.validId(longest + "b"));
        for (String bad : new String[] {"a b", "a/b", "../x", "a\\b", "a%2Fb", "%2e%2e", "a?b", "a#b", "a&b", "a=b",
                "a+b", "a,b", "a;b", "a@b", "a'b", "a\"b", "<a>", "a|b", "a~b", "a*b", "a!b", "(a)", "[a]", "{a}",
                "a\nb", "a\rb", "a\tb", "a\u0000b", "\u00e9", "\u0627\u0644\u0641", "\u0661\u0662", "\uff41",
                "a\u200bb", "a\u202eb", "\ud83d\ude00", " a", "a "}) {
            no(Links.validId(bad));
            refuses("dshremote://open?server=1&session=" + bad);
            refuses("dshremote://open?server=1&ws=" + bad);
        }
    }

    private static void malformed() {
        for (String link : new String[] {
            null, "", " ", "dshremote", "dshremote:", "dshremote:/", "dshremote://", "dshremote:///",
            "dshremote:open", "dshremote:/open", "dshremote:///open", "dshremote://?server=1",
            // Another scheme, or the right one written another way.
            "DSHREMOTE://open", "Dshremote://open", "dshremote ://open", " dshremote://open", "dshremotes://open",
            "dsh://open", "https://open", "http://open?server=1", "intent://open", "content://open", "file://open",
            "javascript:open", "android-app://ir.aturzone.dshremote/open",
            // Unknown or differently written actions.
            "dshremote://delete?server=1", "dshremote://Open", "dshremote://OPEN?server=1", "dshremote://open%20",
            "dshremote://ope", "dshremote://opens", "dshremote://open.", "dshremote://open,new", "dshremote://%6fpen",
            // An authority that is more than the action, a path, a fragment.
            "dshremote://open/", "dshremote://open/?server=1", "dshremote://open/x?server=1", "dshremote://open//",
            "dshremote://user@open", "dshremote://open@evil.example", "dshremote://new:pass@open?server=1",
            "dshremote://open:80", "dshremote://open:80?server=1", "dshremote://open.evil.example",
            "dshremote://open#", "dshremote://open#server=1", "dshremote://open?server=1#x",
            "dshremote://open?server=1&session=s#x", "dshremote://open\\new", "dshremote://open\n",
            "dshremote://open ", "dshremote://open\u0000",
            // A query that is not exactly key=value pairs of the three keys, each once.
            "dshremote://open?", "dshremote://open??server=1", "dshremote://open?server", "dshremote://open?server=",
            "dshremote://open?=1", "dshremote://open?=", "dshremote://open?&", "dshremote://open?server=1&",
            "dshremote://open?&server=1", "dshremote://open?server=1&&session=s", "dshremote://open?server=1?session=s",
            "dshremote://open?server=1&server=1", "dshremote://open?server=1&server=3",
            "dshremote://open?server=1&session=a&session=a", "dshremote://open?server=1&session=a&session=b",
            "dshremote://open?server=1&ws=a&ws=b", "dshremote://open?server=1&x=1", "dshremote://open?x=1",
            "dshremote://open?server=1&token=" + TOKEN, "dshremote://new?server=1&widget.token=" + TOKEN,
            "dshremote://open?Server=1", "dshremote://open?SERVER=1", "dshremote://open?server=1&Session=s",
            "dshremote://open?server =1", "dshremote://open? server=1", "dshremote://open?server=1;session=s",
            "dshremote://open?server=1%26session=s", "dshremote://open?server%3D1", "dshremote://open?s%65rver=1",
            "dshremote://open?server=1&session=s=t", "dshremote://open?server=1=3", "dshremote://open?server[]=1",
            "dshremote://open?server=1&session[]=s", "dshremote://open?server=1\n&session=s",
        }) {
            refuses(link);
        }
    }

    private static void hostile() {
        // Very long input is refused before it is read.
        equal(400, Links.MAX_LINK_LENGTH);
        refuses("dshremote://open?server=1&session=" + repeat('a', 400));
        refuses("dshremote://open?server=1" + repeat('&', 100_000));
        refuses("dshremote://open?" + repeat('a', 1_000_000));
        // The longest link that can be written still fits.
        String longest = Links.uri(Action.DICTATE, 999_999_999_999_999_999L, repeat('a', 128), repeat('b', 128));
        yes(longest.length() <= Links.MAX_LINK_LENGTH);
        yes(Links.parse(longest, TOKEN, TOKEN, id -> true) != null);
        // A list of servers that fails does so loudly, not as an accepted link.
        boolean thrown = false;
        try {
            Links.parse("dshremote://open?server=1", TOKEN, TOKEN, id -> {
                throw new IllegalStateException();
            });
        } catch (IllegalStateException expected) {
            thrown = true;
        }
        yes(thrown);
        // The list is not asked about text that is no id.
        yes(Links.parse("dshremote://open?server=x", TOKEN, TOKEN, id -> {
            throw new IllegalStateException();
        }) == null);
        // Every single wrong character in a valid link gives a refusal or another valid target, never an error.
        String valid = "dshremote://new?server=3&session=ab&ws=cd";
        for (int at = 0; at < valid.length(); at++) {
            for (char wrong : new char[] {'\u0000', ' ', '/', '?', '&', '=', '#', '%', ':', '@', '\n', '\u00e9', '9'}) {
                String changed = valid.substring(0, at) + wrong + valid.substring(at + 1);
                LinkTarget target = Links.parse(changed, TOKEN, TOKEN, SERVERS);
                checks++;
                if (target == null) continue;
                yes(target.action != null && (target.serverId == 0 || SERVERS.contains(target.serverId)));
                yes(target.sessionId.isEmpty() || Links.validId(target.sessionId));
                yes(target.workspaceId.isEmpty() || Links.validId(target.workspaceId));
            }
        }
    }

    private static void written() {
        equal("dshremote://scan", Links.uri(Action.SCAN, 0, null, null));
        equal("dshremote://open", Links.uri(Action.OPEN, 0, null, null));
        equal("dshremote://open?server=3", Links.uri(Action.OPEN, 3, null, null));
        equal("dshremote://open?server=3&session=s1", Links.uri(Action.OPEN, 3, "s1", null));
        equal("dshremote://open?server=3&session=s1&ws=w1", Links.uri(Action.OPEN, 3, "s1", "w1"));
        equal("dshremote://new?server=3&ws=w1", Links.uri(Action.NEW, 3, null, "w1"));
        equal("dshremote://dictate?server=3", Links.uri(Action.DICTATE, 3, "", ""));
        // What cannot be part of a link is left out, never escaped.
        equal("dshremote://open?server=3", Links.uri(Action.OPEN, 3, "a b", "x/y"));
        equal("dshremote://open?session=s1", Links.uri(Action.OPEN, -3, "s1", null));
        // Different targets are different links: Android tells pending intents apart by them.
        Set<String> links = new HashSet<>();
        for (Action action : Action.values()) {
            for (long server : new long[] {0, 1, 3}) {
                for (String session : new String[] {null, "a", "b"}) {
                    for (String workspace : new String[] {null, "a", "b"}) {
                        String link = Links.uri(action, server, session, workspace);
                        yes(links.add(link));
                        // A link that names a server is read back as it was written.
                        if (server == 0) continue;
                        LinkTarget target = parse(link);
                        equal(action, target.action);
                        if (action == Action.SCAN) continue;
                        equal(server, target.serverId);
                        equal(session == null ? "" : session, target.sessionId);
                        equal(workspace == null ? "" : workspace, target.workspaceId);
                    }
                }
            }
        }
        equal(5 * 3 * 3 * 3, links.size());
    }

    /** The widgets build their links in WidgetIntents. Both classes must write and read the same text. */
    private static void sameAsWidgets() {
        equal(Links.SCHEME, WidgetIntents.SCHEME);
        equal(Links.EXTRA_TOKEN, WidgetIntents.EXTRA_WIDGET_TOKEN);
        equal(Links.PREFERENCES, WidgetIntents.PREFERENCES);
        equal(Links.KEY_TOKEN, WidgetIntents.KEY_TOKEN);
        for (Action action : Action.values()) {
            yes(WidgetIntents.validAction(action.wire));
            yes(WidgetIntents.tokenRequired(action.wire) == action.guarded);
            for (long server : new long[] {-1, 0, 1, 42}) {
                for (String session : new String[] {null, "", "ses_1", "a b", repeat('s', 128), repeat('s', 129)}) {
                    for (String workspace : new String[] {null, "ws:1", "x/y"}) {
                        String link = WidgetIntents.uriString(action.wire, server, session, workspace);
                        equal(link, Links.uri(action, server, session, workspace));
                        // A widget names a session only together with its server.
                        boolean orphan = server <= 0 && link.contains("=");
                        yes(parse(link) == null == orphan);
                    }
                }
            }
        }
        for (String id : new String[] {null, "", "a", "a.b:c-d_e", "a b", "\u00e9", repeat('x', 128), repeat('x', 129)}) {
            yes(WidgetIntents.validId(id) == Links.validId(id));
        }
    }

    private static String repeat(char c, int count) {
        char[] chars = new char[count];
        Arrays.fill(chars, c);
        return new String(chars);
    }

    private static void yes(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("expected true");
    }

    private static void no(boolean condition) {
        checks++;
        if (condition) throw new AssertionError("expected false");
    }

    private static void equal(Object expected, Object actual) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }

    private static void equal(long expected, long actual) {
        checks++;
        if (expected != actual) throw new AssertionError("expected " + expected + " but was " + actual);
    }
}
