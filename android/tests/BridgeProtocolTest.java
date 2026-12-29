package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/** Host-JVM tests for the bridge protocol, handshake, allow-lists, caps, sync policy and nav tracker. */
final class BridgeProtocolTest {
    private static int checks;

    public static void main(String[] arguments) throws Exception {
        nonceAndHandshake();
        allowListsAndOrigins();
        envelopesAndTypedMessages();
        capsAndValidation();
        builders();
        syncPolicy();
        navigationTracker();
        System.out.println(checks + " checks passed");
    }

    private static void nonceAndHandshake() {
        String one = BridgeProtocol.newNonce();
        String two = BridgeProtocol.newNonce();
        yes(BridgeProtocol.isNonce(one));
        equal(32, one.length());
        yes(one.matches("[0-9a-f]{32}"));
        yes(!one.equals(two));
        yes(!BridgeProtocol.isNonce("short"));
        yes(!BridgeProtocol.isNonce("ABCDEF0123456789ABCDEF0123456789"));
        yes(!BridgeProtocol.isNonce(null));
        equal("dshr:" + one, BridgeProtocol.handshake(one));
        equal(one, BridgeProtocol.parseHandshake("dshr:" + one));
        equal(null, BridgeProtocol.parseHandshake("dshr:bad"));
        equal(null, BridgeProtocol.parseHandshake("other:" + one));
        equal(null, BridgeProtocol.parseHandshake(null));
        boolean threw = false;
        try {
            BridgeProtocol.handshake("not-a-nonce");
        } catch (IllegalArgumentException invalid) {
            threw = true;
        }
        yes(threw);
    }

    private static void allowListsAndOrigins() throws Exception {
        for (String endpoint : new String[] {"session/list", "session/state", "session/create", "session/search",
                "session/rename", "session/cancel", "workspace/pinSession", "workspace/unpinSession",
                "workspace/archiveSession", "workspace/unarchiveSession", "sessionStatus/mark"}) {
            yes(BridgeProtocol.allowedUnary(endpoint));
        }
        for (String endpoint : new String[] {"session/prompt", "$events", "$events/result", "workspace/follow",
                "session/searchStream", "session/delete", "models/catalog", "", null}) {
            no(BridgeProtocol.allowedUnary(endpoint));
        }
        for (String endpoint : new String[] {"workspace/follow", "sessionStatus/follow", "session/control",
                "session/searchStream"}) {
            yes(BridgeProtocol.allowedStream(endpoint));
        }
        for (String endpoint : new String[] {"$events", "$events/result", "session/list", "workspace/pin", null}) {
            no(BridgeProtocol.allowedStream(endpoint));
        }
        yes(!BridgeProtocol.PAGE_TYPES.contains("$events"));
        yes(!BridgeProtocol.JAVA_TYPES.contains("$events"));
        yes(BridgeProtocol.validId("abc_1.2:3-4"));
        no(BridgeProtocol.validId(""));
        no(BridgeProtocol.validId("a/b"));
        no(BridgeProtocol.validId("a b"));
        no(BridgeProtocol.validId("a\tb"));
        no(BridgeProtocol.validId(repeat('a', 129)));
        yes(BridgeProtocol.validId(repeat('a', 128)));

        ServerAddress server = ServerAddress.parse("https://Host.Example:8443/prefix/");
        yes(BridgeProtocol.isServerUrl(server, "https://host.example:8443/prefix/some/page?token=x#frag"));
        yes(BridgeProtocol.isServerUrl(server, "https://host.example:8443/"));
        no(BridgeProtocol.isServerUrl(server, "http://host.example:8443/"));
        no(BridgeProtocol.isServerUrl(server, "https://host.example/"));
        no(BridgeProtocol.isServerUrl(server, "https://other.example:8443/"));
        no(BridgeProtocol.isServerUrl(server, "https://user@host.example:8443/"));
        no(BridgeProtocol.isServerUrl(server, "file:///tmp/x"));
        no(BridgeProtocol.isServerUrl(server, "not a url"));
        no(BridgeProtocol.isServerUrl(server, null));
        ServerAddress plain = ServerAddress.parse("http://local.test/");
        yes(BridgeProtocol.isServerUrl(plain, "http://local.test/a"));
        yes(BridgeProtocol.isServerUrl(plain, "https://local.test/secure"));
        no(BridgeProtocol.isServerUrl(plain, "https://local.test:444/secure"));
        ServerAddress local = ServerAddress.parse("http://local.test:3000/");
        yes(BridgeProtocol.isServerUrl(local, "http://local.test:3000/a"));
        yes(BridgeProtocol.isServerUrl(local, "http://local.test:3000/b"));
        no(BridgeProtocol.isServerUrl(local, "https://local.test/secure"));
        equal("https://host.example:8443", BridgeProtocol.originOf("https://host.example:8443/prefix/page?x=1#y"));
        equal("https://host.example", BridgeProtocol.originOf("https://host.example/page"));
        equal("http://host.example:8080", BridgeProtocol.originOf("http://host.example:8080/page"));
        equal(null, BridgeProtocol.originOf("file:///x"));
        equal(null, BridgeProtocol.originOf("https://user@host.example/"));
        equal("https://[::1]:8443", BridgeProtocol.originOf("https://[::1]:8443/x"));
    }

