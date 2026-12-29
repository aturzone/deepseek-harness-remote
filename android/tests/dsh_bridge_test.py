#!/usr/bin/env python3
"""Run res/raw/dsh_bridge.js against a Node fake DOM, fetch and WebSocket.

Usage: dsh_bridge_test.py [node-binary]. Uses no browser, no network and no repository
dependencies beyond Node itself.
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent.parent / "res/raw/dsh_bridge.js"

HARNESS = r'''
'use strict';
const fs = require('fs');
const vm = require('vm');
const scriptText = fs.readFileSync(process.argv[2], 'utf8');

function own(o, k) { return Object.prototype.hasOwnProperty.call(o, k); }
function ok(cond, message) {
  if (!cond) throw new Error('assertion failed: ' + message);
}
function eq(a, b, message) {
  if (a !== b) throw new Error('assertion failed: ' + message + ' (expected ' + JSON.stringify(b) + ', got ' + JSON.stringify(a) + ')');
}
function tick() { return new Promise(resolve => setImmediate(resolve)); }
async function ticks(n) { for (let i = 0; i < (n || 3); i++) await tick(); }

function makeEvent(type, props) {
  const e = {
    type: type, bubbles: true, cancelable: true, defaultPrevented: false,
    _stopped: false, _immediate: false,
    preventDefault() { this.defaultPrevented = true; },
    stopPropagation() { this._stopped = true; },
    stopImmediatePropagation() { this._stopped = true; this._immediate = true; },
  };
  if (props) for (const k of Object.keys(props)) e[k] = props[k];
  return e;
}

function makeResponse(status, jsonValue, textValue) {
  return {
    ok: status >= 200 && status < 300,
    status: status,
    json() { return Promise.resolve(jsonValue === undefined ? null : jsonValue); },
    text() {
      if (textValue !== undefined) return Promise.resolve(textValue);
      return Promise.resolve(jsonValue === undefined ? '' : JSON.stringify(jsonValue));
    },
    clone() { return makeResponse(status, jsonValue, textValue); },
  };
}

function matchesSelector(el, selector) {
  if (!el || !el.tagName) return false;
  const parts = selector.split(',');
  for (const raw of parts) {
    const sel = raw.trim();
    if (!sel) continue;
    let m = sel.match(/^([A-Za-z0-9_-]*)\[([A-Za-z0-9_-]+)(?:(\^?=)"([^"]*)")?\]$/);
    if (m) {
      const tag = m[1], attr = m[2], op = m[3], val = m[4];
      if (tag && el.tagName.toLowerCase() !== tag.toLowerCase()) continue;
      if (!el.hasAttribute(attr)) continue;
      if (op === '=' && el.getAttribute(attr) !== val) continue;
      if (op === '^=' && !String(el.getAttribute(attr)).startsWith(val)) continue;
      return true;
    }
    if (/^[A-Za-z0-9_-]+$/.test(sel)) {
      if (el.tagName.toLowerCase() === sel.toLowerCase()) return true;
    }
  }
  return false;
}

function queryAll(root, selector) {
  const out = [];
  function walk(node) {
    for (const child of node.children || []) {
      if (matchesSelector(child, selector)) out.push(child);
      walk(child);
    }
  }
  walk(root);
  return out;
}

function FakeElement(env, tag, attrs) {
  this.env = env;
  this.tagName = String(tag).toUpperCase();
  this.attrs = Object.assign({}, attrs || {});
  this.children = [];
  this.parentNode = null;
  this.parentElement = null;
  this.nodeType = 1;
  this.isConnected = true;
  this._text = '';
  this.listeners = {};
  this.isFakeElement = true;
}
Object.defineProperties(FakeElement.prototype, {
  textContent: {
    get() {
      if (this._text) return this._text;
      return this.children.map(c => c.textContent).join('');
    },
    set(v) { this._text = String(v); this.env.mutated(); },
  },
  innerText: {
    get() { return this.textContent; },
    set(v) { this._text = String(v); this.env.mutated(); },
  },
  isContentEditable: {
    get() { return this.getAttribute('contenteditable') === 'true'; },
  },
});
FakeElement.prototype.getAttribute = function (name) {
  return own(this.attrs, name) ? this.attrs[name] : null;
};
FakeElement.prototype.setAttribute = function (name, value) {
  this.attrs[name] = String(value);
  this.env.mutated();
};
FakeElement.prototype.hasAttribute = function (name) { return own(this.attrs, name); };
FakeElement.prototype.appendChild = function (child) {
  if (child.parentNode && child.parentNode.removeChild) child.parentNode.removeChild(child);
  child.parentNode = this;
  child.parentElement = this;
  child.isConnected = true;
  this.children.push(child);
  this.env.mutated();
  return child;
};
FakeElement.prototype.removeChild = function (child) {
  const i = this.children.indexOf(child);
  if (i >= 0) this.children.splice(i, 1);
  child.parentNode = null;
  child.parentElement = null;
  child.isConnected = false;
  this.env.mutated();
  return child;
};
FakeElement.prototype.addEventListener = function (type, fn, capture) {
  const list = this.listeners[type] || (this.listeners[type] = []);
  list.push({ fn: fn, capture: !!capture });
};
FakeElement.prototype.removeEventListener = function (type, fn) {
  const list = this.listeners[type] || [];
  this.listeners[type] = list.filter(x => x.fn !== fn);
};
FakeElement.prototype.dispatchEvent = function (event) {
  this.env.dispatchElement(this, event);
  return !event.defaultPrevented;
};
FakeElement.prototype.click = function () {
  const e = makeEvent('click');
  this.dispatchEvent(e);
};
FakeElement.prototype.focus = function () {
  this.env.document.activeElement = this;
  this.env.document.dispatchEvent(makeEvent('focusin', { target: this }));
};
FakeElement.prototype.closest = function (selector) {
  let node = this;
  while (node) {
    if (matchesSelector(node, selector)) return node;
    node = node.parentNode;
  }
  return null;
};
FakeElement.prototype.matches = function (selector) { return matchesSelector(this, selector); };
FakeElement.prototype.querySelector = function (selector) { return queryAll(this, selector)[0] || null; };
FakeElement.prototype.querySelectorAll = function (selector) { return queryAll(this, selector); };

function FakeMutationObserver(env, cb) {
  this.env = env;
  this.cb = cb;
  this.active = false;
}
FakeMutationObserver.prototype.observe = function () { this.active = true; this.env.observers.push(this); };
FakeMutationObserver.prototype.disconnect = function () {
  this.active = false;
  const i = this.env.observers.indexOf(this);
  if (i >= 0) this.env.observers.splice(i, 1);
};
FakeMutationObserver.prototype.trigger = function () {
  if (this.active) this.cb([{ type: 'childList' }], this);
};

function makeEnv() {
  const env = {
    now: 1800000000000,
    timerSeq: 1,
    timers: new Map(),
    observers: [],
    websockets: [],
    fetchCalls: [],
    reloads: 0,
    openerDefaultClicks: 0,
    logs: [],
    execCommandEnabled: false,
    resourceEntries: [],
    boot: null,
    fetchOverride: null,
    sessionItems: [],
    stateValue: { running: false, pendingInput: [] },
    searchValue: null,
    createValue: { sessionId: 'created-1' },
    typeResponses: {},
    pageListeners: [],
    document: null,
    location: null,
  };

  function mutated() {
    for (const observer of env.observers.slice()) observer.trigger();
  }
  env.mutated = mutated;

  function dispatchDocument(event) {
    const doc = env.document;
    const list = (doc.listeners[event.type] || []).slice();
    for (const item of list) {
      if (item.capture) {
        item.fn(event);
        if (event._immediate) break;
      }
    }
    if (event._stopped) return;
    for (const item of list) {
      if (!item.capture) {
        item.fn(event);
        if (event._immediate) break;
      }
    }
  }

  function dispatchElement(target, event) {
    if (!event.target) event.target = target;
    // Capture listeners on document run first.
    const doc = env.document;
    const docList = (doc.listeners[event.type] || []).slice();
    for (const item of docList) {
      if (item.capture) {
        item.fn(event);
        if (event._immediate) break;
      }
    }
    if (!event._stopped) {
      const targetList = (target.listeners[event.type] || []).slice();
      for (const item of targetList) {
        if (!item.capture) {
          item.fn(event);
          if (event._immediate) break;
        }
      }
    }
    if (!event._stopped) {
      let node = target.parentNode;
      while (node) {
        const list = (node.listeners && node.listeners[event.type]) || [];
        for (const item of list) {
          if (!item.capture) {
            item.fn(event);
            if (event._immediate) break;
          }
        }
        if (event._stopped) break;
        node = node.parentNode;
      }
    }
  }
  env.dispatchElement = dispatchElement;

  const root = new FakeElement(env, 'html');
  const head = new FakeElement(env, 'head');
  const body = new FakeElement(env, 'body');
  root.appendChild(head);
  root.appendChild(body);
  const document = {
    nodeType: 9,
    baseURI: 'https://dsh.test/prefix/',
    documentElement: root,
    head: head,
    body: body,
    activeElement: null,
    listeners: {},
    addEventListener(type, fn, capture) {
      const list = this.listeners[type] || (this.listeners[type] = []);
      list.push({ fn: fn, capture: !!capture });
    },
    removeEventListener(type, fn) {
      const list = this.listeners[type] || [];
      this.listeners[type] = list.filter(x => x.fn !== fn);
    },
    dispatchEvent(event) {
      if (!event.target) event.target = this;
      dispatchDocument(event);
      return !event.defaultPrevented;
    },
    createElement(tag, attrs) { return new FakeElement(env, tag, attrs); },
    createEvent(type) {
      const e = makeEvent(type === 'MouseEvents' ? 'click' : type);
      e.initEvent = function (name, bubbles, cancelable) {
        this.type = name; this.bubbles = bubbles !== false; this.cancelable = cancelable !== false;
      };
      return e;
    },
    execCommand(cmd, ui, value) {
      if (!env.execCommandEnabled) return false;
      const target = this.activeElement;
      if (!target) return false;
      target.innerText = String(target.innerText || '') + String(value || '');
      return true;
    },
    querySelector(sel) { return queryAll(root, sel)[0] || null; },
    querySelectorAll(sel) { return queryAll(root, sel); },
  };
  env.document = document;

  env.location = {
    origin: 'https://dsh.test',
    href: 'https://dsh.test/prefix/',
    reload() { env.reloads++; },
  };

  const storage = new Map();
  const localStorage = {
    getItem(k) { return storage.has(k) ? storage.get(k) : null; },
    setItem(k, v) { storage.set(k, String(v)); },
    removeItem(k) { storage.delete(k); },
    clear() { storage.clear(); },
  };

  function addTimer(fn, delay, interval) {
    const id = env.timerSeq++;
    const d = Math.max(0, Number(delay) || 0);
    env.timers.set(id, { id: id, fn: fn, at: env.now + d, interval: interval ? Math.max(1, d || 1) : 0 });
    return id;
  }
  function clearTimer(id) { env.timers.delete(id); }
  function advance(ms) {
    const target = env.now + Math.max(0, Number(ms) || 0);
    let guard = 0;
    while (guard++ < 100000) {
      let next = null;
      for (const timer of env.timers.values()) {
        if (timer.at > target) continue;
        if (!next || timer.at < next.at || (timer.at === next.at && timer.id < next.id)) next = timer;
      }
      if (!next) break;
      env.now = next.at;
      if (next.interval > 0) next.at = env.now + next.interval;
      else env.timers.delete(next.id);
      next.fn();
    }
    env.now = target;
  }
  env.advance = advance;

  function FakeWebSocket(url) {
    this.url = url;
    this.readyState = 0;
    this.sent = [];
    this.onopen = null;
    this.onmessage = null;
    this.onerror = null;
    this.onclose = null;
    env.websockets.push(this);
  }
  FakeWebSocket.prototype.send = function (text) {
    if (this.readyState !== 1) throw new Error('socket not open');
    this.sent.push(JSON.parse(String(text)));
  };
  FakeWebSocket.prototype.close = function () {
    if (this.readyState === 3) return;
    this.readyState = 3;
    if (this.onclose) this.onclose({ code: 1000 });
  };
  FakeWebSocket.prototype.serverOpen = function () {
    this.readyState = 1;
    if (this.onopen) this.onopen({});
  };
  FakeWebSocket.prototype.serverSend = function (obj) {
    if (this.onmessage) this.onmessage({ data: typeof obj === 'string' ? obj : JSON.stringify(obj) });
  };
  FakeWebSocket.prototype.serverClose = function () {
    if (this.readyState === 3) return;
    this.readyState = 3;
    if (this.onclose) this.onclose({ code: 1006 });
  };

  function defaultFetch(url, init) {
    const parsed = new URL(url);
    let body = null;
    try { body = init && typeof init.body === 'string' ? JSON.parse(init.body) : null; } catch (e) { body = null; }
    const rpcId = body && body.rpcId;
    function reply(value, okFlag, error) {
      return makeResponse(200, {
        type: 'server-response', rpcId: rpcId,
        result: okFlag === false ? { ok: false, error: error } : { ok: true, value: value },
      });
    }
    const method = body && body.method ? body.method : '';
    if (env.fetchOverride) {
      const custom = env.fetchOverride(parsed, init, body, reply, makeResponse);
      if (custom) return Promise.resolve(custom);
    }
    const tail = parsed.pathname.replace(/^.*\/api\//, '');
    const endpoint = method || tail;
    if (endpoint === 'session/list') return Promise.resolve(reply({ items: env.sessionItems }));
    if (endpoint === 'session/state') {
      const id = body && body.payload && body.payload.args && body.payload.args.request
        ? body.payload.args.request.sessionId : '';
      const value = typeof env.stateValue === 'function' ? env.stateValue(id) : env.stateValue;
      if (value && value.__status) return Promise.resolve(makeResponse(value.__status, {}));
      return Promise.resolve(reply(value || { running: false, pendingInput: [] }));
    }
    if (endpoint === 'session/create') return Promise.resolve(reply(env.createValue));
    if (endpoint === 'session/search') {
      const value = env.searchValue;
      if (value && value.__status) return Promise.resolve(makeResponse(value.__status, {}));
      return Promise.resolve(reply(value || { items: [] }));
    }
    if (env.typeResponses[endpoint]) return Promise.resolve(env.typeResponses[endpoint](body, reply, makeResponse));
    return Promise.resolve(reply({}));
  }
  env.defaultFetch = defaultFetch;

  function fetch(input, init) {
    const rawUrl = typeof input === 'string' ? input : (input && input.url ? input.url : String(input));
    let url = rawUrl;
    try { url = new URL(rawUrl, env.document.baseURI).href; } catch (e) { url = rawUrl; }
    const method = init && init.method ? String(init.method) : 'GET';
    env.fetchCalls.push({
      url: url,
      method: method,
      body: init && typeof init.body === 'string' ? init.body : null,
      cache: init && init.cache,
    });
    try {
      if (env.fetchOverride) {
        const parsed = new URL(url);
        let body = null;
        try { body = init && typeof init.body === 'string' ? JSON.parse(init.body) : null; } catch (e) { body = null; }
        // Let the default dispatcher run the override only once through defaultFetch.
      }
      return Promise.resolve(defaultFetch(url, init));
    } catch (e) {
      return Promise.reject(e);
    }
  }

  const sandbox = {};
  sandbox.window = sandbox;
  sandbox.globalThis = sandbox;
  sandbox.document = document;
  sandbox.location = env.location;
  sandbox.localStorage = localStorage;
  sandbox.navigator = { onLine: true };
  sandbox.performance = {
    getEntriesByType(kind) { return kind === 'resource' ? env.resourceEntries : []; },
  };
  sandbox.fetch = fetch;
  sandbox.WebSocket = FakeWebSocket;
  sandbox.MutationObserver = function (cb) { return new FakeMutationObserver(env, cb); };
  sandbox.URL = URL;
  sandbox.setTimeout = function (fn, delay) { return addTimer(fn, delay, false); };
  sandbox.clearTimeout = clearTimer;
  sandbox.setInterval = function (fn, delay) { return addTimer(fn, delay, true); };
  sandbox.clearInterval = clearTimer;
  sandbox.Date = { now: function () { return env.now; } };
  sandbox.console = {
    log: function () { env.logs.push('log'); },
    warn: function () { env.logs.push('warn'); },
    error: function () { env.logs.push('error'); },
    info: function () { env.logs.push('info'); },
    debug: function () { env.logs.push('debug'); },
  };
  env.sandbox = sandbox;
  env.context = vm.createContext(sandbox);
  env.windowGlobal = vm.runInContext('window', env.context);
  sandbox._listeners = {};
  env.listeners = { message: [] };
  sandbox.addEventListener = function (type, fn) {
    const list = sandbox._listeners;
    (list[type] || (list[type] = [])).push(fn);
  };
  sandbox.removeEventListener = function (type, fn) {
    const list = sandbox._listeners;
    if (list[type]) list[type] = list[type].filter(x => x !== fn);
  };
  sandbox.dispatchEvent = function (event) {
    const list = (sandbox._listeners && sandbox._listeners[event.type]) || [];
    for (const fn of list.slice()) fn(event);
    return !event.defaultPrevented;
  };
  Object.defineProperty(sandbox, '__DSH_BOOT__', {
    get() { return env.boot; },
    set(v) { env.boot = v; },
    configurable: true,
    enumerable: true,
  });

  env.evaluate = function () { vm.runInContext(scriptText, env.context, { filename: 'dsh_bridge.js' }); };
  env.windowKeysBefore = null;

  env.port = null;
  env.outbox = [];
  env.attachChannel = function () {
    const port = {
      closed: false,
      onmessage: null,
      onmessageerror: null,
      posted: [],
      postMessage(text) {
        if (port.closed) throw new Error('closed port');
        port.posted.push(text);
        let parsed = null;
        try { parsed = JSON.parse(text); } catch (e) { parsed = { raw: text }; }
        env.outbox.push(parsed);
        return true;
      },
      close() { port.closed = true; },
    };
    env.port = port;
    return port;
  };
  env.sendHandshake = function (nonce, origin) {
    const nonceValue = nonce || '0123456789abcdef0123456789abcdef';
    const port = env.port || env.attachChannel();
    const event = {
      type: 'message',
      data: 'dshr:' + nonceValue,
      origin: origin === undefined ? 'https://dsh.test' : origin,
      source: env.windowGlobal,
      ports: [port],
    };
    sandbox.dispatchEvent(event);
    return port;
  };
  env.sendPage = function (message) {
    ok(env.port && typeof env.port.onmessage === 'function', 'page port must be attached');
    env.port.onmessage({ data: JSON.stringify(message) });
  };
  env.last = function (type, predicate) {
    const matches = env.outbox.filter(m => m.t === type && (!predicate || predicate(m)));
    ok(matches.length > 0, 'expected a message of type ' + type);
    return matches[matches.length - 1];
  };
  env.all = function (type) { return env.outbox.filter(m => m.t === type); };
  env.clearOutbox = function () { env.outbox.length = 0; };
  return env;
}

function bootGraph(rev, version, batches) {
  return {
    rev: rev || 'rev-1',
    release: { version: version || '0.4.0' },
    batches: (batches || ['plugins/a.js?rev=1', 'plugins/b.js?rev=2']).map(url => ({ url: url, rev: 'r' })),
  };
}

async function readyEnv(options) {
  const opts = options || {};
  const env = makeEnv();
  env.boot = opts.boot === undefined ? null : opts.boot;
  env.resourceEntries = opts.resources || [{ transferSize: 120 }, { encodedBodySize: 30 }];
  env.evaluate();
  env.sendHandshake();
  env.sendPage({ v: 1, sid: opts.sid || 5, gen: opts.gen || 3, id: 1, t: 'hello', streams: true, tapFetch: true });
  await ticks(2);
  env.ready = env.last('ready');
  return env;
}

const tests = [];
function test(name, fn) { tests.push({ name: name, fn: fn }); }

test('syntax, idempotence, no enumerable globals, no console output', async function () {
  const env = makeEnv();
  const before = Object.keys(env.sandbox).sort().join(',');
  env.evaluate();
  const after = Object.keys(env.sandbox).sort().join(',');
  eq(before, after, 'no enumerable global was added');
  env.evaluate();
  const env2 = makeEnv();
  env2.evaluate();
  env2.evaluate();
  env2.evaluate();
  env2.sendHandshake();
  env2.sendPage({ v: 1, sid: 5, gen: 3, id: 1, t: 'hello', streams: true, tapFetch: true });
  await ticks(2);
  eq(env2.all('ready').length, 1, 'idempotent evaluation installs one channel listener');
  eq(env2.logs.length, 0, 'script never writes to console');
  ok(env2.last('ready').t === 'ready', 'ready received');
});

test('handshake origin, ready fields, progress, content, ping/pong and opener', async function () {
  const env = await readyEnv({ boot: bootGraph('rev-a', '0.4.0', ['plugins/a.js?rev=1', 'plugins/b.js?rev=2']) });
  const ready = env.ready;
  eq(ready.v, 1, 'ready v');
  eq(ready.sid, 5, 'ready sid');
  eq(ready.gen, 3, 'ready gen');
  eq(ready.signedIn, true, 'signedIn');
  eq(ready.dshVersion, '0.4.0', 'version');
  eq(ready.bootRev, 'rev-a', 'bootRev');
  ok(Array.isArray(ready.bootBatches) && ready.bootBatches.length === 2, 'bootBatches array');
  eq(ready.bootBatches[0], 'plugins/a.js?rev=1', 'first batch');
  const progress = env.last('progress');
  eq(progress.loadedBytes, 150, 'progress loaded bytes');
  eq(progress.resources, 2, 'progress resources');
  eq(env.all('content').length, 0, 'content not ready yet');
  const text = env.document.createElement('div');
  text.textContent = 'DSH app ready';
  env.document.body.appendChild(text);
  await ticks(2);
  eq(env.last('content').ready, true, 'content ready signal');

  // Wrong origin and malformed handshakes never replace the port.
  const oldPort = env.port;
  env.sendHandshake('abcdef0123456789abcdef0123456789', 'https://evil.test');
  ok(env.port === oldPort, 'wrong origin ignored');
  env.sandbox.dispatchEvent({ type: 'message', data: 'dshr:short', origin: 'https://dsh.test', source: env.windowGlobal, ports: [{ postMessage() {} }] });
  ok(env.port === oldPort, 'malformed nonce ignored');

  env.clearOutbox();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 9, t: 'ping' });
  await ticks(1);
  eq(env.last('pong').t, 'pong', 'ping answered');

  const opener = env.document.createElement('button', { 'data-sidebar-opener': '' });
  opener.addEventListener('click', function () { env.openerDefaultClicks++; });
  env.document.body.appendChild(opener);
  env.clearOutbox();
  opener.click();
  eq(env.openerDefaultClicks, 0, 'capture prevents DSH opener click');
  eq(env.all('ui.opener').length, 1, 'opener reported');

  // Two missed pings (advance past the 12 s watchdog with no ping) let clicks pass through.
  env.advance(14000);
  await ticks(1);
  opener.click();
  eq(env.openerDefaultClicks, 1, 'click passes through after missed pings');
  eq(env.all('ui.opener').length, 1, 'no opener message after watchdog disables capture');
  // A ping restores capture.
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 10, t: 'ping' });
  await ticks(1);
  opener.click();
  eq(env.all('ui.opener').length, 2, 'ping restores opener capture');
});

test('mux streams, never $events, baselines, deltas and reconnect backoff', async function () {
  const env = await readyEnv();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 2, t: 'sync.start', full: false });
  await ticks(2);
  eq(env.websockets.length, 1, 'one mux socket');
  const ws = env.websockets[0];
  eq(ws.url, 'wss://dsh.test/prefix/api/remote.mux', 'mux url resolves against baseURI');
  ws.serverOpen();
  await ticks(2);
  eq(env.last('sync.state').state, 'live', 'live after socket open');
  const opens = ws.sent.filter(m => m.type === 'open');
  eq(opens.length, 3, 'three core streams opened');
  const endpoints = opens.map(m => m.endpoint).sort().join(',');
  eq(endpoints, 'session/control,sessionStatus/follow,workspace/follow', 'allowed stream endpoints');
  ok(ws.sent.every(m => JSON.stringify(m).indexOf('$events') < 0), 'never sends $events');
  const byEndpoint = {};
  for (const m of opens) byEndpoint[m.endpoint] = m.streamId;
  ok(opens.every(m => m.payload && m.payload.args && typeof m.payload.args === 'object'), 'open payload args');

  ws.serverSend({
    type: 'item', streamId: byEndpoint['workspace/follow'], value: {
      type: 'baseline', value: {
        items: [{
          workspaceId: 'w1', title: 'Work', path: '/work', updatedAt: '2026-12-29T10:00:00Z',
          sessionIds: ['s1', 's2'],
        }],
        pinnedSessionIds: ['s2'], archivedSessionIds: ['s3'],
      },
    },
  });
  let workspaces = env.last('workspaces');
  eq(workspaces.mode, 'baseline', 'workspace baseline mode');
  eq(workspaces.items.length, 1, 'workspace item count');
  eq(workspaces.items[0].id, 'w1', 'workspace id mapped');
  eq(workspaces.items[0].sessionIds.length, 2, 'session ids');
  eq(workspaces.pinned[0], 's2', 'pinned ids');
  eq(workspaces.archived[0], 's3', 'archived ids');

  ws.serverSend({
    type: 'item', streamId: byEndpoint['workspace/follow'],
    value: { type: 'replace', value: { items: [], pinnedSessionIds: [], archivedSessionIds: [] } },
  });
  workspaces = env.last('workspaces');
  eq(workspaces.mode, 'replace', 'workspace replace mode');
  ws.serverSend({
    type: 'item', streamId: byEndpoint['workspace/follow'],
    value: { type: 'upsert', workspace: { workspaceId: 'w2', title: 'Two', path: '/two', sessionIds: ['s4'], updatedAt: 'u' } },
  });
  eq(env.last('workspaces.delta').op, 'upsert', 'upsert delta');
  eq(env.last('workspaces.delta').item.id, 'w2', 'upsert item id');
  ws.serverSend({
    type: 'item', streamId: byEndpoint['workspace/follow'],
    value: { type: 'remove', workspaceId: 'w2' },
  });
  eq(env.last('workspaces.delta').op, 'remove', 'remove delta');
  ws.serverSend({
    type: 'item', streamId: byEndpoint['workspace/follow'],
    value: { type: 'order', workspaceIds: ['w2', 'w1'] },
  });
  eq(env.last('workspaces.delta').op, 'order', 'order delta');
  eq(env.last('workspaces.delta').ids[0], 'w2', 'order ids');
  ws.serverSend({
    type: 'item', streamId: byEndpoint['workspace/follow'],
    value: { type: 'archived', archivedSessionIds: ['s9'] },
  });
  eq(env.last('workspaces.delta').op, 'archived', 'archived delta');
  eq(env.last('workspaces.delta').ids[0], 's9', 'archived ids');
  ws.serverSend({
    type: 'item', streamId: byEndpoint['workspace/follow'],
    value: { type: 'pinned', pinnedSessionIds: ['s10'] },
  });
  eq(env.last('workspaces.delta').op, 'pinned', 'pinned delta');

  ws.serverSend({
    type: 'item', streamId: byEndpoint['sessionStatus/follow'], value: {
      type: 'baseline', items: [{
        sessionId: 's1', completedTurn: 2, readTurn: 1, failed: false, manualUnread: true,
      }],
    },
  });
  let status = env.last('status');
  eq(status.mode, 'baseline', 'status baseline');
  eq(status.items[0].id, 's1', 'status id');
  eq(status.items[0].completedTurn, 2, 'status completedTurn');
  ws.serverSend({
    type: 'item', streamId: byEndpoint['sessionStatus/follow'],
    value: { type: 'changed', state: { sessionId: 's2', completedTurn: 4, readTurn: 4, failed: true, manualUnread: false } },
  });
  status = env.last('status');
  eq(status.mode, 'changed', 'status changed');
  eq(status.items[0].failed, true, 'status failed');

  ws.serverSend({
    type: 'item', streamId: byEndpoint['session/control'], value: {
      type: 'baseline', value: { projections: {
        s1: { asOfSeq: 7, values: { title: 'Fix login', sessionListMetadata: { blank: false, lastPromptAt: 123 } } },
      } },
    },
  });
  let delta = env.last('sessions.delta');
  eq(delta.items[0].id, 's1', 'control baseline id');
  eq(delta.items[0].title, 'Fix login', 'control baseline title');
  eq(delta.items[0].titleAsOf, 7, 'titleAsOf from asOfSeq');
  ws.serverSend({
    type: 'item', streamId: byEndpoint['session/control'],
    value: { type: 'projection', sessionId: 's1', seq: 9,
      changes: [{ key: 'title', val: 'New title' }, { key: 'sessionListMetadata', val: { blank: true, lastPromptAt: 456 } }] },
  });
  delta = env.last('sessions.delta');
  eq(delta.items[0].title, 'New title', 'control title update');
  eq(delta.items[0].titleAsOf, 9, 'control seq');
  eq(delta.items[0].blank, true, 'control blank update');

  // Reconnect backoff: 1 s, then 2 s, then 5 s.
  ws.serverClose();
  await ticks(2);
  eq(env.last('sync.state').state, 'offline', 'offline after close');
  env.advance(999);
  await ticks(1);
  eq(env.websockets.length, 1, 'no reconnect before 1 s');
  env.advance(1);
  await ticks(1);
  eq(env.websockets.length, 2, 'reconnect after 1 s');
  env.websockets[1].serverClose();
  await ticks(1);
  env.advance(1999);
  await ticks(1);
  eq(env.websockets.length, 2, 'no reconnect before 2 s');
  env.advance(1);
  await ticks(1);
  eq(env.websockets.length, 3, 'reconnect after 2 s');
  env.websockets[2].serverClose();
  await ticks(1);
  env.advance(4999);
  await ticks(1);
  eq(env.websockets.length, 3, 'no reconnect before 5 s');
  env.advance(1);
  await ticks(1);
  eq(env.websockets.length, 4, 'reconnect after 5 s');
});

test('fetch tap avoids a second session/list and catches DSH boot list', async function () {
  const env = makeEnv();
  env.boot = bootGraph('rev-1', '0.4.0');
  env.sessionItems = [
    { sessionId: 's1', updatedAt: 100, running: true, blank: false, cwd: '/repo',
      parentSessionId: 'p1', origin: 'subagent',
      projections: { asOfSeq: 12, values: { title: 'Fix login' } } },
    { sessionId: 's2', updatedAt: 50, running: false, blank: true,
      projections: { asOfSeq: 3, values: { title: null } } },
  ];
  env.evaluate();
  env.sendHandshake();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 1, t: 'hello', streams: true, tapFetch: true });
  await ticks(2);
  env.clearOutbox();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 2, t: 'sync.start', full: true });
  await ticks(2);
  eq(env.fetchCalls.filter(c => c.url.indexOf('/api/session/list') >= 0).length, 0,
    'full list waits briefly for DSH fetch tap when boot graph exists');
  // DSH itself fetches session/list through the tapped fetch.
  const dshBody = JSON.stringify({
    type: 'client-request', rpcId: 'dsh-rpc-1', method: 'session/list', payload: { args: { request: {} } },
  });
  const response = await env.sandbox.fetch('api/session/list', { method: 'POST', body: dshBody });
  eq(response.ok, true, 'DSH fetch still returns response');
  await ticks(4);
  const sessions = env.last('sessions');
  eq(sessions.mode, 'full', 'tapped list sent as full');
  eq(sessions.items.length, 2, 'tapped sessions count');
  eq(sessions.items[0].id, 's1', 'slim id');
  eq(sessions.items[0].title, 'Fix login', 'title from projections');
  eq(sessions.items[0].titleAsOf, 12, 'titleAsOf from asOfSeq');
  eq(sessions.items[0].running, true, 'running');
  eq(sessions.items[0].cwd, '/repo', 'cwd');
  eq(sessions.items[0].parentId, 'p1', 'parentId');
  eq(sessions.items[0].origin, 'subagent', 'origin');
  eq(sessions.items[1].title, '', 'null title becomes empty');
  eq(sessions.items[1].blank, true, 'blank');
  // The deferred timer does not issue a second request.
  env.advance(3500);
  await ticks(3);
  const listCalls = env.fetchCalls.filter(c => c.url.indexOf('/api/session/list') >= 0);
  eq(listCalls.length, 1, 'only the tapped DSH request');
  eq(JSON.parse(listCalls[0].body).rpcId, 'dsh-rpc-1', 'no bridge request was issued');
});

test('session list refresh on empty store and unknown id', async function () {
  const env = makeEnv();
  env.boot = null;
  env.sessionItems = [{ sessionId: 's1', updatedAt: 1, running: false, blank: false,
    projections: { asOfSeq: 1, values: { title: 'One' } } }];
  env.evaluate();
  env.sendHandshake();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 1, t: 'hello', streams: true, tapFetch: true });
  await ticks(2);
  env.clearOutbox();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 2, t: 'sync.start', full: true });
  await ticks(4);
  eq(env.fetchCalls.filter(c => c.url.indexOf('/api/session/list') >= 0).length, 1, 'empty store fetches list');
  const sessions = env.last('sessions');
  eq(sessions.mode, 'full', 'full session list');
  eq(sessions.items[0].id, 's1', 'session id');
  const ws = env.websockets[env.websockets.length - 1];
  ok(ws, 'mux opened');
  ws.serverOpen();
  await ticks(2);
  const openWorkspace = ws.sent.find(m => m.type === 'open' && m.endpoint === 'workspace/follow');
  ok(openWorkspace, 'workspace stream opened');
  env.sessionItems = [
    { sessionId: 's1', updatedAt: 1, running: false, blank: false, projections: { asOfSeq: 1, values: { title: 'One' } } },
    { sessionId: 'new-9', updatedAt: 9, running: false, blank: false, projections: { asOfSeq: 2, values: { title: 'New' } } },
  ];
  env.advance(6000);
  await ticks(2);
  ws.serverSend({ type: 'item', streamId: openWorkspace.streamId, value: {
    type: 'baseline', value: { items: [{ workspaceId: 'w1', title: 'W', path: '/w', sessionIds: ['s1', 'new-9'], updatedAt: 'u' }],
      pinnedSessionIds: [], archivedSessionIds: [] } } });
  await ticks(5);
  eq(env.fetchCalls.filter(c => c.url.indexOf('/api/session/list') >= 0).length, 2, 'unknown id triggers one refresh');
  const refreshed = env.all('sessions');
  eq(refreshed.length, 2, 'second session list delivered');
  ok(refreshed[refreshed.length - 1].items.some(i => i.id === 'new-9'), 'unknown session became known');
  // Another refresh is rate limited for 5 s.
  ws.serverSend({ type: 'item', streamId: openWorkspace.streamId, value: {
    type: 'workspace/follow', value: {} } });
  env.advance(1000);
  env.advance(5000);
  await ticks(1);
  eq(env.fetchCalls.filter(c => c.url.indexOf('/api/session/list') >= 0).length, 2, 'rate limited');
});

test('rpc allow-list, error envelope, 401 and state.poll hot set', async function () {
  const env = await readyEnv();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 2, t: 'sync.start', full: false });
  await ticks(2);
  const ws = env.websockets[0];
  ws.serverOpen();
  await ticks(1);
  env.clearOutbox();

  env.stateValue = function (id) {
    return id === 's2' ? { running: true, pendingInput: ['approval', 'bogus'] } : { running: false, pendingInput: [] };
  };
  env.typeResponses['session/rename'] = function (body, reply) { return reply({ title: 'Renamed', seq: 3 }); };
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 42, t: 'rpc', endpoint: 'session/state',
    args: { request: { sessionId: 's2' } } });
  await ticks(4);
  eq(env.fetchCalls.length, 1, 'one unary request');
  const call = env.fetchCalls[0];
  eq(call.url, 'https://dsh.test/prefix/api/session/state', 'relative API URL');
  eq(call.method, 'POST', 'POST unary');
  const body = JSON.parse(call.body);
  eq(body.type, 'client-request', 'client-request envelope');
  ok(typeof body.rpcId === 'string' && body.rpcId.length > 0, 'rpcId');
  eq(body.method, 'session/state', 'method');
  eq(body.payload.args.request.sessionId, 's2', 'args');
  const rpcOk = env.last('rpc.ok');
  eq(rpcOk.id, 42, 'rpc response echoes envelope id');
  eq(rpcOk.value.running, true, 'rpc value');

  env.clearOutbox();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 43, t: 'rpc', endpoint: '$events', args: {} });
  await ticks(2);
  eq(env.fetchCalls.length, 1, 'forbidden endpoint makes no request');
  eq(env.last('rpc.err').code, 'forbidden', 'forbidden rpc error');
  eq(env.last('rpc.err').id, 43, 'error echoes id');

  env.sendPage({ v: 1, sid: 5, gen: 3, id: 44, t: 'rpc', endpoint: 'session/rename',
    args: { request: { sessionId: 's2', title: 'Renamed' } } });
  await ticks(4);
  eq(env.last('rpc.ok').value.title, 'Renamed', 'rename rpc value');

  env.typeResponses['sessionStatus/mark'] = function (body, reply, makeResponse) { return makeResponse(401, {}); };
  env.clearOutbox();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 45, t: 'rpc', endpoint: 'sessionStatus/mark',
    args: { request: { sessionId: 's2', action: { type: 'read', throughTurn: 1 } } } });
  await ticks(4);
  eq(env.last('rpc.err').status, 401, '401 status reported');
  eq(env.last('sync.state').state, 'unauthorized', '401 marks unauthorized');
  eq(env.last('sync.state').code, 401, '401 code');
  ok(env.websockets[0].readyState === 3, 'mux closed on 401');

  // Fresh env for state polling.
  const env2 = await readyEnv();
  env2.stateValue = function (id) {
    return id === 's1' ? { running: true, pendingInput: ['question'] } : { running: false, pendingInput: [] };
  };
  env2.sendPage({ v: 1, sid: 5, gen: 3, id: 2, t: 'sync.start', full: false });
  await ticks(2);
  env2.websockets[0].serverOpen();
  await ticks(1);
  env2.clearOutbox();
  env2.sendPage({ v: 1, sid: 5, gen: 3, id: 20, t: 'state.poll', ids: ['s1', 's2', 'bad id'] });
  await ticks(6);
  const polls = env2.fetchCalls.filter(c => c.url.indexOf('/api/session/state') >= 0);
  eq(polls.length, 2, 'one state poll per valid id');
  const stateMessages = env2.all('state');
  eq(stateMessages.length, 2, 'two state updates');
  const one = stateMessages.find(m => m.sessionId === 's1');
  ok(one, 'state uses sessionId field');
  eq(one.running, true, 'state running');
  eq(one.pendingInput[0], 'question', 'state pending input filtered');
  const onePoll = polls.map(c => JSON.parse(c.body)).find(b => b.payload.args.request.sessionId === 's1');
  ok(onePoll, 'state request for s1');
  // Running state schedules the 20 s hot poll.
  const before = env2.fetchCalls.length;
  env2.advance(20000);
  await ticks(6);
  ok(env2.fetchCalls.length > before, 'hot set polled again after 20 s');
});

test('search unary, 404 stream fallback, version reset and logs carry codes only', async function () {
  const env = await readyEnv();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 2, t: 'sync.start', full: false });
  await ticks(2);
  const ws = env.websockets[0];
  ws.serverOpen();
  await ticks(1);
  env.clearOutbox();
  env.searchValue = { items: [{ sessionId: 's1', title: 'Fix', snippet: 'fix login' }], hasMore: false };
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 30, t: 'search', query: 'fix' });
  await ticks(5);
  let results = env.last('search.results');
  eq(results.done, true, 'unary search done');
  eq(results.items[0].sessionId, 's1', 'unary item');
  eq(results.items[0].snippet, 'fix login', 'unary snippet');
  eq(env.fetchCalls.filter(c => c.url.indexOf('/api/session/search') >= 0).length, 1, 'unary endpoint called');
  eq(env.last('log').code, 'search.unary', 'unary mode logged as code');

  env.searchValue = { __status: 404 };
  env.clearOutbox();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 31, t: 'search', query: 'streamy' });
  await ticks(5);
  eq(env.last('log').code, 'search.stream', '404 switches to stream mode');
  const searchOpen = ws.sent.filter(m => m.type === 'open' && m.endpoint === 'session/searchStream');
  eq(searchOpen.length, 1, 'search stream opened');
  eq(searchOpen[0].payload.args.request.query, 'streamy', 'search stream query');
  const searchStreamId = searchOpen[0].streamId;
  ws.serverSend({ type: 'item', streamId: searchStreamId, value: {
    type: 'matches', items: [{ sessionId: 's2', title: 'S2', snippet: 'streamy hit' }] } });
  results = env.last('search.results');
  eq(results.done, false, 'stream match not done');
  eq(results.items[0].sessionId, 's2', 'stream item');
  ws.serverSend({ type: 'item', streamId: searchStreamId, value: { type: 'done', hasMore: false } });
  eq(env.last('search.results').done, true, 'stream done');

  // Mode stays on stream for the next query and does not call unary again.
  const beforeSearchCalls = env.fetchCalls.filter(c => c.url.indexOf('/api/session/search') >= 0).length;
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 32, t: 'search', query: 'again' });
  await ticks(3);
  eq(env.fetchCalls.filter(c => c.url.indexOf('/api/session/search') >= 0).length, beforeSearchCalls,
    'stream mode skips unary');
  const searchOpens = ws.sent.filter(m => m.type === 'open' && m.endpoint === 'session/searchStream');
  eq(searchOpens.length, 2, 'second search stream opened');
  ws.serverSend({ type: 'item', streamId: searchOpens[1].streamId, value: { type: 'done' } });

  // A new boot revision resets the mode and tests unary again.
  env.sandbox.__DSH_BOOT__ = bootGraph('rev-2', '0.4.1');
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 2, t: 'hello', streams: true, tapFetch: true });
  await ticks(2);
  env.searchValue = { items: [{ sessionId: 's3', snippet: 'ok' }] };
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 33, t: 'search', query: 'reset' });
  await ticks(5);
  ok(env.fetchCalls.filter(c => c.url.indexOf('/api/session/search') >= 0).length > beforeSearchCalls,
    'version change retests unary');
  for (const msg of env.all('log')) {
    eq(Object.keys(msg).sort().join(','), 'code,gen,id,sid,t,v', 'log carries only code and envelope');
    ok(/^[A-Za-z0-9_.:-]{1,64}$/.test(msg.code), 'log code is short');
  }
  eq(env.logs.length, 0, 'no console output');
});

test('navigation click, expand-click, reload and new session', async function () {
  const env = await readyEnv();
  const doc = env.document;
  const events = [];
  function sessionRow(id) {
    const row = doc.createElement('div', { 'data-row-key': 'session:' + id });
    row.addEventListener('click', function () {
      events.push('click-' + id);
      env.sandbox.localStorage.setItem('dsh.sessions.current', JSON.stringify({ sessionId: id }));
    });
    return row;
  }
  const s1 = sessionRow('s1');
  doc.body.appendChild(s1);
  const workspace = doc.createElement('div', { 'data-row-key': 'workspace:w2', 'aria-expanded': 'false' });
  workspace.addEventListener('click', function () {
    workspace.setAttribute('aria-expanded', 'true');
    workspace.setAttribute('data-expanded', 'yes');
  });
  doc.body.appendChild(workspace);
  const overflow = doc.createElement('button', { 'data-row-key': 'overflow:w2' });
  overflow.addEventListener('click', function () {
    const s2 = sessionRow('s2');
    doc.body.appendChild(s2);
  });
  doc.body.appendChild(overflow);

  env.sendPage({ v: 1, sid: 5, gen: 3, id: 50, t: 'nav.open', sessionId: 's1' });
  await ticks(2);
  let result = env.last('nav.result');
  eq(result.ok, true, 'click nav ok');
  eq(result.method, 'click', 'click method');
  eq(env.last('current').sessionId, 's1', 'current after click');
  ok(events.indexOf('click-s1') >= 0, 'DSH row clicked');

  env.clearOutbox();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 51, t: 'nav.open', sessionId: 's2' });
  await ticks(2);
  eq(workspace.getAttribute('aria-expanded'), 'true', 'collapsed workspace expanded');
  env.advance(500);
  await ticks(4);
  result = env.last('nav.result');
  eq(result.ok, true, 'expand nav ok');
  eq(result.method, 'expand-click', 'expand-click method');
  eq(env.last('current').sessionId, 's2', 'current after expand');
  ok(events.indexOf('click-s2') >= 0, 'expanded row clicked');

  env.clearOutbox();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 52, t: 'nav.open', sessionId: 's3' });
  await ticks(2);
  result = env.last('nav.result');
  eq(result.ok, true, 'reload fallback ok');
  eq(result.method, 'reload', 'reload method');
  eq(env.reloads, 1, 'location reload called');
  eq(env.sandbox.localStorage.getItem('dsh.sessions.current'), '{"sessionId":"s3"}', 'storage holds target');

  // New session creates through unary and then opens the returned id.
  const createdRow = sessionRow('created-7');
  doc.body.appendChild(createdRow);
  env.createValue = { sessionId: 'created-7' };
  env.clearOutbox();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 53, t: 'nav.new', workspaceId: 'w1' });
  await ticks(6);
  const createCall = env.fetchCalls.map(c => JSON.parse(c.body)).find(b => b.method === 'session/create');
  ok(createCall, 'session/create called');
  eq(createCall.payload.args.request.workspaceId, 'w1', 'workspace id passed');
  result = env.last('nav.result');
  eq(result.ok, true, 'new session nav ok');
  eq(result.method, 'click', 'new session click');
  eq(env.last('current').sessionId, 'created-7', 'current created session');

  // Existing local storage replays the current session on hello.
  const env2 = makeEnv();
  env2.boot = null;
  env2.evaluate();
  env2.sandbox.localStorage.setItem('dsh.sessions.current', JSON.stringify({ sessionId: 'stored-1' }));
  env2.sendHandshake();
  env2.sendPage({ v: 1, sid: 5, gen: 3, id: 1, t: 'hello', streams: true, tapFetch: true });
  await ticks(2);
  eq(env2.last('current').sessionId, 'stored-1', 'stored current reported');
});

test('composer.insert execCommand, beforeinput and paste with confirmation', async function () {
  const env = await readyEnv();
  const composer = env.document.createElement('div', { contenteditable: 'true' });
  env.document.body.appendChild(composer);
  composer.focus();
  // execCommand path
  env.execCommandEnabled = true;
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 70, t: 'composer.insert', text: 'سلام' });
  await ticks(2);
  let result = env.last('insert.result');
  eq(result.id, 70, 'exec result echoes id');
  eq(result.ok, true, 'execCommand succeeded');
  eq(result.method, 'execCommand', 'execCommand method');
  eq(composer.innerText, 'سلام', 'text inserted');

  // beforeinput fallback
  const composer2 = env.document.createElement('div', { contenteditable: 'true' });
  composer2.addEventListener('beforeinput', function (e) { composer2.innerText += e.data; });
  env.document.body.appendChild(composer2);
  composer2.focus();
  env.execCommandEnabled = false;
  env.clearOutbox();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 71, t: 'composer.insert', text: 'می\u200cشود' });
  await ticks(2);
  env.advance(30);
  await ticks(2);
  result = env.last('insert.result');
  eq(result.ok, true, 'beforeinput succeeded');
  eq(result.method, 'beforeinput', 'beforeinput method');
  eq(composer2.innerText, 'می\u200cشود', 'beforeinput text');

  // paste fallback
  const composer3 = env.document.createElement('div', { contenteditable: 'true' });
  composer3.addEventListener('paste', function (e) { composer3.innerText += e.clipboardData.getData('text/plain'); });
  env.document.body.appendChild(composer3);
  composer3.focus();
  env.clearOutbox();
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 72, t: 'composer.insert', text: 'line1\nline2' });
  await ticks(2);
  env.advance(30);
  await ticks(2);
  env.advance(30);
  await ticks(2);
  result = env.last('insert.result');
  eq(result.ok, true, 'paste succeeded');
  eq(result.method, 'paste', 'paste method');
  eq(composer3.innerText, 'line1\nline2', 'paste text');

  // No contenteditable target fails so the host can copy to the clipboard.
  const emptyEnv = await readyEnv();
  emptyEnv.sendPage({ v: 1, sid: 5, gen: 3, id: 73, t: 'composer.insert', text: 'x' });
  await ticks(2);
  result = emptyEnv.last('insert.result');
  eq(result.ok, false, 'missing composer fails');
});

test('asset harvest chunks at most 512 KiB UTF-8 and refuses other origins', async function () {
  const env = await readyEnv();
  const ascii = 'A'.repeat(600000);
  const persian = '\u0633'.repeat(300000); // 600,000 UTF-8 bytes
  env.fetchOverride = function (parsed, init, body, reply, makeResponse) {
    if (parsed.pathname === '/prefix/plugins/big.js') {
      return makeResponse(200, null, ascii);
    }
    if (parsed.pathname === '/prefix/plugins/fa.js') {
      return makeResponse(200, null, persian);
    }
    return null;
  };
  env.sendPage({ v: 1, sid: 5, gen: 3, id: 80, t: 'asset.harvest',
    urls: ['plugins/big.js?rev=1', 'plugins/fa.js?rev=1', 'https://other.test/evil.js'] });
  await ticks(20);
  const chunks = env.all('asset.chunk');
  ok(chunks.length >= 3, 'multiple chunks');
  const byUrl = new Map();
  for (const chunk of chunks) {
    ok(chunk.length <= 512 * 1024, 'chunk length cap');
    eq(new TextEncoder().encode(chunk.text).length, chunk.length, 'length is UTF-8 bytes');
    ok(chunk.url === 'plugins/big.js?rev=1' || chunk.url === 'plugins/fa.js?rev=1', 'no cross-origin url');
    const arr = byUrl.get(chunk.url) || [];
    arr.push(chunk);
    byUrl.set(chunk.url, arr);
  }
  for (const url of ['plugins/big.js?rev=1', 'plugins/fa.js?rev=1']) {
    const arr = byUrl.get(url);
    ok(Array.isArray(arr) && arr.length >= 1, 'chunks for ' + url);
    for (let i = 0; i < arr.length; i++) {
      eq(arr[i].seq, i, 'sequence number');
      eq(arr[i].last, i === arr.length - 1, 'last flag');
    }
    const expected = url.indexOf('big') > 0 ? ascii : persian;
    eq(arr.map(c => c.text).join(''), expected, 'reassembled content');
  }
  const fetched = env.fetchCalls.map(c => c.url);
  ok(fetched.some(u => u.indexOf('/prefix/plugins/big.js?rev=1') >= 0), 'relative URL resolved');
  ok(env.fetchCalls.filter(c => c.url.indexOf('/prefix/plugins/big.js') >= 0)[0].cache === 'force-cache', 'force-cache fetch');
  ok(!fetched.some(u => u.indexOf('other.test') >= 0), 'cross-origin harvest refused');
  const logs = env.all('log');
  ok(logs.every(m => Object.keys(m).sort().join(',') === 'code,gen,id,sid,t,v'), 'logs code only');
});

test('port failure lets opener clicks pass through', async function () {
  const env = await readyEnv();
  const opener = env.document.createElement('button', { 'data-sidebar-opener': '' });
  opener.addEventListener('click', function () { env.openerDefaultClicks++; });
  env.document.body.appendChild(opener);
  opener.click();
  eq(env.openerDefaultClicks, 0, 'first click captured');
  env.port.closed = true;
  opener.click();
  eq(env.openerDefaultClicks, 0, 'click that fails to post was captured once');
  opener.click();
  eq(env.openerDefaultClicks, 1, 'later clicks pass through after port failure');
});

(async function () {
  let passed = 0;
  for (const t of tests) {
    await t.fn();
    passed++;
    console.log('ok    ' + t.name);
  }
  console.log(passed + ' bridge tests passed');
})().catch(function (error) {
  console.error('FAIL ' + (error && error.stack ? error.stack : String(error)));
  process.exit(1);
});
'''


def main():
    node = shutil.which("node")
    if not node:
        sys.exit("node is required for dsh_bridge_test.py")
    with tempfile.NamedTemporaryFile("w", suffix=".js", delete=False, encoding="utf-8") as handle:
        handle.write(HARNESS)
        harness = handle.name
    try:
        result = subprocess.run([node, harness, str(SCRIPT)], text=True)
    finally:
        Path(harness).unlink(missing_ok=True)
    sys.exit(result.returncode)


if __name__ == "__main__":
    main()
