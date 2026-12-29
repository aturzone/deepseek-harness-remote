// In-page bridge for DSH Remote 0.0.3. Injected only on the DSH server origin by PageBridge.
// One closure, no enumerable globals, no credentials in messages or logs. It exposes the
// WebMessage channel protocol of docs/plans/VNEXT-PLAN.md B.6 to the native host.
(function () {
  'use strict';

  var guardKey;
  try {
    guardKey = Symbol.for('dshr.bridge');
  } catch (missingSymbol) {
    guardKey = '__dshr_bridge_guard__';
  }
  if (window[guardKey]) return;
  try {
    Object.defineProperty(window, guardKey, { value: true, enumerable: false, configurable: false, writable: false });
  } catch (defineFailed) {
    try { window[guardKey] = true; } catch (assignFailed) { return; }
  }

  var PAGE_VERSION = 1;
  var MAX_MESSAGE_BYTES = 1024 * 1024;
  var MAX_OUTGOING_BYTES = 900 * 1024;
  var MAX_TITLE = 512;
  var MAX_PATH = 2048;
  var MAX_SNIPPET = 2048;
  var MAX_URL = 2048;
  var MAX_SESSIONS = 5000;
  var MAX_BOOT_BATCHES = 256;
  var MAX_HARVEST_BYTES = 512 * 1024;
  var MAX_HARVEST_CHARS = 131072;
  var MAX_HOT = 8;
  var HOT_POLL_MS = 20000;
  var PING_TIMEOUT_MS = 12000;
  var RECONNECT_MS = [1000, 2000, 5000, 15000, 30000];
  var SESSION_LIST_AGE_MS = 24 * 60 * 60 * 1000;
  var STORAGE_KEY = 'dsh.sessions.current';
  var ID_RE = /^[A-Za-z0-9_.:-]{1,128}$/;
  var CODE_RE = /^[A-Za-z0-9_.:-]{1,64}$/;

  var UNARY = {
    'session/list': true,
    'session/state': true,
    'session/create': true,
    'session/search': true,
    'session/rename': true,
    'session/cancel': true,
    'workspace/pinSession': true,
    'workspace/unpinSession': true,
    'workspace/archiveSession': true,
    'workspace/unarchiveSession': true,
    'sessionStatus/mark': true
  };
  var STREAMS = {
    'workspace/follow': true,
    'sessionStatus/follow': true,
    'session/control': true,
    'session/searchStream': true
  };
  var PENDING_TOKENS = { approval: true, question: true, other: true };

  var origFetch = (typeof window.fetch === 'function') ? window.fetch.bind(window) : null;
  var port = null;
  var sid = 0;
  var gen = 0;
  var nextId = 1;
  var helloReceived = false;
  var connected = false;
  var openerActive = false;
  var lastPingAt = 0;
  var streamsEnabled = true;
  var tapFetchEnabled = true;
  var helloSignature = '';
  var contentSentGen = -1;

  var started = false;
  var unauthorized = false;
  var mux = null;
  var muxOpen = false;
  var muxStreams = {};
  var streamCounter = 0;
  var muxRetry = 0;
  var muxRetryTimer = null;
  var lastSyncState = '';
  var lastSyncCode = -1;

  var workspacesById = {};
  var sessionMeta = {};
  var knownIds = {};
  var unknownRequested = {};
  var pendingSessionList = null;
  var lastListAt = 0;
  var lastListAttempt = 0;
  var listInFlight = false;
  var fullListTimer = null;
  var sessionListEver = false;

  var rpcSeq = 0;
  var searchMode = -1;
  var lastVersion = '';
  var lastBootRev = '';
  var searchQuery = '';
  var searchStreamId = null;

  var hotInFlight = {};
  var hotDebounceTimer = null;
  var hotTimer = null;
  var recentChanged = [];

  var lastComposer = null;
  var lastCurrent = '';

  function own(object, key) {
    return Object.prototype.hasOwnProperty.call(object, key);
  }

  function validId(id) {
    return typeof id === 'string' && ID_RE.test(id);
  }

  function splitId(id) {
    return validId(id) ? id : '';
  }

  function clip(value, max) {
    if (typeof value !== 'string') return '';
    return value.length > max ? value.slice(0, max) : value;
  }

  function numberOr(value, fallback) {
    return (typeof value === 'number' && isFinite(value)) ? value : fallback;
  }

  function nonNegative(value, fallback) {
    var n = numberOr(value, fallback);
    return n < 0 ? 0 : n;
  }

  function utf8Length(text) {
    if (typeof text !== 'string') return 0;
    var total = 0;
    for (var i = 0; i < text.length; i++) {
      var c = text.charCodeAt(i);
      if (c < 0x80) total += 1;
      else if (c < 0x800) total += 2;
      else if (c >= 0xD800 && c <= 0xDBFF && i + 1 < text.length
          && text.charCodeAt(i + 1) >= 0xDC00 && text.charCodeAt(i + 1) <= 0xDFFF) {
        total += 4;
        i++;
      } else total += 3;
    }
    return total;
  }

  function baseUri() {
    try {
      if (document && document.baseURI) return document.baseURI;
    } catch (e) { /* fall through */ }
    try {
      if (window.location && window.location.href) return window.location.href;
    } catch (e2) { /* fall through */ }
    return '';
  }

  function originString() {
    try {
      if (window.location && typeof window.location.origin === 'string' && window.location.origin
          && window.location.origin !== 'null') return window.location.origin;
    } catch (e) { /* fall through */ }
    try { return new URL(baseUri()).origin; } catch (e2) { return ''; }
  }

  function resolveUrl(path) {
    try {
      return new URL(path, baseUri()).href;
    } catch (e) {
      return path;
    }
  }

  function wsUrl(path) {
    try {
      var url = new URL(path, baseUri());
      url.protocol = (url.protocol === 'https:') ? 'wss:' : 'ws:';
      return url.href;
    } catch (e) {
      return '';
    }
  }

  function sameOrigin(urlText) {
    try {
      var origin = originString();
      return !!origin && new URL(urlText, baseUri()).origin === origin;
    } catch (e) {
      return false;
    }
  }

  function sanitizeCode(code) {
    return (typeof code === 'string' && CODE_RE.test(code)) ? code : 'error';
  }

  function sendLog(code) {
    if (typeof code === 'string' && CODE_RE.test(code)) send('log', { code: code });
  }

  function send(type, fields, id) {
    if (!port || !sid || gen < 0) return false;
    var envelope = {
      v: PAGE_VERSION,
      sid: sid,
      gen: gen,
      id: (typeof id === 'number' && id >= 0) ? id : nextId++,
      t: type
    };
    if (fields) {
      for (var key in fields) {
        if (own(fields, key) && key !== 'v' && key !== 'sid' && key !== 'gen' && key !== 'id' && key !== 't') {
          envelope[key] = fields[key];
        }
      }
    }
    var text;
    try {
      text = JSON.stringify(envelope);
    } catch (e) {
      return false;
    }
    if (utf8Length(text) > MAX_OUTGOING_BYTES) return false;
    try {
      port.postMessage(text);
      return true;
    } catch (postFailed) {
      portFailed();
      return false;
    }
  }

  function portFailed() {
    openerActive = false;
    connected = false;
    var old = port;
    port = null;
    if (old) {
      try { old.close(); } catch (e) { /* already closed */ }
    }
    closeMux();
  }

  function startPingWatchdog() {
    try {
      setInterval(function () {
        if (port && openerActive && Date.now() - lastPingAt > PING_TIMEOUT_MS) {
          openerActive = false;
        }
      }, 1000);
    } catch (e) { /* timers unavailable */ }
  }
  startPingWatchdog();

  // ---------------------------------------------------------------------------------------------
  // Channel handshake

  function onWindowMessage(event) {
    if (!event || typeof event.data !== 'string' || event.data.indexOf('dshr:') !== 0) return;
    var origin = originString();
    if (event.origin && origin && event.origin !== origin) return;
    var nonce = event.data.slice(5);
    if (!/^[0-9a-f]{32}$/.test(nonce)) return;
    var incoming = event.ports && event.ports[0];
    if (!incoming || typeof incoming.postMessage !== 'function') return;
    if (port && port !== incoming) {
      try { port.close(); } catch (e) { /* old port */ }
    }
    port = incoming;
    helloReceived = false;
    connected = false;
    openerActive = false;
    sid = 0;
    gen = 0;
    try {
      port.onmessage = function (message) { onPortMessage(message && message.data); };
      port.onmessageerror = function () { portFailed(); };
    } catch (e) {
      portFailed();
    }
  }
  if (window.addEventListener) window.addEventListener('message', onWindowMessage, false);

  function onPortMessage(raw) {
    if (typeof raw !== 'string' || utf8Length(raw) > MAX_MESSAGE_BYTES) return;
    var message;
    try {
      message = JSON.parse(raw);
    } catch (e) {
      return;
    }
    if (!message || typeof message !== 'object' || message.v !== PAGE_VERSION || typeof message.t !== 'string') return;
    switch (message.t) {
      case 'hello':
        onHello(message);
        break;
      case 'sync.start':
        onSyncStart(message);
        break;
      case 'sync.stop':
        onSyncStop();
        break;
      case 'state.poll':
        onStatePoll(message);
        break;
      case 'rpc':
        onRpc(message);
        break;
      case 'nav.open':
        onNavOpen(message);
        break;
      case 'nav.new':
        onNavNew(message);
        break;
      case 'search':
        onSearch(message);
        break;
      case 'composer.insert':
        onComposerInsert(message);
        break;
      case 'asset.harvest':
        onAssetHarvest(message);
        break;
      case 'ping':
        lastPingAt = Date.now();
        openerActive = true;
        send('pong', {});
        break;
      default:
        break;
    }
  }

  function onHello(message) {
    var nextSid = numberOr(message.sid, 0);
    var nextGen = numberOr(message.gen, -1);
    if (nextSid <= 0 || nextGen < 0) return;
    sid = nextSid;
    gen = nextGen;
    streamsEnabled = message.streams !== false;
    if (own(message, 'tapFetch')) tapFetchEnabled = message.tapFetch !== false;
    helloReceived = true;
    connected = true;
    openerActive = true;
    lastPingAt = Date.now();
    var signature = sid + ':' + gen;
    if (signature === helloSignature && message.t === 'hello') {
      // Repeated hello on the same channel is harmless; still refresh ready.
    }
    helloSignature = signature;
    var boot = detectBoot();
    send('ready', {
      signedIn: boot.signedIn,
      dshVersion: boot.dshVersion,
      bootRev: boot.bootRev,
      bootBatches: boot.bootBatches
    });
    if (pendingSessionList !== null) {
      var pending = pendingSessionList;
      pendingSessionList = null;
      applySessionList(pending);
    }
    var stored = readCurrentSession();
    if (stored) postCurrent(stored);
    watchContent();
    sendProgress();
  }

  function detectBoot() {
    var boot = null;
    try { boot = window.__DSH_BOOT__; } catch (e) { boot = null; }
    var signedIn = !!(boot && typeof boot === 'object');
    try {
      if (signedIn && document.querySelector && document.querySelector('input[type="password"]')) signedIn = false;
    } catch (e) { /* selector unavailable */ }
    var version = '';
    var rev = '';
    var batches = [];
    if (boot && typeof boot === 'object') {
      if (boot.release && typeof boot.release.version === 'string') version = clip(boot.release.version, 64);
      if (typeof boot.rev === 'string') rev = clip(boot.rev, 128);
      if (Array.isArray(boot.batches)) {
        for (var i = 0; i < boot.batches.length && batches.length < MAX_BOOT_BATCHES; i++) {
          var batch = boot.batches[i];
          if (batch && typeof batch.url === 'string' && batch.url) {
            batches.push(clip(batch.url, MAX_URL));
          }
        }
      }
    }
    if (!version) {
      try {
        var meta = document.querySelector && document.querySelector('meta[name="dsh-version"]');
        if (meta && meta.getAttribute) version = clip(meta.getAttribute('content') || '', 64);
      } catch (e) { /* ignore */ }
    }
    if (version !== lastVersion || rev !== lastBootRev) searchMode = -1;
    lastVersion = version;
    lastBootRev = rev;
    return { signedIn: signedIn, dshVersion: version, bootRev: rev, bootBatches: batches };
  }

  // ---------------------------------------------------------------------------------------------
  // Sync and WebSocket mux

  function setSyncState(state, code) {
    if (state === lastSyncState && code === lastSyncCode) return;
    lastSyncState = state;
    lastSyncCode = code;
    send('sync.state', { state: state, code: Math.max(0, Math.round(numberOr(code, 0))) });
  }

  function onSyncStart(message) {
    if (!helloReceived) return;
    started = true;
    unauthorized = false;
    muxRetry = 0;
    lastSyncState = '';
    lastSyncCode = -1;
    var full = message.full === true;
    ensureMux();
    if (full) requestFullSessionList();
    else maybeRefreshStaleList();
    updateHotTimer();
  }

  function maybeRefreshStaleList() {
    if (unauthorized || listInFlight) return;
    if (lastListAt > 0 && Date.now() - lastListAt >= SESSION_LIST_AGE_MS) requestSessionList(true);
  }

  function onSyncStop() {
    started = false;
    searchQuery = '';
    cancelFullListTimer();
    closeMux();
    clearHotTimer();
    cancelSearchStream();
  }

  function ensureMux() {
    if (!helloReceived || unauthorized) return;
    if (!started && !searchQuery) return;
    if (mux && (mux.readyState === 0 || mux.readyState === 1)) return;
    if (muxRetryTimer) return;
    openMux();
  }

  function openMux() {
    if (unauthorized || (!started && !searchQuery)) return;
    var url = wsUrl('api/remote.mux');
    if (!url || typeof WebSocket !== 'function') {
      setSyncState('error', 0);
      return;
    }
    if (lastSyncState !== 'live') setSyncState('connecting', 0);
    var socket;
    try {
      socket = new WebSocket(url);
    } catch (e) {
      scheduleMuxReconnect();
      return;
    }
    mux = socket;
    muxOpen = false;
    muxStreams = {};
    try {
      socket.onopen = function () {
        if (socket !== mux) return;
        muxOpen = true;
        muxRetry = 0;
        setSyncState('live', 0);
        openCoreStreams();
        maybeRefreshStaleList();
        if (searchQuery && searchMode === 1) openSearchStream(searchQuery);
      };
      socket.onmessage = function (event) {
        if (socket !== mux) return;
        onMuxFrame(event && event.data);
      };
      socket.onerror = function () {
        if (socket !== mux) return;
        // onclose follows and owns reconnection.
      };
      socket.onclose = function () {
        if (socket !== mux) return;
        onMuxClosed();
      };
    } catch (e) {
      scheduleMuxReconnect();
    }
  }

  function onMuxClosed() {
    muxOpen = false;
    mux = null;
    muxStreams = {};
    searchStreamId = null;
    if (!started && !searchQuery) return;
    if (unauthorized) return;
    setSyncState('offline', 0);
    scheduleMuxReconnect();
  }

  function scheduleMuxReconnect() {
    if (muxRetryTimer) return;
    if (!started && !searchQuery) return;
    if (unauthorized) return;
    var index = Math.min(muxRetry, RECONNECT_MS.length - 1);
    var delay = RECONNECT_MS[index];
    if (muxRetry < RECONNECT_MS.length - 1) muxRetry++;
    try {
      muxRetryTimer = setTimeout(function () {
        muxRetryTimer = null;
        openMux();
      }, delay);
    } catch (e) { /* timers unavailable */ }
  }

  function closeMux() {
    if (muxRetryTimer) {
      try { clearTimeout(muxRetryTimer); } catch (e) { /* ignore */ }
      muxRetryTimer = null;
    }
    var socket = mux;
    mux = null;
    muxOpen = false;
    muxStreams = {};
    searchStreamId = null;
    if (socket) {
      try { socket.close(); } catch (e) { /* ignore */ }
    }
  }

  function socketSend(frame) {
    if (!mux || !muxOpen) return false;
    try {
      mux.send(JSON.stringify(frame));
      return true;
    } catch (e) {
      return false;
    }
  }

  function openStream(endpoint, args) {
    if (!STREAMS[endpoint] || endpoint === '$events' || endpoint.indexOf('$events') >= 0) return null;
    var streamId = 's' + (++streamCounter);
    muxStreams[streamId] = endpoint;
    socketSend({ type: 'open', streamId: streamId, endpoint: endpoint, payload: { args: args || {} } });
    return streamId;
  }

  var workspaceStreamId = null;
  var statusStreamId = null;
  var controlStreamId = null;

  function openCoreStreams() {
    workspaceStreamId = openStream('workspace/follow', {});
    statusStreamId = openStream('sessionStatus/follow', {});
    controlStreamId = openStream('session/control', {});
  }

  function onMuxFrame(raw) {
    if (typeof raw !== 'string' || !raw) return;
    var frame;
    try {
      frame = JSON.parse(raw);
    } catch (e) {
      return;
    }
    if (!frame || typeof frame !== 'object') return;
    if (frame.type === 'item') {
      var endpoint = muxStreams[frame.streamId];
      if (!endpoint) return;
      if (endpoint === 'workspace/follow') onWorkspaceValue(frame.value);
      else if (endpoint === 'sessionStatus/follow') onStatusValue(frame.value);
      else if (endpoint === 'session/control') onControlValue(frame.value);
      else if (endpoint === 'session/searchStream') onSearchStreamValue(frame.value);
      return;
    }
    if (frame.type === 'error') {
      var endpointError = muxStreams[frame.streamId];
      if (endpointError === 'session/searchStream') {
        send('search.results', { items: [], done: true });
        delete muxStreams[frame.streamId];
        searchStreamId = null;
        searchQuery = '';
        return;
      }
      sendLog('stream-error');
      if (!unauthorized && started) {
        closeMux();
        scheduleMuxReconnect();
      }
      return;
    }
    if (frame.type === 'end') {
      var endpointEnd = muxStreams[frame.streamId];
      delete muxStreams[frame.streamId];
      if (endpointEnd === 'session/searchStream') {
        send('search.results', { items: [], done: true });
        searchStreamId = null;
        searchQuery = '';
        return;
      }
      if (!unauthorized && started) {
        closeMux();
        scheduleMuxReconnect();
      }
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Workspaces, status and control streams

  function normalizeStringArray(raw, max) {
    var out = [];
    if (!Array.isArray(raw)) return out;
    var seen = {};
    for (var i = 0; i < raw.length && out.length < max; i++) {
      var id = raw[i];
      if (validId(id) && !seen[id]) {
        seen[id] = true;
        out.push(id);
      }
    }
    return out;
  }

  function mapWorkspace(item) {
    if (!item || typeof item !== 'object') return null;
    var id = splitId(item.workspaceId || item.id);
    if (!id) return null;
    return {
      id: id,
      title: clip(typeof item.title === 'string' ? item.title : '', MAX_TITLE),
      path: clip(typeof item.path === 'string' ? item.path : '', MAX_PATH),
      sessionIds: normalizeStringArray(item.sessionIds, MAX_SESSIONS),
      updatedAt: clip(typeof item.updatedAt === 'string' ? item.updatedAt : '', 64)
    };
  }

  function noteSessionId(id) {
    if (!validId(id)) return;
    if (knownIds[id]) return;
    if (!sessionListEver && tapFetchEnabled && hasBootGraph()) return;
    if (!unknownRequested[id]) {
      unknownRequested[id] = true;
      maybeRequestUnknownList();
    }
  }

  function maybeRequestUnknownList() {
    if (listInFlight || unauthorized) return;
    var now = Date.now();
    if (lastListAttempt > 0 && now - lastListAttempt < 5000) return;
    requestSessionList(true);
  }

  function onWorkspaceValue(value) {
    if (!value || typeof value !== 'object') return;
    var type = value.type;
    if (type === 'baseline' || type === 'replace') {
      var baseline = value.value && typeof value.value === 'object' ? value.value : value;
      var rawItems = Array.isArray(baseline.items) ? baseline.items : [];
      var items = [];
      var nextMap = {};
      for (var i = 0; i < rawItems.length && items.length < 1000; i++) {
        var item = mapWorkspace(rawItems[i]);
        if (!item || own(nextMap, item.id)) continue;
        items.push(item);
        nextMap[item.id] = item;
      }
      workspacesById = nextMap;
      var pinned = normalizeStringArray(
        Array.isArray(baseline.pinnedSessionIds) ? baseline.pinnedSessionIds : baseline.pinned, MAX_SESSIONS);
      var archived = normalizeStringArray(
        Array.isArray(baseline.archivedSessionIds) ? baseline.archivedSessionIds : baseline.archived, MAX_SESSIONS);
      for (var j = 0; j < items.length; j++) {
        for (var k = 0; k < items[j].sessionIds.length; k++) noteSessionId(items[j].sessionIds[k]);
      }
      send('workspaces', {
        mode: type === 'replace' ? 'replace' : 'baseline',
        items: items,
        pinned: pinned,
        archived: archived
      });
      scheduleHotPollSoon();
      return;
    }
    if (type === 'upsert') {
      var workspace = mapWorkspace(value.workspace || value);
      if (!workspace) return;
      workspacesById[workspace.id] = workspace;
      for (var u = 0; u < workspace.sessionIds.length; u++) noteSessionId(workspace.sessionIds[u]);
      send('workspaces.delta', { op: 'upsert', item: workspace });
      return;
    }
    if (type === 'remove') {
      var removeId = splitId(value.workspaceId || value.id);
      if (!removeId) return;
      delete workspacesById[removeId];
      send('workspaces.delta', { op: 'remove', workspaceId: removeId });
      return;
    }
    if (type === 'order') {
      var ids = normalizeStringArray(
        Array.isArray(value.workspaceIds) ? value.workspaceIds : value.ids, 1000);
      send('workspaces.delta', { op: 'order', ids: ids });
      return;
    }
    if (type === 'archived') {
      var archivedIds = normalizeStringArray(
        Array.isArray(value.archivedSessionIds) ? value.archivedSessionIds : value.ids, MAX_SESSIONS);
      send('workspaces.delta', { op: 'archived', ids: archivedIds });
      return;
    }
    if (type === 'pinned') {
      var pinnedIds = normalizeStringArray(
        Array.isArray(value.pinnedSessionIds) ? value.pinnedSessionIds : value.ids, MAX_SESSIONS);
      send('workspaces.delta', { op: 'pinned', ids: pinnedIds });
      return;
    }
  }

  function mapStatusItem(state) {
    if (!state || typeof state !== 'object') return null;
    var id = splitId(state.sessionId || state.id);
    if (!id) return null;
    return {
      id: id,
      completedTurn: nonNegative(state.completedTurn, 0),
      readTurn: nonNegative(state.readTurn, 0),
      failed: state.failed === true,
      manualUnread: state.manualUnread === true
    };
  }

  function onStatusValue(value) {
    if (!value || typeof value !== 'object') return;
    if (value.type === 'baseline') {
      var rawItems = Array.isArray(value.items) ? value.items : [];
      var mapped = [];
      for (var i = 0; i < rawItems.length && mapped.length < MAX_SESSIONS; i++) {
        var item = mapStatusItem(rawItems[i]);
        if (item) {
          mapped.push(item);
          noteSessionId(item.id);
          var meta = sessionMeta[item.id] || {};
          meta.completedTurn = item.completedTurn;
          meta.failed = item.failed;
          sessionMeta[item.id] = meta;
        }
      }
      send('status', { mode: 'baseline', items: mapped });
      scheduleHotPollSoon();
      return;
    }
    if (value.type === 'changed') {
      var state = value.state || value;
      var changed = mapStatusItem(state);
      if (!changed) return;
      noteSessionId(changed.id);
      send('status', { mode: 'changed', items: [changed] });
      recentChanged.push(changed.id);
      if (recentChanged.length > 16) recentChanged = recentChanged.slice(-16);
      scheduleHotPollSoon();
    }
  }

  function onControlValue(value) {
    if (!value || typeof value !== 'object') return;
    if (value.type === 'baseline') {
      var baseline = value.value && typeof value.value === 'object' ? value.value : value;
      var projections = baseline.projections;
      if (!projections || typeof projections !== 'object') return;
      var items = [];
      for (var id in projections) {
        if (!own(projections, id) || !validId(id)) continue;
        noteSessionId(id);
        var block = projections[id];
        if (!block || typeof block !== 'object') continue;
        var values = block.values && typeof block.values === 'object' ? block.values : {};
        var item = { id: id };
        var any = false;
        if (own(values, 'title')) {
          item.title = clip(typeof values.title === 'string' ? values.title : '', MAX_TITLE);
          item.titleAsOf = nonNegative(block.asOfSeq, 0);
          any = true;
        }
        if (own(values, 'sessionListMetadata') && values.sessionListMetadata
            && typeof values.sessionListMetadata === 'object') {
          var listMeta = values.sessionListMetadata;
          if (typeof listMeta.blank === 'boolean') {
            item.blank = listMeta.blank;
            any = true;
          }
          if (own(listMeta, 'lastPromptAt')) {
            var meta = sessionMeta[id] || {};
            if (meta.lastPromptAt !== listMeta.lastPromptAt) {
              meta.lastPromptAt = listMeta.lastPromptAt;
              sessionMeta[id] = meta;
              recentChanged.push(id);
              scheduleHotPollSoon();
            }
          }
        }
        if (any) items.push(item);
        if (items.length >= MAX_SESSIONS) break;
      }
      if (items.length > 0) send('sessions.delta', { items: items, removed: [] });
      scheduleHotPollSoon();
      return;
    }
    if (value.type === 'projection') {
      var sessionId = splitId(value.sessionId);
      if (!sessionId) return;
      noteSessionId(sessionId);
      var changes = Array.isArray(value.changes) ? value.changes : [];
      var patch = { id: sessionId };
      var changedAny = false;
      var hasMetadata = false;
      for (var c = 0; c < changes.length; c++) {
        var change = changes[c];
        if (!change || typeof change.key !== 'string') continue;
        if (change.key === 'title') {
          patch.title = clip(typeof change.val === 'string' ? change.val : '', MAX_TITLE);
          patch.titleAsOf = nonNegative(value.seq, 0);
          changedAny = true;
        } else if (change.key === 'sessionListMetadata' && change.val && typeof change.val === 'object') {
          if (typeof change.val.blank === 'boolean') {
            patch.blank = change.val.blank;
            changedAny = true;
          }
          var sessionMetaValue = sessionMeta[sessionId] || {};
          if (own(change.val, 'lastPromptAt')) {
            if (sessionMetaValue.lastPromptAt !== change.val.lastPromptAt) {
              sessionMetaValue.lastPromptAt = change.val.lastPromptAt;
              sessionMeta[sessionId] = sessionMetaValue;
              hasMetadata = true;
            }
          }
        }
      }
      if (changedAny) send('sessions.delta', { items: [patch], removed: [] });
      if (changedAny || hasMetadata) {
        recentChanged.push(sessionId);
        if (recentChanged.length > 16) recentChanged = recentChanged.slice(-16);
        scheduleHotPollSoon();
      }
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Unary calls, fetch tap and session list

  function nextRpcId() {
    rpcSeq++;
    var random = '';
    try { random = Math.random().toString(36).slice(2, 8); } catch (e) { random = '0'; }
    return 'r' + rpcSeq + '-' + Date.now().toString(36) + '-' + random;
  }

  function isAllowedUnary(endpoint) {
    return typeof endpoint === 'string' && endpoint.indexOf('$events') < 0 && own(UNARY, endpoint);
  }

  function normalizeError(error) {
    if (error && typeof error === 'object') {
      var status = numberOr(error.status, 0);
      var code = sanitizeCode(error.code);
      return { status: status < 0 ? 0 : Math.round(status), code: code };
    }
    return { status: 0, code: 'network' };
  }

  function unaryCall(endpoint, args) {
    if (!isAllowedUnary(endpoint) || !origFetch) {
      return Promise.reject({ status: 0, code: 'forbidden' });
    }
    if (unauthorized) return Promise.reject({ status: 401, code: 'unauthorized' });
    var requestId = nextRpcId();
    var body = {
      type: 'client-request',
      rpcId: requestId,
      method: endpoint,
      payload: { args: (args && typeof args === 'object') ? args : {} }
    };
    var controller = null;
    var timeout = null;
    var options = {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify(body)
    };
    try {
      if (typeof AbortController !== 'undefined') {
        controller = new AbortController();
        options.signal = controller.signal;
      }
    } catch (e) { controller = null; }
    var request;
    try {
      request = origFetch(resolveUrl('api/' + endpoint), options);
    } catch (thrown) {
      return Promise.reject({ status: 0, code: 'network' });
    }
    return new Promise(function (resolve, reject) {
      var settled = false;
      timeout = setTimeout(function () {
        if (settled) return;
        settled = true;
        try { if (controller) controller.abort(); } catch (e) { /* ignore */ }
        reject({ status: 0, code: 'timeout' });
      }, 30000);
      Promise.resolve(request).then(function (response) {
        var status = response && typeof response.status === 'number' ? response.status : 0;
        if (!response || !response.ok) {
          throw { status: status, code: status === 401 ? 'unauthorized' : ('http-' + status) };
        }
        return response.json();
      }).then(function (json) {
        if (!json || json.type !== 'server-response' || !json.result || typeof json.result !== 'object') {
          throw { status: 200, code: 'bad-response' };
        }
        if (json.result.ok !== true) {
          var remote = json.result.error && typeof json.result.error === 'object' ? json.result.error : {};
          throw { status: 200, code: sanitizeCode(remote.code) };
        }
        return json.result.value;
      }).then(function (value) {
        if (settled) return;
        settled = true;
        if (timeout) clearTimeout(timeout);
        resolve(value);
      }).catch(function (error) {
        if (settled) return;
        settled = true;
        if (timeout) clearTimeout(timeout);
        reject(normalizeError(error));
      });
    });
  }

  function handleAuthFailure(error) {
    if (error && error.status === 401) {
      unauthorized = true;
      setSyncState('unauthorized', 401);
      cancelFullListTimer();
      clearHotTimer();
      closeMux();
      return true;
    }
    return false;
  }

  function handleUnaryFailure(error) {
    if (handleAuthFailure(error)) return;
    if (error && error.status === 0) setSyncState('offline', 0);
  }

  function sessionTitleOf(item) {
    if (item && item.projections && item.projections.values
        && typeof item.projections.values.title === 'string') {
      return item.projections.values.title;
    }
    if (item && typeof item.title === 'string') return item.title;
    return '';
  }

  function reduceSession(item) {
    if (!item || typeof item !== 'object') return null;
    var id = splitId(item.sessionId || item.id);
    if (!id) return null;
    var projections = item.projections && typeof item.projections === 'object' ? item.projections : null;
    var titleAsOf = projections ? nonNegative(projections.asOfSeq, 0) : nonNegative(item.titleAsOf, 0);
    var reduced = {
      id: id,
      title: clip(sessionTitleOf(item), MAX_TITLE),
      titleAsOf: titleAsOf,
      cwd: clip(typeof item.cwd === 'string' ? item.cwd : '', MAX_PATH),
      updatedAt: nonNegative(item.updatedAt, 0),
      running: item.running === true,
      blank: item.blank === true
    };
    if (validId(item.parentSessionId)) reduced.parentId = item.parentSessionId;
    if (validId(item.parentId)) reduced.parentId = item.parentId;
    if (typeof item.origin === 'string') reduced.origin = clip(item.origin, 64);
    return reduced;
  }

  function reduceSessionList(items) {
    var out = [];
    if (!Array.isArray(items)) return out;
    var seen = {};
    for (var i = 0; i < items.length && out.length < MAX_SESSIONS; i++) {
      var reduced = reduceSession(items[i]);
      if (!reduced || seen[reduced.id]) continue;
      seen[reduced.id] = true;
      out.push(reduced);
      knownIds[reduced.id] = true;
      var meta = sessionMeta[reduced.id] || {};
      meta.running = reduced.running;
      meta.blank = reduced.blank;
      meta.updatedAt = reduced.updatedAt;
      sessionMeta[reduced.id] = meta;
    }
    return out;
  }

  function applySessionList(items) {
    var reduced = reduceSessionList(items);
    sessionListEver = true;
    lastListAt = Date.now();
    lastListAttempt = lastListAt;
    cancelFullListTimer();
    if (reduced.length === 0 && reduced !== null) {
      // An authoritative empty list still replaces previous session rows.
    }
    sendSessionChunks(reduced);
    updateHotTimer();
    scheduleHotPollSoon();
  }

  function sessionPayloadBytes(mode, chunk) {
    var probe = { v: 1, sid: sid, gen: gen, id: 9999999, t: 'sessions', mode: mode, items: chunk };
    try {
      return utf8Length(JSON.stringify(probe));
    } catch (e) {
      return MAX_OUTGOING_BYTES + 1;
    }
  }

  function sendSessionChunks(reduced) {
    if (!port || !sid) return;
    if (sessionPayloadBytes('full', reduced) <= MAX_OUTGOING_BYTES) {
      send('sessions', { mode: 'full', items: reduced });
      return;
    }
    var chunks = [];
    var current = [];
    var index = 0;
    while (index < reduced.length) {
      var item = reduced[index++];
      current.push(item);
      if (sessionPayloadBytes('part', current) > MAX_OUTGOING_BYTES) {
        current.pop();
        if (current.length === 0) continue;
        chunks.push(current);
        current = [];
        index--;
      }
    }
    if (current.length > 0) chunks.push(current);
    for (var i = 0; i < chunks.length; i++) {
      send('sessions', { mode: i === chunks.length - 1 ? 'last' : 'part', items: chunks[i] });
    }
  }

  function cancelFullListTimer() {
    if (fullListTimer) {
      try { clearTimeout(fullListTimer); } catch (e) { /* ignore */ }
      fullListTimer = null;
    }
  }

  function requestFullSessionList() {
    if (unauthorized || listInFlight) return;
    if (pendingSessionList !== null) return;
    if (lastListAt > 0 && Date.now() - lastListAt < 3000) return;
    if (tapFetchEnabled && hasBootGraph()) {
      cancelFullListTimer();
      try {
        fullListTimer = setTimeout(function () {
          fullListTimer = null;
          if (unauthorized || listInFlight) return;
          if (lastListAt > 0 && Date.now() - lastListAt < 3000) return;
          requestSessionList(true);
        }, 3000);
      } catch (e) {
        requestSessionList(true);
      }
      return;
    }
    requestSessionList(true);
  }

  function hasBootGraph() {
    try {
      return !!(window.__DSH_BOOT__ && typeof window.__DSH_BOOT__ === 'object');
    } catch (e) {
      return false;
    }
  }

  function requestSessionList(explicit) {
    if (listInFlight || unauthorized) return;
    var now = Date.now();
    if (!explicit) {
      if (lastListAt > 0 && now - lastListAt < SESSION_LIST_AGE_MS) return;
    }
    if (lastListAttempt > 0 && now - lastListAttempt < 5000 && !explicit) return;
    listInFlight = true;
    lastListAttempt = now;
    unaryCall('session/list', { request: {} }).then(function (value) {
      listInFlight = false;
      if (unauthorized) return;
      if (!value || !Array.isArray(value.items)) {
        handleUnaryFailure({ status: 200, code: 'bad-response' });
        return;
      }
      applySessionList(value.items);
    }).catch(function (error) {
      listInFlight = false;
      handleUnaryFailure(error);
    });
  }

  function handleTappedSessionList(items) {
    if (!tapFetchEnabled || unauthorized) return;
    var reduced = reduceSessionList(items);
    if (!helloReceived || !port) {
      pendingSessionList = reduced;
      return;
    }
    sessionListEver = true;
    lastListAt = Date.now();
    lastListAttempt = lastListAt;
    cancelFullListTimer();
    sendSessionChunks(reduced);
    updateHotTimer();
    scheduleHotPollSoon();
  }

  function installFetchTap() {
    if (!origFetch) return;
    try {
      window.fetch = function (input, init) {
        var result = origFetch(input, init);
        try {
          var url = '';
          if (typeof input === 'string') url = resolveUrl(input);
          else if (input && typeof input.url === 'string') url = resolveUrl(input.url);
          if (!url) return result;
          var method = 'GET';
          if (init && typeof init.method === 'string') method = init.method.toUpperCase();
          else if (input && typeof input.method === 'string') method = input.method.toUpperCase();
          if (method !== 'POST') return result;
          if (typeof init === 'object' && init && typeof init.body === 'string') {
            try {
              var parsedBody = JSON.parse(init.body);
              if (parsedBody && typeof parsedBody.method === 'string' && parsedBody.method !== 'session/list') {
                return result;
              }
            } catch (e) { /* not a JSON body; URL still decides */ }
          }
          var path = '';
          try { path = new URL(url).pathname; } catch (e2) { path = url; }
          if (!/(^|\/)api\/session\/list$/.test(path)) return result;
          Promise.resolve(result).then(function (response) {
            if (!response || !response.ok || typeof response.clone !== 'function') return;
            var copy;
            try { copy = response.clone(); } catch (e3) { return; }
            Promise.resolve(copy.json()).then(function (json) {
              if (!json || json.type !== 'server-response' || !json.result || json.result.ok !== true) return;
              var value = json.result.value;
              if (!value || !Array.isArray(value.items)) return;
              handleTappedSessionList(value.items);
            }).catch(function () { /* ignore malformed tap */ });
          }).catch(function () { /* ignore lost response */ });
        } catch (e4) { /* tap never changes fetch behaviour */ }
        return result;
      };
    } catch (e5) { /* fetch may be non-writable; explicit list still works */ }
  }
  installFetchTap();

  // ---------------------------------------------------------------------------------------------
  // RPC, search and state polling

  function onRpc(message) {
    var endpoint = message.endpoint;
    var args = (message.args && typeof message.args === 'object') ? message.args : {};
    var protocolId = numberOr(message.id, -1);
    if (!isAllowedUnary(endpoint)) {
      send('rpc.err', { code: 'forbidden', status: 0 }, protocolId >= 0 ? protocolId : undefined);
      return;
    }
    unaryCall(endpoint, args).then(function (value) {
      send('rpc.ok', { value: value === undefined ? null : value }, protocolId >= 0 ? protocolId : undefined);
    }).catch(function (error) {
      handleUnaryFailure(error);
      send('rpc.err', {
        code: sanitizeCode(error && error.code),
        status: Math.max(0, Math.round(numberOr(error && error.status, 0)))
      }, protocolId >= 0 ? protocolId : undefined);
    });
  }

  function mapSearchItems(items) {
    var out = [];
    if (!Array.isArray(items)) return out;
    for (var i = 0; i < items.length && out.length < 200; i++) {
      var item = items[i];
      if (!item || typeof item !== 'object') continue;
      var id = splitId(item.sessionId || item.id);
      if (!id) continue;
      var title = typeof item.title === 'string' ? item.title : '';
      if (!title && sessionMeta[id] && typeof sessionMeta[id].title === 'string') title = sessionMeta[id].title;
      out.push({ sessionId: id, title: clip(title, MAX_TITLE), snippet: clip(typeof item.snippet === 'string' ? item.snippet : '', MAX_SNIPPET) });
    }
    return out;
  }

  function cancelSearchStream() {
    if (searchStreamId && muxOpen) {
      try { socketSend({ type: 'cancel', streamId: searchStreamId }); } catch (e) { /* ignore */ }
      delete muxStreams[searchStreamId];
    }
    searchStreamId = null;
  }

  function openSearchStream(query) {
    if (!query || unauthorized) return;
    cancelSearchStream();
    if (!muxOpen) {
      ensureMux();
      return;
    }
    var streamId = 'q' + (++streamCounter);
    searchStreamId = streamId;
    muxStreams[streamId] = 'session/searchStream';
    socketSend({
      type: 'open',
      streamId: streamId,
      endpoint: 'session/searchStream',
      payload: { args: { request: { query: query } } }
    });
  }

  function onSearchStreamValue(value) {
    if (!value || typeof value !== 'object') return;
    if (value.type === 'matches') {
      var items = mapSearchItems(value.items);
      send('search.results', { items: items, done: false });
      return;
    }
    if (value.type === 'done') {
      send('search.results', { items: [], done: true });
      if (searchStreamId) delete muxStreams[searchStreamId];
      searchStreamId = null;
      searchQuery = '';
    }
  }

  function onSearch(message) {
    var query = typeof message.query === 'string' ? message.query.trim() : '';
    if (query.length > 512) query = query.slice(0, 512);
    var protocolId = numberOr(message.id, -1);
    searchQuery = query;
    cancelSearchStream();
    if (!query) {
      send('search.results', { items: [], done: true }, protocolId >= 0 ? protocolId : undefined);
      return;
    }
    if (searchMode !== 1) {
      unaryCall('session/search', { request: { query: query } }).then(function (value) {
        if (searchQuery !== query) return;
        var items = mapSearchItems(value && value.items);
        searchMode = 0;
        searchQuery = '';
        sendLog('search.unary');
        send('search.results', { items: items, done: true }, protocolId >= 0 ? protocolId : undefined);
      }).catch(function (error) {
        if (searchQuery !== query) return;
        if (error && error.status === 404) {
          searchMode = 1;
          sendLog('search.stream');
          if (muxOpen) {
            var streamId = 'q' + (++streamCounter);
            searchStreamId = streamId;
            muxStreams[streamId] = 'session/searchStream';
            socketSend({
              type: 'open',
              streamId: streamId,
              endpoint: 'session/searchStream',
              payload: { args: { request: { query: query } } }
            });
          } else {
            ensureMux();
          }
          return;
        }
        searchQuery = '';
        handleUnaryFailure(error);
        send('search.results', { items: [], done: true }, protocolId >= 0 ? protocolId : undefined);
      });
      return;
    }
    openSearchStream(query);
  }

  function onStatePoll(message) {
    var ids = [];
    if (Array.isArray(message.ids)) {
      for (var i = 0; i < message.ids.length && ids.length < MAX_HOT; i++) {
        var id = splitId(message.ids[i]);
        if (id && ids.indexOf(id) < 0) {
          ids.push(id);
          noteSessionId(id);
        }
      }
    }
    pollHot(ids);
  }

  function hotIds() {
    var out = [];
    function add(id) {
      if (out.length >= MAX_HOT || !validId(id)) return;
      if (out.indexOf(id) < 0) out.push(id);
    }
    add(lastCurrent || readCurrentSession());
    var ids = [];
    for (var id in sessionMeta) {
      if (!own(sessionMeta, id) || !validId(id)) continue;
      if (sessionMeta[id].running || sessionMeta[id].pendingInput) ids.push(id);
    }
    ids.sort(function (a, b) {
      return numberOr(sessionMeta[b].updatedAt, 0) - numberOr(sessionMeta[a].updatedAt, 0);
    });
    for (var i = 0; i < ids.length; i++) add(ids[i]);
    for (var j = recentChanged.length - 1; j >= 0; j--) add(recentChanged[j]);
    return out;
  }

  function scheduleHotPollSoon() {
    if (!helloReceived || unauthorized) return;
    if (hotDebounceTimer) {
      try { clearTimeout(hotDebounceTimer); } catch (e) { /* ignore */ }
    }
    try {
      hotDebounceTimer = setTimeout(function () {
        hotDebounceTimer = null;
        pollHot(null);
      }, 120);
    } catch (e) { /* timers unavailable */ }
  }

  function clearHotTimer() {
    if (hotTimer) {
      try { clearTimeout(hotTimer); } catch (e) { /* ignore */ }
      hotTimer = null;
    }
    if (hotDebounceTimer) {
      try { clearTimeout(hotDebounceTimer); } catch (e) { /* ignore */ }
      hotDebounceTimer = null;
    }
  }

  function updateHotTimer() {
    if (hotTimer) {
      try { clearTimeout(hotTimer); } catch (e) { /* ignore */ }
      hotTimer = null;
    }
    if (!started || unauthorized || !helloReceived) return;
    var running = false;
    for (var id in sessionMeta) {
      if (own(sessionMeta, id) && (sessionMeta[id].running || sessionMeta[id].pendingInput)) {
        running = true;
        break;
      }
    }
    if (!running) return;
    try {
      hotTimer = setTimeout(function () {
        hotTimer = null;
        pollHot(null);
      }, HOT_POLL_MS);
    } catch (e) { /* ignore */ }
  }

  function pollHot(idsOverride) {
    if (!helloReceived || unauthorized) return;
    var ids = (idsOverride && idsOverride.length > 0) ? idsOverride : hotIds();
    if (!ids || ids.length === 0) {
      updateHotTimer();
      return;
    }
    for (var i = 0; i < ids.length && i < MAX_HOT; i++) {
      var id = ids[i];
      if (!validId(id) || hotInFlight[id]) continue;
      hotInFlight[id] = true;
      (function (sessionId) {
        unaryCall('session/state', { request: { sessionId: sessionId } }).then(function (value) {
          delete hotInFlight[sessionId];
          if (unauthorized) return;
          var running = !!(value && value.running === true);
          var pending = [];
          if (value && Array.isArray(value.pendingInput)) {
            for (var p = 0; p < value.pendingInput.length && pending.length < 3; p++) {
              var token = value.pendingInput[p];
              if (typeof token === 'string' && own(PENDING_TOKENS, token) && pending.indexOf(token) < 0) {
                pending.push(token);
              }
            }
          }
          var meta = sessionMeta[sessionId] || {};
          meta.running = running;
          meta.pendingInput = pending.join(',');
          meta.updatedAt = meta.updatedAt || Date.now();
          sessionMeta[sessionId] = meta;
          send('state', { sessionId: sessionId, running: running, pendingInput: pending });
          updateHotTimer();
        }).catch(function (error) {
          delete hotInFlight[sessionId];
          handleUnaryFailure(error);
        });
      })(id);
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Navigation

  function readCurrentSession() {
    try {
      var raw = window.localStorage.getItem(STORAGE_KEY);
      if (!raw) return '';
      var parsed = JSON.parse(raw);
      if (parsed && validId(parsed.sessionId)) return parsed.sessionId;
    } catch (e) { /* storage unavailable or malformed */ }
    return '';
  }

  function postCurrent(sessionId) {
    var id = splitId(sessionId) || readCurrentSession();
    if (!validId(id)) return;
    lastCurrent = id;
    send('current', { sessionId: id });
  }

  function sessionRow(id) {
    if (!validId(id) || !document || !document.querySelector) return null;
    try { return document.querySelector('[data-row-key="session:' + id + '"]'); } catch (e) { return null; }
  }

  function workspaceOfSession(sessionId) {
    for (var id in workspacesById) {
      if (!own(workspacesById, id)) continue;
      var list = workspacesById[id].sessionIds;
      if (Array.isArray(list) && list.indexOf(sessionId) >= 0) return id;
    }
    return '';
  }

  function workspaceRow(workspaceId) {
    if (!document || !document.querySelector) return null;
    if (validId(workspaceId)) {
      try {
        var exact = document.querySelector('[data-row-key="workspace:' + workspaceId + '"]');
        if (exact) return exact;
      } catch (e) { /* ignore */ }
      var title = workspacesById[workspaceId] ? workspacesById[workspaceId].title : '';
      try {
        var all = document.querySelectorAll('[data-row-key^="workspace:"]');
        if (all) {
          for (var i = 0; i < all.length; i++) {
            var row = all[i];
            if (title && typeof row.textContent === 'string' && row.textContent.indexOf(title) >= 0) return row;
          }
        }
      } catch (e2) { /* ignore */ }
    }
    try {
      var collapsedRows = document.querySelectorAll('[data-row-key^="workspace:"]');
      if (collapsedRows) {
        for (var j = 0; j < collapsedRows.length; j++) {
          var candidate = collapsedRows[j];
          var expanded = candidate.getAttribute && candidate.getAttribute('aria-expanded');
          if (expanded === 'false' || expanded === null) return candidate;
        }
      }
    } catch (e3) { /* ignore */ }
    return null;
  }

  function clickElement(element) {
    if (!element) return false;
    try {
      if (typeof element.click === 'function') {
        element.click();
        return true;
      }
    } catch (e) { /* fall through to event */ }
    try {
      var event = document.createEvent('MouseEvents');
      event.initEvent('click', true, true);
      return element.dispatchEvent(event);
    } catch (e2) {
      return false;
    }
  }

  function waitForRow(sessionId, timeoutMs, callback) {
    var finished = false;
    var observer = null;
    var timer = null;
    var poller = null;
    function finish() {
      if (finished) return;
      finished = true;
      if (observer) { try { observer.disconnect(); } catch (e) { /* ignore */ } }
      if (timer) { try { clearTimeout(timer); } catch (e2) { /* ignore */ } }
      if (poller) { try { clearInterval(poller); } catch (e3) { /* ignore */ } }
      callback(sessionRow(sessionId));
    }
    function check() {
      if (finished) return;
      if (sessionRow(sessionId)) finish();
    }
    if (sessionRow(sessionId)) {
      finish();
      return;
    }
    try {
      if (typeof MutationObserver !== 'undefined' && document.documentElement) {
        observer = new MutationObserver(check);
        observer.observe(document.documentElement, {
          childList: true, subtree: true, attributes: true, characterData: true
        });
      } else {
        poller = setInterval(check, 20);
      }
    } catch (e4) {
      poller = setInterval(check, 20);
    }
    try {
      timer = setTimeout(finish, timeoutMs);
    } catch (e5) {
      finish();
    }
  }

  function finishOpen(sessionId, protocolId, ok, method) {
    var fields = { ok: ok, method: method };
    if (validId(sessionId)) fields.sessionId = sessionId;
    send('nav.result', fields, protocolId >= 0 ? protocolId : undefined);
    if (ok) postCurrent(sessionId);
  }

  function fallbackOpen(sessionId, protocolId) {
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify({ sessionId: sessionId }));
    } catch (e) { /* storage unavailable; reload still runs */ }
    finishOpen(sessionId, protocolId, true, 'reload');
    try {
      if (window.location && typeof window.location.reload === 'function') window.location.reload();
    } catch (e2) { /* ignore */ }
  }

  function performOpen(sessionId, protocolId) {
    var row = sessionRow(sessionId);
    if (row) {
      clickElement(row);
      finishOpen(sessionId, protocolId, true, 'click');
      return;
    }
    var workspaceId = workspaceOfSession(sessionId);
    var wsRow = workspaceRow(workspaceId);
    if (!wsRow) {
      fallbackOpen(sessionId, protocolId);
      return;
    }
    var expanded = wsRow.getAttribute && wsRow.getAttribute('aria-expanded');
    if (expanded === 'false' || expanded === null) {
      clickElement(wsRow);
    }
    waitForRow(sessionId, 500, function (found) {
      if (found) {
        clickElement(found);
        finishOpen(sessionId, protocolId, true, 'expand-click');
        return;
      }
      var overflow = null;
      try { overflow = document.querySelector('[data-row-key^="overflow:"]'); } catch (e) { overflow = null; }
      if (overflow) clickElement(overflow);
      waitForRow(sessionId, 500, function (foundAfterMore) {
        if (foundAfterMore) {
          clickElement(foundAfterMore);
          finishOpen(sessionId, protocolId, true, 'expand-click');
        } else {
          fallbackOpen(sessionId, protocolId);
        }
      });
    });
  }

  function onNavOpen(message) {
    var sessionId = splitId(message.sessionId);
    var protocolId = numberOr(message.id, -1);
    if (!sessionId) {
      send('nav.result', { ok: false, method: 'click' }, protocolId >= 0 ? protocolId : undefined);
      return;
    }
    performOpen(sessionId, protocolId);
  }

  function onNavNew(message) {
    var workspaceId = splitId(message.workspaceId);
    var protocolId = numberOr(message.id, -1);
    var args = { request: workspaceId ? { workspaceId: workspaceId } : {} };
    unaryCall('session/create', args).then(function (value) {
      var created = splitId(value && value.sessionId);
      if (!created) {
        finishOpen('', protocolId, false, 'click');
        return;
      }
      performOpen(created, protocolId);
    }).catch(function (error) {
      handleUnaryFailure(error);
      finishOpen('', protocolId, false, 'click');
    });
  }

  // ---------------------------------------------------------------------------------------------
  // Opener capture and composer insertion

  function findOpener(target) {
    if (!target) return null;
    try {
      if (typeof target.closest === 'function') {
        var found = target.closest('button[data-sidebar-opener]');
        if (found) return found;
      }
    } catch (e) { /* ignore */ }
    try {
      if (typeof target.matches === 'function' && target.matches('button[data-sidebar-opener]')) return target;
    } catch (e2) { /* ignore */ }
    var node = target;
    var guard = 0;
    while (node && guard++ < 24) {
      try {
        var tag = node.tagName ? String(node.tagName).toLowerCase() : '';
        if (tag === 'button' && node.hasAttribute && node.hasAttribute('data-sidebar-opener')) return node;
      } catch (e3) { /* ignore */ }
      node = node.parentNode || node.parentElement || null;
    }
    return null;
  }

  function onDocumentClick(event) {
    if (!openerActive) return;
    var opener = findOpener(event && event.target);
    if (!opener) return;
    try {
      if (event.preventDefault) event.preventDefault();
      if (event.stopPropagation) event.stopPropagation();
      if (event.stopImmediatePropagation) event.stopImmediatePropagation();
    } catch (e) { /* ignore */ }
    send('ui.opener', {});
  }
  if (document && document.addEventListener) {
    document.addEventListener('click', onDocumentClick, true);
  }

  function isComposer(element) {
    if (!element || element.nodeType !== 1) return false;
    try {
      if (element.getAttribute && element.getAttribute('contenteditable') === 'true') return true;
      if (element.isContentEditable === true) return true;
    } catch (e) { /* ignore */ }
    return false;
  }

  function onFocusIn(event) {
    var target = event && event.target;
    if (isComposer(target)) lastComposer = target;
  }
  if (document && document.addEventListener) {
    document.addEventListener('focusin', onFocusIn, true);
  }

  function composerText(element) {
    if (!element) return '';
    try {
      if (typeof element.innerText === 'string') return element.innerText;
    } catch (e) { /* ignore */ }
    try {
      if (typeof element.textContent === 'string') return element.textContent;
    } catch (e2) { /* ignore */ }
    return '';
  }

  function makeInputEvent(text) {
    try {
      if (typeof InputEvent === 'function') {
        return new InputEvent('beforeinput', {
          bubbles: true, cancelable: true, composed: true, inputType: 'insertText', data: text
        });
      }
    } catch (e) { /* fall back */ }
    var event;
    try {
      event = new Event('beforeinput', { bubbles: true, cancelable: true, composed: true });
    } catch (e2) {
      try { event = document.createEvent('Event'); event.initEvent('beforeinput', true, true); }
      catch (e3) { event = { type: 'beforeinput', bubbles: true, cancelable: true }; }
    }
    try {
      Object.defineProperty(event, 'inputType', { value: 'insertText', configurable: true });
      Object.defineProperty(event, 'data', { value: text, configurable: true });
    } catch (e4) { /* ignore */ }
    return event;
  }

  function makePasteEvent(text) {
    var data = {
      types: ['text/plain'],
      getData: function (type) { return type === 'text/plain' ? text : ''; }
    };
    try {
      if (typeof ClipboardEvent === 'function') {
        var event = new ClipboardEvent('paste', {
          bubbles: true, cancelable: true, composed: true, clipboardData: data
        });
        if (event && !event.clipboardData) {
          try { Object.defineProperty(event, 'clipboardData', { value: data, configurable: true }); } catch (e) { /* ignore */ }
        }
        return event;
      }
    } catch (e2) { /* fall back */ }
    var fallback;
    try {
      fallback = new Event('paste', { bubbles: true, cancelable: true, composed: true });
    } catch (e3) {
      try { fallback = document.createEvent('Event'); fallback.initEvent('paste', true, true); }
      catch (e4) { fallback = { type: 'paste', bubbles: true, cancelable: true }; }
    }
    try {
      Object.defineProperty(fallback, 'clipboardData', { value: data, configurable: true });
    } catch (e5) { /* ignore */ }
    return fallback;
  }

  function onComposerInsert(message) {
    var protocolId = numberOr(message.id, -1);
    var text = typeof message.text === 'string' ? message.text : '';
    function result(ok, method) {
      send('insert.result', { ok: ok, method: method }, protocolId >= 0 ? protocolId : undefined);
    }
    var target = null;
    if (lastComposer && (!('isConnected' in lastComposer) || lastComposer.isConnected !== false)) {
      target = lastComposer;
    }
    if (!target && document && document.activeElement && isComposer(document.activeElement)) {
      target = document.activeElement;
    }
    if (!target && document && document.querySelector) {
      try { target = document.querySelector('[contenteditable="true"]'); } catch (e) { target = null; }
    }
    if (!target || !text) {
      result(false, 'execCommand');
      return;
    }
    try { if (typeof target.focus === 'function') target.focus(); } catch (e2) { /* ignore */ }
    var before = composerText(target);
    function grew() {
      var after = composerText(target);
      return after.length > before.length && after.indexOf(text) >= 0;
    }
    try {
      if (document && typeof document.execCommand === 'function') {
        document.execCommand('insertText', false, text);
      }
    } catch (e3) { /* try next method */ }
    if (grew()) {
      result(true, 'execCommand');
      return;
    }
    try {
      if (typeof target.dispatchEvent === 'function') target.dispatchEvent(makeInputEvent(text));
    } catch (e4) { /* try paste */ }
    try {
      setTimeout(function () {
        if (grew()) {
          result(true, 'beforeinput');
          return;
        }
        try {
          if (typeof target.dispatchEvent === 'function') target.dispatchEvent(makePasteEvent(text));
        } catch (e5) { /* confirm below */ }
        try {
          setTimeout(function () {
            if (grew()) result(true, 'paste');
            else result(false, 'paste');
          }, 30);
        } catch (e6) {
          result(false, 'paste');
        }
      }, 30);
    } catch (e7) {
      result(false, 'beforeinput');
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Asset harvest, content, progress

  function onAssetHarvest(message) {
    var protocolId = numberOr(message.id, -1);
    var urls = [];
    if (Array.isArray(message.urls)) {
      for (var i = 0; i < message.urls.length && urls.length < 256; i++) {
        var url = message.urls[i];
        if (typeof url === 'string' && url && url.length <= MAX_URL) urls.push(url);
      }
    }
    var chain = Promise.resolve();
    for (var j = 0; j < urls.length; j++) {
      (function (url, first) {
        chain = chain.then(function () { return harvestOne(url, first ? protocolId : -1); });
      })(urls[j], j === 0);
    }
  }

  function harvestOne(url, protocolId) {
    if (!origFetch || typeof url !== 'string' || !url) return Promise.resolve();
    var resolved;
    try { resolved = resolveUrl(url); } catch (e) { return Promise.resolve(); }
    if (!sameOrigin(resolved)) return Promise.resolve();
    return Promise.resolve().then(function () {
      return origFetch(resolved, { method: 'GET', cache: 'force-cache', credentials: 'same-origin' });
    }).then(function (response) {
      if (!response || !response.ok) throw new Error('harvest');
      return response.text();
    }).then(function (text) {
      var value = typeof text === 'string' ? text : '';
      var chunks = [];
      if (value.length === 0) {
        chunks.push('');
      } else {
        var pos = 0;
        while (pos < value.length) {
          var end = Math.min(value.length, pos + MAX_HARVEST_CHARS);
          if (end < value.length) {
            var lastCode = value.charCodeAt(end - 1);
            var nextCode = value.charCodeAt(end);
            if (lastCode >= 0xD800 && lastCode <= 0xDBFF && nextCode >= 0xDC00 && nextCode <= 0xDFFF) end--;
          }
          while (end > pos + 1 && utf8Length(value.slice(pos, end)) > MAX_HARVEST_BYTES) {
            end = pos + Math.max(1, Math.floor((end - pos) * 3 / 4));
          }
          chunks.push(value.slice(pos, end));
          pos = end;
        }
      }
      for (var i = 0; i < chunks.length; i++) {
        var chunk = chunks[i];
        var bytes = utf8Length(chunk);
        if (bytes > MAX_HARVEST_BYTES) continue;
        var ok = send('asset.chunk', {
          url: clip(url, MAX_URL),
          seq: i,
          last: i === chunks.length - 1,
          length: bytes,
          text: chunk
        }, i === 0 && protocolId >= 0 ? protocolId : undefined);
        if (!ok) break;
      }
    }).catch(function () {
      sendLog('harvest-error');
    });
  }

  function contentReady() {
    try {
      var body = document && document.body;
      if (!body) return false;
      var text = '';
      if (typeof body.innerText === 'string') text = body.innerText;
      else if (typeof body.textContent === 'string') text = body.textContent;
      if (text && text.trim().length > 0) return true;
      if (typeof body.querySelector === 'function') {
        return !!body.querySelector('input,button,textarea,select,canvas,video,iframe,img,svg');
      }
    } catch (e) { /* not ready */ }
    return false;
  }

  function sendContentIfReady() {
    if (!helloReceived || contentSentGen === gen) return;
    if (!contentReady()) return;
    contentSentGen = gen;
    send('content', { ready: true });
  }

  var contentObserver = null;
  var contentPollInterval = null;

  function watchContent() {
    sendContentIfReady();
    if (contentSentGen === gen) return;
    if (contentObserver) {
      try { contentObserver.disconnect(); } catch (e) { /* ignore */ }
      contentObserver = null;
    }
    if (contentPollInterval) {
      try { clearInterval(contentPollInterval); } catch (e2) { /* ignore */ }
      contentPollInterval = null;
    }
    try {
      if (typeof MutationObserver !== 'undefined' && document && document.documentElement) {
        contentObserver = new MutationObserver(function () {
          if (contentSentGen === gen) return;
          sendContentIfReady();
          if (contentSentGen === gen && contentObserver) {
            try { contentObserver.disconnect(); } catch (e3) { /* ignore */ }
            contentObserver = null;
          }
        });
        contentObserver.observe(document.documentElement, {
          childList: true, subtree: true, characterData: true, attributes: true
        });
      } else {
        contentPollInterval = setInterval(function () {
          sendContentIfReady();
          if (contentSentGen === gen && contentPollInterval) {
            try { clearInterval(contentPollInterval); } catch (e4) { /* ignore */ }
            contentPollInterval = null;
          }
        }, 300);
      }
    } catch (e5) { /* polling fallback handles */ }
  }

  function sendProgress() {
    if (!helloReceived) return;
    var loaded = 0;
    var resources = 0;
    try {
      if (window.performance && typeof window.performance.getEntriesByType === 'function') {
        var entries = window.performance.getEntriesByType('resource') || [];
        resources = entries.length;
        for (var i = 0; i < entries.length; i++) {
          var entry = entries[i] || {};
          var bytes = numberOr(entry.transferSize, 0);
          if (bytes === 0) bytes = numberOr(entry.encodedBodySize, 0);
          if (bytes === 0) bytes = numberOr(entry.decodedBodySize, 0);
          loaded += Math.max(0, bytes);
        }
      }
    } catch (e) { /* best effort */ }
    send('progress', {
      loadedBytes: Math.max(0, Math.round(loaded)),
      resources: Math.max(0, Math.round(resources))
    });
  }

  if (window.addEventListener) {
    window.addEventListener('load', function () {
      sendProgress();
      sendContentIfReady();
    }, false);
  }
})();