    private static void envelopesAndTypedMessages() throws Exception {
        BridgeProtocol.Ready ready = BridgeProtocol.ready(parse(page("ready",
                map("signedIn", true, "dshVersion", "0.4.0", "bootRev", "r1",
                        "bootBatches", new ArrayList<Object>(Arrays.asList("plugins/a.js?rev=1", "plugins/b.js?rev=2"))))));
        yes(ready.signedIn);
        equal("0.4.0", ready.dshVersion);
        equal("r1", ready.bootRev);
        equal(2, ready.bootBatches.size());
        equal("plugins/a.js?rev=1", ready.bootBatches.get(0));

        BridgeProtocol.Ready minimal = BridgeProtocol.ready(parse(page("ready", map("signedIn", false))));
        no(minimal.signedIn);
        equal("", minimal.dshVersion);
        equal("", minimal.bootRev);
        equal(0, minimal.bootBatches.size());

        BridgeProtocol.SyncState sync = BridgeProtocol.syncState(parse(page("sync.state",
                map("state", "offline", "code", 0))));
        equal("offline", sync.state);
        equal(0L, sync.code);

        BridgeProtocol.AssetChunk chunk = BridgeProtocol.assetChunk(parse(page("asset.chunk",
                map("url", "plugins/a.js?rev=1", "seq", 2, "last", true, "length", 5, "text", "hello"))));
        equal("plugins/a.js?rev=1", chunk.url);
        equal(2, chunk.seq);
        yes(chunk.last);
        equal(5, chunk.length);
        equal("hello", chunk.text);

        BridgeProtocol.NavResult nav = BridgeProtocol.navResult(parse(page("nav.result",
                map("ok", true, "method", "expand-click", "sessionId", "s-1"))));
        yes(nav.ok);
        equal("expand-click", nav.method);
        equal("s-1", nav.sessionId);

        BridgeProtocol.InsertResult insert = BridgeProtocol.insertResult(parse(page("insert.result",
                map("ok", true, "method", "beforeinput"))));
        yes(insert.ok);
        equal("beforeinput", insert.method);

        BridgeProtocol.SearchResults search = BridgeProtocol.searchResults(parse(page("search.results",
                map("done", false, "items", new ArrayList<Object>(Arrays.asList(
                        map("sessionId", "s-1", "title", "T", "snippet", "S")))))));
        no(search.done);
        equal(1, search.items.size());
        equal("s-1", search.items.get(0).sessionId);
        equal("T", search.items.get(0).title);
        equal("S", search.items.get(0).snippet);

        BridgeProtocol.Progress progress = BridgeProtocol.progress(parse(page("progress",
                map("loadedBytes", 1234, "resources", 7))));
        equal(1234L, progress.loadedBytes);
        equal(7L, progress.resources);

        BridgeProtocol.Log log = BridgeProtocol.log(parse(page("log", map("code", "search.stream"))));
        equal("search.stream", log.code);

        // Envelope checks: wrong server, wrong generation, version, id, unknown type and malformed JSON.
        String valid = page("pong", map());
        parse(valid);
        rejects(pageFor(5, 4, 1, "pong", map()), "GEN_MISMATCH");
        rejects(pageFor(6, 3, 1, "pong", map()), "SID_MISMATCH");
        rejects(pageFor(5, 3, 1, "$events", map()), "UNKNOWN_TYPE");
        rejects(pageFor(5, 3, 1, "rpc", map("endpoint", "session/list")), "UNKNOWN_TYPE");
        rejects("{\"v\":1,\"sid\":5,\"gen\":3,\"id\":1,\"t\":\"pong\"} trailing", "BAD_JSON");
        rejects("{\"v\":2,\"sid\":5,\"gen\":3,\"id\":1,\"t\":\"pong\"}", "BAD_VERSION");
        rejects("{\"v\":1,\"sid\":5,\"gen\":3,\"id\":-1,\"t\":\"pong\"}", "BAD_ID");
        rejects("{\"v\":1,\"sid\":5,\"gen\":3,\"id\":1}", "BAD_TYPE");
        rejects("[]", "NOT_OBJECT");
        rejects("{\"v\":1,\"sid\":6,\"gen\":3,\"id\":1,\"t\":\"pong\"}", "SID_MISMATCH");
        rejects(pageFor(5, 3, 1, "pong", map()) + " x", "BAD_JSON");
        // Message size cap and the depth cap.
        String big = page("log", map("code", "x"));
        boolean threw = false;
        try {
            BridgeProtocol.parsePageMessage(big, 5, 3, 10);
        } catch (BridgeProtocol.ProtocolException expected) {
            threw = true;
            equal("TOO_LARGE", expected.reason);
        }
        yes(threw);
        threw = false;
        try {
            BridgeProtocol.parsePageMessage("{\"v\":1,\"sid\":5,\"gen\":3,\"id\":1,\"t\":\"pong\",\"x\":"
                    + repeatNested(40) + "}", 5, 3);
        } catch (BridgeProtocol.ProtocolException expected) {
            threw = true;
        }
        yes(threw);
        // Fields never expose envelope keys as page fields.
        BridgeProtocol.Message message = parse(page("content", map("ready", true)));
        equal("content", message.type);
        equal(5L, message.sid);
        equal(3L, message.gen);
        equal(Boolean.TRUE, message.get("ready"));
        equal(null, message.get("sid"));
    }

    private static void capsAndValidation() throws Exception {
        rejectsPage("ready", map("signedIn", "yes"), "BAD_FIELD");
        rejectsPage("ready", map("signedIn", true, "bootRev", repeat('r', 129)), "BAD_FIELD");
        rejectsPage("ready", map("signedIn", true, "bootBatches",
                new ArrayList<Object>(Collections.nCopies(257, "x"))), "TOO_MANY");
        rejectsPage("content", map("ready", 1), "BAD_FIELD");
        rejectsPage("sync.state", map("state", "weird", "code", 0), "BAD_FIELD");
        rejectsPage("sync.state", map("state", "live", "code", -1), "BAD_FIELD");
        rejectsPage("sync.state", map("state", "live", "code", 1.5), "BAD_FIELD");

        List<Object> tooMany = new ArrayList<>();
        for (int i = 0; i < 5001; i++) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", "s" + i);
            tooMany.add(item);
        }
        rejectsPage("sessions", map("mode", "full", "items", tooMany), "TOO_MANY");
        rejectsPage("sessions", map("mode", "other", "items", new ArrayList<>()), "BAD_FIELD");
        rejectsPage("sessions", map("mode", "full", "items", new ArrayList<Object>(Arrays.asList(
                map("id", "bad id")))), "BAD_ID");
        rejectsPage("sessions", map("mode", "full", "items", new ArrayList<Object>(Arrays.asList(
                map("id", "s1", "title", repeat('t', 513))))), "BAD_FIELD");
        rejectsPage("sessions", map("mode", "full", "items", new ArrayList<Object>(Arrays.asList(
                map("id", "s1", "updatedAt", -1)))), "BAD_FIELD");
        rejectsPage("sessions", map("mode", "full", "items", new ArrayList<Object>(Arrays.asList(
                map("id", "s1", "running", "true")))), "BAD_FIELD");
        rejectsPage("sessions.delta", map("items", new ArrayList<>(), "removed", new ArrayList<Object>(
                Arrays.asList("bad/id"))), "BAD_ID");

        rejectsPage("workspaces", map("mode", "baseline", "items", new ArrayList<Object>(Arrays.asList(
                map("id", "w1", "title", repeat('t', 513)))), "pinned", new ArrayList<>(), "archived",
                new ArrayList<>()), "BAD_FIELD");
        rejectsPage("workspaces", map("mode", "baseline", "items", new ArrayList<>(), "pinned",
                new ArrayList<Object>(Collections.nCopies(5001, "s"))), "TOO_MANY");
        rejectsPage("workspaces", map("mode", "other", "items", new ArrayList<>()), "BAD_FIELD");
        rejectsPage("workspaces.delta", map("op", "upsert", "item", map("id", "bad id")), "BAD_ID");
        rejectsPage("workspaces.delta", map("op", "remove"), "BAD_ID");
        rejectsPage("workspaces.delta", map("op", "order", "ids", new ArrayList<Object>(Arrays.asList("bad id"))),
                "BAD_ID");
        rejectsPage("workspaces.delta", map("op", "unknown"), "BAD_FIELD");

        rejectsPage("status", map("mode", "baseline", "items", new ArrayList<Object>(Arrays.asList(
                map("id", "s1", "completedTurn", -1, "readTurn", 0, "failed", false, "manualUnread", false)))),
                "BAD_FIELD");
        rejectsPage("status", map("mode", "changed", "items", new ArrayList<Object>(Arrays.asList(
                map("id", "s1", "completedTurn", 0, "readTurn", 0, "failed", "no", "manualUnread", false)))),
                "BAD_FIELD");
        rejectsPage("status", map("mode", "other", "items", new ArrayList<>()), "BAD_FIELD");
        rejectsPage("state", map("sessionId", "bad id", "running", true, "pendingInput", new ArrayList<>()),
                "BAD_ID");
        rejectsPage("state", map("sessionId", "s1", "running", true, "pendingInput", new ArrayList<Object>(
                Arrays.asList("approval", "question", "other", "other"))), "TOO_MANY");
        rejectsPage("state", map("sessionId", "s1", "running", true, "pendingInput", new ArrayList<Object>(
                Arrays.asList("weird"))), "BAD_FIELD");
        parse(page("state", map("sessionId", "s1", "running", false, "pendingInput", new ArrayList<>())));

        rejectsPage("rpc.err", map("code", "bad code with space", "status", 401), "BAD_FIELD");
        rejectsPage("nav.result", map("ok", true, "method", "other"), "BAD_FIELD");
        rejectsPage("nav.result", map("ok", "true", "method", "click"), "BAD_FIELD");
        rejectsPage("current", map("sessionId", "bad/id"), "BAD_ID");
        rejectsPage("search.results", map("done", true, "items", new ArrayList<Object>(Collections.nCopies(201,
                map("sessionId", "s1")))), "TOO_MANY");
        rejectsPage("search.results", map("done", true, "items", new ArrayList<Object>(Arrays.asList(
                map("sessionId", "bad id")))), "BAD_ID");
        rejectsPage("insert.result", map("ok", true, "method", "other"), "BAD_FIELD");
        rejectsPage("log", map("code", "bad code"), "BAD_FIELD");
        rejectsPage("progress", map("loadedBytes", -1, "resources", 0), "BAD_FIELD");

        // Asset chunks are limited to 512 KiB of UTF-8 and the declared length must match.
        rejectsPage("asset.chunk", map("url", "plugins/a.js", "seq", 0, "last", true,
                "length", 4, "text", "htt"), "BAD_FIELD");
        rejectsPage("asset.chunk", map("url", "plugins/a.js", "seq", 0, "last", true,
                "length", BridgeProtocol.MAX_HARVEST_BYTES + 1, "text", "x"), "BAD_FIELD");
        rejectsPage("asset.chunk", map("url", "", "seq", 0, "last", true, "length", 0, "text", ""), "BAD_FIELD");
        parse(page("asset.chunk", map("url", "plugins/a.js", "seq", 0, "last", true, "length", 0, "text", "")));
        String half = repeat('\u00e9', 262144); // 524,288 UTF-8 bytes
        Map<String, Object> exact = new LinkedHashMap<>();
        exact.put("url", "plugins/a.js");
        exact.put("seq", 0);
        exact.put("last", true);
        exact.put("length", Json.utf8Length(half));
        exact.put("text", half);
        parse(page("asset.chunk", exact));
        Map<String, Object> tooBig = new LinkedHashMap<>(exact);
        tooBig.put("text", half + "x");
        tooBig.put("length", Json.utf8Length(half) + 1);
        rejectsPage("asset.chunk", tooBig, "BAD_FIELD");
    }

    private static void builders() throws Exception {
        Map<?, ?> hello = Json.map(Json.parse(BridgeProtocol.hello(7, 2, 0, true, false)));
        equal(1L, hello.get("v"));
        equal(7L, hello.get("sid"));
        equal(2L, hello.get("gen"));
        equal(0L, hello.get("id"));
        equal("hello", hello.get("t"));
        equal(Boolean.TRUE, hello.get("streams"));
        equal(Boolean.FALSE, hello.get("tapFetch"));

        Map<?, ?> start = Json.map(Json.parse(BridgeProtocol.syncStart(7, 2, 5, true)));
        equal("sync.start", start.get("t"));
        equal(Boolean.TRUE, start.get("full"));
        equal("sync.stop", Json.map(Json.parse(BridgeProtocol.syncStop(7, 2, 6))).get("t"));

        List<String> hot = Arrays.asList("s1", "s1", "bad id", "s2", "s3", "s4", "s5", "s6", "s7", "s8", "s9");
        Map<?, ?> poll = Json.map(Json.parse(BridgeProtocol.statePoll(7, 2, 7, hot)));
        List<?> polled = Json.list(poll.get("ids"));
        equal(8, polled.size());
        equal("s1", polled.get(0));
        equal("s8", polled.get(7));

        Map<?, ?> rpc = Json.map(Json.parse(BridgeProtocol.rpc(7, 2, 8, "session/state",
                map("request", map("sessionId", "s1")))));
        equal("rpc", rpc.get("t"));
        equal("session/state", rpc.get("endpoint"));
        equal("s1", Json.map(Json.map(rpc.get("args")).get("request")).get("sessionId"));
        boolean threw = false;
        try {
            BridgeProtocol.rpc(7, 2, 8, "$events", null);
        } catch (IllegalArgumentException forbidden) {
            threw = true;
        }
        yes(threw);
        threw = false;
        try {
            BridgeProtocol.build(7, 2, 8, "hello", map("sid", 7));
        } catch (IllegalArgumentException reserved) {
            threw = true;
        }
        yes(threw);
        threw = false;
        try {
            BridgeProtocol.build(7, 2, 8, "sync.state", null);
        } catch (IllegalArgumentException wrongWay) {
            threw = true;
        }
        yes(threw);
        threw = false;
        try {
            BridgeProtocol.navOpen(7, 2, 9, "bad/id");
        } catch (IllegalArgumentException badId) {
            threw = true;
        }
        yes(threw);
        equal("s1", Json.map(Json.parse(BridgeProtocol.navOpen(7, 2, 9, "s1"))).get("sessionId"));
        equal("w1", Json.map(Json.parse(BridgeProtocol.navNew(7, 2, 10, "w1"))).get("workspaceId"));
        equal("", Json.map(Json.parse(BridgeProtocol.navNew(7, 2, 10, ""))).get("workspaceId"));
        equal("abc", Json.map(Json.parse(BridgeProtocol.search(7, 2, 11, "abc"))).get("query"));
        threw = false;
        try {
            BridgeProtocol.search(7, 2, 11, repeat('q', 513));
        } catch (IllegalArgumentException tooLong) {
            threw = true;
        }
        yes(threw);
        equal("سلام", Json.map(Json.parse(BridgeProtocol.composerInsert(7, 2, 12, "سلام"))).get("text"));
        threw = false;
        try {
            BridgeProtocol.composerInsert(7, 2, 12, repeat('x', BridgeProtocol.MAX_COMPOSER_CHARS + 1));
        } catch (IllegalArgumentException tooLong) {
            threw = true;
        }
        yes(threw);
        List<String> urls = new ArrayList<>();
        urls.add("plugins/a.js?rev=1");
        urls.add("plugins/a.js?rev=1");
        urls.add("plugins/b.js?rev=2");
        urls.add("bad\nurl");
        Map<?, ?> harvest = Json.map(Json.parse(BridgeProtocol.assetHarvest(7, 2, 13, urls)));
        List<?> harvested = Json.list(harvest.get("urls"));
        equal(2, harvested.size());
        equal("plugins/a.js?rev=1", harvested.get(0));
        equal("plugins/b.js?rev=2", harvested.get(1));
        equal("ping", Json.map(Json.parse(BridgeProtocol.ping(7, 2, 14))).get("t"));
    }

    private static void syncPolicy() {
        equal(1000L, SessionSync.reconnectDelayMs(0));
        equal(2000L, SessionSync.reconnectDelayMs(1));
        equal(5000L, SessionSync.reconnectDelayMs(2));
        equal(15000L, SessionSync.reconnectDelayMs(3));
        equal(30000L, SessionSync.reconnectDelayMs(4));
        equal(30000L, SessionSync.reconnectDelayMs(99));
        equal(1000L, SessionSync.reconnectDelayMs(-1));
        long now = 1_000_000_000_000L;
        yes(SessionSync.shouldFetchSessionList(true, false, now, now));
        yes(SessionSync.shouldFetchSessionList(false, true, now, now));
        yes(SessionSync.shouldFetchSessionList(false, false, 0, now));
        no(SessionSync.shouldFetchSessionList(false, false, now - 1000, now));
        yes(SessionSync.shouldFetchSessionList(false, false, now - SessionSync.SESSION_LIST_MAX_AGE_MS, now));
        no(SessionSync.shouldFetchSessionList(false, false, now - SessionSync.SESSION_LIST_MAX_AGE_MS + 1, now));

        equal(SessionSync.SEARCH_STREAM, SessionSync.searchModeAfterUnary404());
        equal(SessionSync.SEARCH_UNARY, SessionSync.searchModeAfterUnarySuccess());
        equal(SessionSync.SEARCH_STREAM, SessionSync.nextSearchMode(SessionSync.SEARCH_STREAM,
                "0.4.0", "r1", "0.4.0", "r1"));
        equal(SessionSync.SEARCH_UNKNOWN, SessionSync.nextSearchMode(SessionSync.SEARCH_STREAM,
                "0.4.0", "r1", "0.4.1", "r1"));
        equal(SessionSync.SEARCH_UNKNOWN, SessionSync.nextSearchMode(SessionSync.SEARCH_UNARY,
                "0.4.0", "r1", "0.4.0", "r2"));
        equal(SessionSync.SEARCH_UNKNOWN, SessionSync.nextSearchMode(SessionSync.SEARCH_UNKNOWN, "", "", "", ""));
        yes(SessionSync.isUnauthorized(401));
        no(SessionSync.isUnauthorized(403));
        yes(SessionSync.isNotFound(404));
        no(SessionSync.isNotFound(401));

        List<String> hot = SessionSync.hotSet("cur",
                Arrays.asList("r1", "r2", "bad id", "cur", "r3", "r4", "r5", "r6", "r7"),
                Arrays.asList("c1", "r1", "c2"), 8);
        equal(8, hot.size());
        equal("cur", hot.get(0));
        equal("r1", hot.get(1));
        equal("r2", hot.get(2));
        equal("r3", hot.get(3));
        equal("r4", hot.get(4));
        equal("r5", hot.get(5));
        equal("r6", hot.get(6));
        equal("r7", hot.get(7));
        equal(0, SessionSync.hotSet(null, null, null, 8).size());
        equal(SessionSync.HOT_POLL_MS, SessionSync.pollIntervalMs(true));
        equal(0L, SessionSync.pollIntervalMs(false));

        SessionSync.State state = new SessionSync.State(3);
        equal("connecting", state.state);
        state.setState("live", 0, now);
        yes(state.isLive());
        equal("", state.freshness(now, TimeZone.getTimeZone("UTC")));
        state.markListFetched(now);
        equal(now, state.lastFetchAt);
        state.onUnauthorized(401, now + 1);
        yes(state.isUnauthorized());
        equal("Sign in again", state.freshness(now + 1, TimeZone.getTimeZone("UTC")));
        state.setState("connecting", 0, now + 2);
        equal("Updated 14:02", SessionSync.freshnessLabel("connecting", 1798552920000L, 1798554720000L,
                TimeZone.getTimeZone("UTC")));
        equal(1000L, state.nextReconnectMs());
        equal(2000L, state.nextReconnectMs());
        state.resetReconnect();
        equal(1000L, state.nextReconnectMs());
        state.updateBoot("0.4.0", "rev1", now);
        state.searchMode = SessionSync.SEARCH_STREAM;
        state.updateBoot("0.4.0", "rev2", now);
        equal(SessionSync.SEARCH_UNKNOWN, state.searchMode);
        equal("rev2", state.bootRev);
        state.onSearchResult(true, false);
        equal(SessionSync.SEARCH_UNARY, state.searchMode);
        state.onSearchResult(false, true);
        equal(SessionSync.SEARCH_STREAM, state.searchMode);
    }

    private static void navigationTracker() {
        String selector = SessionNav.sessionRowSelector("s-1");
        yes(selector.contains("data-row-key=\"session:s-1\""));
        equal("{\"sessionId\":\"s-1\"}", SessionNav.storagePayload("s-1"));
        boolean threw = false;
        try {
            SessionNav.sessionRowSelector("bad/id");
        } catch (IllegalArgumentException invalid) {
            threw = true;
        }
        yes(threw);
        yes(SessionNav.validMethod("click"));
        yes(SessionNav.validMethod("expand-click"));
        yes(SessionNav.validMethod("reload"));
        no(SessionNav.validMethod("other"));

        SessionNav.Tracker tracker = new SessionNav.Tracker(5);
        no(tracker.hasPending());
        no(tracker.open("bad/id", 100));
        yes(tracker.open("s1", 100));
        yes(tracker.hasPending());
        equal("open", tracker.pendingKind());
        equal("s1", tracker.pendingTargetSessionId());
        no(tracker.onResult(true, "other", 110));
        yes(tracker.onResult(true, "reload", 110));
        yes(tracker.resultSeen());
        yes(tracker.resultOk());
        equal("reload", tracker.resultMethod());
        yes(tracker.reloading());
        no(tracker.timedOut(100 + SessionNav.RESULT_TIMEOUT_MS + 1));
        yes(tracker.onCurrent("s1", 120));
        no(tracker.hasPending());
        equal("s1", tracker.currentSessionId());
        equal("s1", tracker.lastShownSessionId());
        no(tracker.onCurrent("bad/id", 130));
        no(tracker.onCurrent("", 130));

        yes(tracker.create("w1", 200));
        equal("new", tracker.pendingKind());
        equal("w1", tracker.pendingWorkspaceId());
        yes(tracker.onResult(false, "click", 210));
        no(tracker.hasPending());

        yes(tracker.open("s2", 300));
        no(tracker.timedOut(310));
        yes(tracker.timedOut(300 + SessionNav.RESULT_TIMEOUT_MS));
        no(tracker.hasPending());
        yes(tracker.open("s3", 400));
        tracker.clear();
        no(tracker.hasPending());
    }

    // ---------------------------------------------------------------------------------------------

    private static BridgeProtocol.Message parse(String text) throws Exception {
        return BridgeProtocol.parsePageMessage(text, 5, 3);
    }

    private static void rejects(String text, String expectedReason) {
        boolean threw = false;
        try {
            BridgeProtocol.parsePageMessage(text, 5, 3);
        } catch (BridgeProtocol.ProtocolException expected) {
            threw = true;
            equal(expectedReason, expected.reason);
        }
        yes(threw);
    }

    private static void rejectsPage(String type, Map<String, Object> fields, String expectedReason) {
        boolean threw = false;
        try {
            BridgeProtocol.parsePageMessage(page(type, fields), 5, 3);
        } catch (BridgeProtocol.ProtocolException expected) {
            threw = true;
            if (expectedReason != null) equal(expectedReason, expected.reason);
        }
        yes(threw);
    }

    private static String page(String type, Map<String, Object> fields) {
        return pageFor(5, 3, 1, type, fields);
    }

    private static String pageFor(long sid, long gen, long id, String type, Map<String, Object> fields) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("v", 1);
        envelope.put("sid", sid);
        envelope.put("gen", gen);
        envelope.put("id", id);
        envelope.put("t", type);
        if (fields != null) envelope.putAll(fields);
        return Json.write(envelope);
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
        return out;
    }

    private static String repeat(char c, int count) {
        StringBuilder out = new StringBuilder(count);
        for (int i = 0; i < count; i++) out.append(c);
        return out.toString();
    }

    private static String repeatNested(int depth) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < depth; i++) out.append('[');
        for (int i = 0; i < depth; i++) out.append(']');
        return out.toString();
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

    private static void equal(int expected, int actual) {
        checks++;
        if (expected != actual) throw new AssertionError("expected " + expected + " but was " + actual);
    }
}
