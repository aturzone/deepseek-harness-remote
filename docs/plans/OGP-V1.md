# OpenHub Gateway Protocol, version 1 (OGP v1)

Status: **draft for the M5 design gate**, 2026-12-31. **No gateway code exists.** Nothing here is in force until the owner approves the gate (ROADMAP §8). D-93 allows this text and throwaway spikes now; product code waits for M5.

**The sealed channel (§4) is a design, not a proven one.** It needs test vectors, a second implementation and a second reader. Until it works, no path through a tunnel or relay is offered (D-113).

How to read it:

- **[P]** marks a number or rule proposed here. It may change at the gate.
- A number without **[P]** is fixed by the document named next to it.
- **[V]**, **[I]** and **[U]** have the meaning of ARCHITECTURE.
- "Must" binds both sides. "Phone" is `core/adapter/gateway/`, "gateway" is `openhubd`.

## 1. Scope

OGP v1 connects one phone to one `openhubd` on a computer of the same user (D-03, ADAPTERS §6). One gateway is one source and can carry several harnesses.

**Not in v1:**

| Not here | Where |
| --- | --- |
| TLS inside `openhubd` | A tunnel or reverse proxy (D-12) |
| Links between computers | Their own sealed protocol (REPORT §9.11, D-100) |
| Agent messages, spaces, flows | Names are reserved in §6.4; a later text defines them |
| Push format | ADAPTERS §5.4 |
| Several users of one gateway | Not planned. A gateway serves the user who runs it |
| Browser clients | Refused (§2.4) |
| Uploading a command line, a path of a connector or an environment value | Forbidden (SECURITY §11) |

## 2. Transport

| Item | Rule |
| --- | --- |
| Socket | One WebSocket (RFC 6455) for events and commands, HTTP/1.1 for files (ADAPTERS §6) |
| Bind | Loopback by default. Another address needs an explicit setting on the computer (SECURITY §11) |
| Sealing | OGP is sealed end to end on **every** path, loopback and home network included (§4, D-113). There is no unsealed mode and no switch for one |
| TLS | Stays as an outer layer on every public path, by the tunnel or proxy (D-12), checked by Android as always (SECURITY §5). Cleartext outside only in the private ranges of D-17 |
| Extensions | None. No `permessage-deflate`: the phone's socket refuses extensions **[V, `net/WebSocket.java`]** |
| Redirects | The gateway never sends one |
| Secrets | Never in a URL (SECURITY §5), and never outside the sealed channel |

**Two ports, never one for both:**

| Port | Open | Accepts |
| --- | --- | --- |
| Local, `127.0.0.1:<a>` | Always | The names of loopback only |
| Tunnel, `127.0.0.1:<b>` | Only while the user has a tunnel or proxy path on | The exact names of that path only |

- Both serve only the endpoints of §2.1. `openhubd mcp` and the admin commands use a Unix socket and are on neither port.
- A tunnel is pointed at the tunnel port and at nothing else. The phone cannot choose a port or turn a tunnel on.
- **A loopback peer is not a trusted peer.** Behind a tunnel every remote client arrives from `127.0.0.1`. No right, limit or exception may depend on the peer address. `X-Forwarded-For` and similar headers are ignored.

### 2.1 HTTP endpoints

| Endpoint | Before it does anything | Purpose |
| --- | --- | --- |
| `GET /v1/ws` | Handshake of §4.3 | The WebSocket. Pairing runs in it too |
| `GET`, `PUT /v1/files` | One-use ticket from the channel | One sealed file transfer (§4.7) |

- Everything else gets `404` with an empty body. **No answer outside the channel names the product, version, computer or user.** There is no open "hello" endpoint: the handshake shows which computer answers, before any credential is sent (D-61).
- `GET` never changes anything.
- Every answer has `Cache-Control: no-store` and `X-Content-Type-Options: nosniff`. No answer has a CORS header.

### 2.2 Version negotiation

1. The major version is in the path (`/v1`) and in the subprotocol `ogp.v1`. The phone offers all it knows. The gateway selects the highest that both know, or answers `426`.
2. Both the offer and the choice go into the handshake (§4.3). If a middle changes them, the handshake fails. With no common version the phone reports `incompatible` with both versions (ADAPTERS §11).
3. The phone stores the highest major version seen for a source. A lower one later is refused until the user pairs again. This stops a downgrade (REPORT §12, T-13).
4. Inside a major version, additions are announced by name in `features` (§4.10). A side uses a feature only when the other side named it.
5. Unknown fields are ignored. An unknown event type is counted and skipped. An unknown command is answered with `unsupported`.

### 2.3 Order of checks

The gateway checks in this order and stops at the first failure:

1. `Host` is allowed on this port, else `421`.
2. No browser headers, else `403`.
3. Header size, method and path, else `400`, `404` or `405`.
4. Upgrade and subprotocol, else `426`; for files the ticket, else `403`.
5. Handshake (§4.3), else close with `4401`.
6. Token in the sealed `hello` (§4.10), else `bye` and close with `4401`. On a pairing connection: `pair.redeem` instead (§4.6).

### 2.4 Host and Origin

| Check | Rule |
| --- | --- |
| `Host`, local port | Exactly `127.0.0.1:<a>`, `localhost:<a>` or `[::1]:<a>` |
| `Host`, tunnel port | Exactly a name that the user added on the computer. Never a loopback name |
| Comparing | Without case, never by suffix or wildcard. Two `Host` headers are refused |
| `Origin` | A request that has one is refused, whatever its value, `null` included. The phone never sends one |
| `Sec-Fetch-Site`, `Sec-Fetch-Mode` | A request that has one is refused |
| `Access-Control-Request-*` | Refused, and no CORS header is given |

An address on the home network, when the user turned it on, has its own list with that address only.

## 3. Frames

One frame is one JSON object in UTF-8. It is sealed (§4.5) and sent as one WebSocket **binary** message. A text message closes the connection with `4400`.

### 3.1 Fields

| Field | Type | In | Meaning |
| --- | --- | --- | --- |
| `v` | integer | All | `1` |
| `t` | string, 1–64 of `a-z 0-9 . _` | All | Type |
| `id` | string, 22 characters of base64url | All | 128 random bits, made by the sender |
| `re` | string | Answers | `id` of the command that is answered |
| `stream` | string, up to 128 bytes | Events | Stream name (§5.1) |
| `epoch` | string, up to 32 bytes | Events | Generation of the stream's log |
| `seq` | integer, 1 to 2^53 − 1 | Events | Number in this stream and epoch |
| `from` | integer | Events, optional | First number that this event covers (§6.2) |
| `at` | integer | Events | Milliseconds since 1970, clock of the gateway. For display only |
| `body` | object | All | Content by type |

A frame with `stream` must also have `epoch`, `seq` and `at`.

### 3.2 Limits

| Limit | Value | Reason |
| --- | --- | --- |
| Frame before sealing, each direction | 65,519 bytes | A Noise message has at most 65,535 bytes, 16 of them the tag. One bridge frame holds it (256 KiB, ARCHITECTURE §5) |
| Nesting | 16 levels **[P]** | |
| Array | 1,000 entries **[P]** | Longer lists are paged |
| HTTP header block | 8 KiB **[P]** | |
| File | 256 MiB **[P]**, from REPORT §9.5 | |
| Connections of a device | 2 **[P]** | A new one and an old one that is not closed yet |
| Devices | 16 **[P]** | |
| Connections without a finished handshake | 16 for each port, 5 s each **[P]** | |
| Handshakes | 10 per second for each port **[P]** | Each costs four key agreements |

### 3.3 Strictness

- Refused as `bad_frame`: invalid UTF-8, a duplicate key, a missing or mistyped required field, `NaN`, a number outside the integer range.
- There are no floating-point values. Money and shares are strings or whole numbers of a named unit.
- Text that is longer than a frame is never cut silently. It is split into events, sent in parts, or marked with its full size in bytes.
- Bytes that need not be UTF-8, such as terminal output, are base64 in a field ending in `_b64`.

## 4. Sealed channel

**Proposal. No part of it is reviewed.** Before it ships it needs published test vectors, a second independent implementation in the tests, and a reading by a second person who knows such protocols. D-100 sets the same condition for links between computers. **Until then no path through a tunnel or relay is offered, not even as an experiment in the app** (D-113).

### 4.1 Why TLS and a token are not enough

TLS proves "a certificate for this name". The operator of a tunnel controls the domain and could get a second certificate (OPENTUNNEL report, §3 **[I]**). It could then read the traffic, take a bearer token and use it. So the phone checks the computer itself, by a key it got from the screen of that computer.

### 4.2 Keys

| Key | Made | Kept | Known to |
| --- | --- | --- | --- |
| Gateway key, X25519, static | At the first start of `openhubd` | On the computer, mode `0600` | The public half: every paired phone, from the QR code |
| Device key, X25519, static | By the phone, a new one for each gateway | Private half sealed in the vault (SECURITY §4) | The public half: that gateway |
| Ephemeral keys, X25519 | By both, for each connection | Memory only, wiped after the handshake | The public halves are sent in clear |

- **The QR code carries the whole public key of the gateway**, 32 bytes or 43 characters. That is better than a fingerprint: the phone needs the key for the first message and never takes one from the network.
- The **fingerprint** is for people: the first 80 bits of SHA-256 of the public key, as 16 characters in four groups. `openhubd status` and the Source screen show it.
- The pairing code proves nothing about the gateway. It only proves that the phone saw the screen.
- One device key for each gateway, so that two gateways cannot tell that they serve the same phone.
- This key is separate from the Ed25519 key of a computer (D-94). Whether the second signs the first is E-8.

### 4.3 Handshake

`Noise_IK_25519_ChaChaPoly_SHA256`, the pattern IK of the Noise Protocol Framework, unchanged. The phone starts.

```text
gateway public key is known to the phone before (QR)
→  e, es, s, ss        96 bytes     the device's public key travels sealed
←  e, ee, se           48 bytes     only the holder of the gateway key can make this
```

- Both are WebSocket binary messages with an empty Noise payload.
- The prologue is `openhub-ogp-1`, one zero byte, then the subprotocols offered, in order, and the one chosen. Each has its length as u16, big endian, in front.
- An all-zero result of a key agreement ends the handshake.
- **Why IK:** the phone already has the gateway key, one exchange is enough, and an observer does not see which device connects. XX would send the gateway key over the network and add half a round trip. NK would not prove the device.
- **Message 1 can be replayed**, and it has no forward secrecy. So it carries no content, and it changes nothing: no older connection is closed, no time of last use is written. The device counts as proven only when its first sealed frame opens.
- A message 1 that does not open, and a device key that is not paired while no pairing is open, get the same end: `4401`, without a message 2.
- **Without a message 2 that opens, the phone sends nothing more.** It cannot tell why: another computer answers, the computer has a new key, or it no longer knows this phone. It says so in one sentence: "This is not the computer you paired, or it has removed this phone." There is no "continue". It may try another address of the same source, never without the check.

### 4.4 What exists

| Part | Blood 0.0.25, `std.crypto` | Android |
| --- | --- | --- |
| X25519 | `x25519_public`, `x25519_shared`. Its source says constant time; nobody has audited it | Not needed in Java |
| ChaCha20-Poly1305 | `chacha20_poly1305_seal`, `_open` | Not needed in Java |
| SHA-256, HMAC, HKDF | `sha256`, `hmac_sha256`, `hkdf_sha256_*` | Not needed in Java |
| Noise state machine | **None.** `pkg/noise` is image noise. We must write it | – |
| Random bytes | `std.sys.Random` on the computer | `vault.random`, up to 64 bytes (ARCHITECTURE §5.4). Exists |
| Keeping the device key | – | `vault.seal`, `vault.open` with AES-256-GCM and a Keystore key. Exists |
| Speed and correctness of these functions in Blood on an arm64 phone | – | **[U]** |
| X25519 inside the Android Keystore | – | **[U]** |
| Wiping a buffer in Blood on the phone | `Wipe`, `Secret` exist | **[U]** (SECURITY §4) |

- The phone runs the handshake in Blood, in `core/adapter/gateway/`. Protocol belongs there (I-3, D-07), and Java needs no new op.
- **Tried on the host:** a throwaway program did both messages and one frame in Blood 0.0.25, and Python with the `cryptography` package computed the same bytes apart (GATEWAY-SPIKE §3). A wrong pinned key was refused. Both programs have the same author and no published Noise vector was used. This shows that the parts fit. It is not a review.
- Blood marks its cryptography as unaudited and not for production. D-12 avoids Blood's TLS for that reason. Here it is the inner of two layers on a public path, but on the home network it is the only one.

### 4.5 Counters and new keys

- After the handshake each direction has its own key and a counter from 0. The counter is the nonce. It is not sent, because a WebSocket keeps the order.
- A frame that does not open ends the connection at once. A frame that was changed, repeated, left out or moved therefore ends it. Nothing is skipped or tried again.
- After every 65,536 frames in one direction **[P]** both sides apply the Noise function `Rekey` to that key. No message is needed. The counter goes on and is not set back, as Noise has it. Old keys are wiped. This protects frames of the past. It does not heal a key that was stolen.
- After 24 hours **[P]** the gateway ends the connection with `1001` and the phone makes a new one with fresh ephemeral keys. Resume (§5.3) makes this cheap. This does heal.
- Keys are never kept over a connection. There is no session ticket and no data in the first message.

Close codes of a WebSocket travel in clear and can be faked. So the gateway sends its reason first as a sealed frame `bye` with a `code` of §11. **A close without `bye` is a hint only.** The phone then keeps its credential and says that the computer did not accept the connection.

### 4.6 Pairing in the channel

There is no `/v1/pair`. While a pairing is open, a handshake with an unknown device key is completed. On that connection the gateway accepts one frame type only, `pair.redeem`. The code is thus sealed for the gateway whose key was on the screen, also through a tunnel. The steps are in §8.1.

### 4.7 Files

Files go by HTTP next to the socket, so that a large one does not hold back an approval.

1. The phone sends `file.get` or `file.put` in the channel, with SHA-256 and size.
2. The gateway answers with a random **ticket** (128 bits), a random key (256 bits) and the number of parts. Both are for **one** HTTP request, for this device, and end after 60 s unused **[P]**.
3. The request goes to `/v1/files` with the ticket in the header `OGP-Ticket`. The path does not name the file. A hash in clear would tell a middle which known file it is.
4. The body is a row of parts of 256 KiB (REPORT §9.11), each sealed with ChaCha20-Poly1305. Nonce: four zero bytes and the part number as u64, little endian. Associated data: `ogp1-file`, one zero byte, the ticket, `get` or `put`, part number, number of parts and full size, each number as u64, big endian.
5. The receiver checks every part, then the count, the size and the SHA-256 of the whole. Only then does the file exist.

A transfer that broke continues with a **new** ticket and key and a first part. A key is never used for a second request, because the file might have changed between them, and one nonce for two contents breaks the cipher. A stolen ticket without the key gives only sealed bytes or a failed upload.

### 4.8 Change and loss of keys

| Event | What happens |
| --- | --- |
| Gateway key lost, or `openhubd` set up anew | No handshake succeeds any more, and every phone shows the sentence of §4.3. The user pairs again with a new QR code. Cache and drafts stay |
| Gateway key replaced on purpose | `openhubd key renew` says that all phones must pair again, and asks. Version 1 has no silent change inside the channel, because whoever stole the old key could also announce a new one |
| Gateway key **stolen** | The thief can pose as the computer. Recorded traffic stays closed, and posing as a phone stays impossible. Recordings do show which device connected. Remedy: `key renew` |
| Device key lost (vault key lost, new phone) | Pair again. The old device stays listed until it is revoked |
| Device key stolen | Revoke. The thief also needs the token, and a token that was rotated shows the theft (§8.3) |
| Computer restored from a backup, or cloned | Two computers with one key look the same. The clone must run `key renew` |

### 4.9 What a middle sees

| Path | Sees |
| --- | --- |
| Operator of a tunnel or relay, TLS intact | Names, addresses of both sides, times, sizes |
| The same with its own certificate, or a proxy that ends TLS | Also: method, path, `Host`, subprotocol, both ephemeral keys, tickets, close codes. **No frame, device, token, code or file content** |
| Listener on a plain home network | The same as the line above |

- It can cut, delay and block. It cannot read, change, repeat or add a frame.
- It can guess from times and sizes: when an agent works, how much it writes, and that an approval may be open, because `beat` runs then (§9.4). Version 1 has no padding.

### 4.10 Hello and welcome

The first sealed frame in each direction settles the rest. Nothing else is accepted before it, except on a pairing connection (§4.6): that one has no `hello` and ends after `pair.done`, and the phone connects again. Without `hello` the gateway closes after 5 s **[P]** with `4408`.

```json
{"v":1,"t":"hello","id":"…","body":{
  "token":"<device token>","app":"0.0.14","mode":"open",
  "features":["replay","credit"],"credit":524288}}
```

```json
{"v":1,"t":"welcome","id":"…","re":"…","body":{
  "conn":"<random id of this connection>","device":"<device id>",
  "scopes":["view","act","approve"],"features":["replay","credit"],
  "ping_ms":25000,"credit":262144,
  "harnesses":[{"id":"…","name":"…","tier":"acp","capabilities":["history","approvals"]}]}}
```

- **The device key and the token must belong to the same device.** Either one alone is refused. The key proves the phone and cannot be taken by a middle. The token is what scopes, rotation and revoking work on, as SECURITY §11 has it.
- `mode` is `open` (app in front) or `link` (background, D-06). `link` allows only the stream `attention`.
- `capabilities` uses the names of ADAPTERS §10. A PTY harness never lists `approvals`.
- A change of `scopes` or `harnesses` is sent as an event on `attention`.

## 5. Streams and resume

### 5.1 Streams

| Stream | Content | Replay |
| --- | --- | --- |
| `attention` | Session index, open requests, state of harnesses. Light, for Hub and Link mode | Yes |
| `session/<id>` | Blocks, deltas and turns of one session | Yes |
| `terminal/<id>` | Output | No. Never stored (ARCHITECTURE §8) |

A phone subscribes to `attention` and to the sessions on the screen, not to everything (PERFORMANCE §4).

### 5.2 Numbers

- `seq` starts at 1 in every epoch and grows by exactly 1 per event of a stream.
- `epoch` is random. It changes when the gateway cannot continue its numbers, for example after lost or damaged storage. Numbers of different epochs are never compared.
- There is no order between streams.
- The phone keeps `last` for every stream. For each event:

| Case | Action |
| --- | --- |
| `(from or seq) = last + 1` | Apply, then `last = seq` |
| `seq ≤ last` | Already known. Ignore |
| Anything else | Gap. Apply nothing, subscribe again with `after = last` |

`last` moves only after the event is applied and is stored together with its effect.

### 5.3 Subscribe and resume

```json
{"v":1,"t":"sub","id":"…","body":{"stream":"session/s1","epoch":"e7","after":4182}}
{"v":1,"t":"sub.ok","id":"…","re":"…","body":{"stream":"session/s1","epoch":"e7","mode":"replay","next":4183}}
```

| `mode` | When | What follows |
| --- | --- | --- |
| `replay` | Epoch matches and `after + 1` is still in the log | The missing events, then live ones, without a gap |
| `snapshot` | No `after`, another epoch, or the window was exceeded | `snap.begin`, `snap.part`…, `snap.end` with `seq`, then live events from `seq + 1` |

`unsub` ends a subscription. `after` larger than the newest number is a wrong client or a restored backup and gives a snapshot.

### 5.4 The replay window

The gateway keeps per stream the newest **2,000 events, 2 MiB or 15 minutes**, whichever is reached first **[P]**. The window is a cache. It is not the transcript and not an audit log.

**When it is exceeded:**

1. `sub.ok` says `mode: "snapshot"` and `reason`: `window`, `epoch` or `first`.
2. The phone keeps its cached content on the screen with its age (I-10).
3. It collects the parts aside. At `snap.end` it replaces the old state at once and merges by stable id (ARCHITECTURE §7).
4. A snapshot that does not reach its end is thrown away. The phone starts again.
5. A snapshot holds the state now. Passed intermediate steps are gone, and nothing claims to show them.
6. If the harness cannot give older history, the snapshot has `complete: false` and the time it starts at. The phone shows that line.
7. Requests in a snapshot are the only open ones. A request that the phone had and the snapshot lacks is closed, never assumed allowed.

## 6. Flow control

### 6.1 Credit

TCP alone would let one loud session hold back an approval. So events use credit in bytes, for the whole connection.

- Each side states in `hello` or `welcome` how many bytes of sealed frames it takes. `{"t":"credit","body":{"add":n}}` gives more, after the receiver has handled the data. The phone starts with 512 KiB **[P]**, half of what Java holds before it stops reading (1 MiB, ARCHITECTURE §5.3).
- Without credit the gateway sends no event and no snapshot part.
- Answers, `beat`, `credit`, `sub.reset` and the opening or closing of requests need no credit. At most 256 KiB of them may wait **[P]**; more closes with `4429`.
- `attention` goes before `session/*`, and `session/*` before `terminal/*`.

### 6.2 A slow phone

| Step | Rule |
| --- | --- |
| Merge | Waiting text deltas of one block become one event with `from` and `seq`. The text is the same. PERFORMANCE P-6 needs one update per frame, not one per token |
| Drop | A stream with more than 1 MiB waiting **[P]** is dropped: the gateway sends `sub.reset` with the reason and forgets the queue. The phone subscribes again |
| Never | Drop single events, or slow the agent because a phone is slow |

### 6.3 A loud phone

- At most 16 commands without a final result per device **[P]**; more gets `busy`.
- At most 20 commands per second **[P]**; more gets `rate_limited` with `retry_ms`.
- Terminal input counts in bytes against the gateway's credit.

### 6.4 Command types

| Type | Scope |
| --- | --- |
| `sub`, `unsub`, `credit`, `cmd.state`, `history`, `request.text` | `view` |
| `session.create`, `session.prompt`, `session.cancel`, `session.rename` | `act` |
| `request.answer` | `approve` |
| `terminal.open`, `terminal.input`, `terminal.stop` | `terminal` |
| `item.change` | `change` |
| `file.get` | `view` |
| `file.put` | `act` |
| `token.rotate` | Any |
| `pair.redeem` | None. Only in an open pairing (§4.6) |

Reserved for later texts: `mesh.`, `grants.`, `space.`, `flow.`, `node.` (REPORT §9.13). Every other neutral command of ADAPTERS §2 gets a type at the gate, with its fixture.

## 7. Commands

### 7.1 One effect

The key of a command is the pair of device and `id`. Before acting, the gateway writes the key, a SHA-256 of `t` and `body`, and the state to disk.

| Repeat | Answer |
| --- | --- |
| Same `id`, same content | The stored state. Nothing runs again |
| Same `id`, other content | `id_conflict` |

Records are kept for 24 hours **[P]**. They hold the hash and the state, not the content.

### 7.2 States

```text
received ─► accepted ─► done | failed | refused
                └─────► unknown ─► done | failed   (only by evidence of the harness)
```

- `accepted` means that the gateway has stored the command. It does not mean that the harness has it.
- `done` means that the harness confirmed it. For a prompt: it was taken, not finished.
- `refused` means that nothing happened.
- **`unknown`** means that the command was handed over and no confirmation came: the gateway or the harness stopped in between. The gateway asks the harness by the client id if the harness supports that. Otherwise the state stays `unknown`. **It never repeats the command by itself** (D-95).

**On the wire.** Each change of state is one frame `cmd` with `re` and `body: {"state":"…","code":"…","result":{…}}`. `code` is one of §11 and stands only with `failed` and `refused`. `result` depends on the command; for `session.create` it is `{"session":"…"}`. The answer to `cmd.state` has the same form.

**Still open, and it blocks the gate:** the fields of `history`, `request.text`, `file.get`, `file.put`, `bye`, `beat`, `pair.wait` and `pair.done`. Their purpose is in this text, their form is not.

### 7.3 After a lost connection

A command without an answer is not repeated automatically. The phone asks with `cmd.state` and the old `id`:

| Answer | Phone |
| --- | --- |
| A state | Shows it |
| `never_seen` | "Not sent." The draft is still there (D-46). The user may press again |
| `unknown` | "Outcome unknown." The user looks and decides |
| `expired` | The record is older than 24 hours or was lost. Shown as unknown |

**A late frame must not become a surprise.** The old socket may still hold the command when the phone asks. So the answer `never_seen` first stores the `id` as refused. If the command arrives afterwards, it is refused.

Nothing is queued on the phone to be sent later (D-46). A press after a failure is a new command with a new `id`.

## 8. Pairing and tokens

### 8.1 Pairing

1. The user runs `openhubd pair` on the computer. Only this opens pairing. No request from the network can.
2. The terminal shows a QR code and the same content as text: `{"ogp":1,"key":"<public key of the gateway>","code":"XXXX-XXXX-XXXX-XXXX","urls":["…"]}`.
3. The phone reads it only in its scanner or by a tap on paste. It shows the host and the fingerprint of the key first. An `openhub://` link never pairs (SECURITY §6).
4. The phone stores the key, makes a device key and tries the addresses with the handshake of §4.3, without the code. The first one where it succeeds is the computer.
5. The phone sends the code once, on that connection only: `pair.redeem` with `code` and `name`. A correct code is used up from here on, whatever follows.
6. The gateway checks the code and answers `pair.wait`. The computer shows six digits, and **the phone shows its own only after `pair.wait` has opened**. A phone whose code was used by somebody else therefore shows none. The digits are the first 8 bytes of SHA-256 over `ogp1-digits`, one zero byte and the handshake hash, as u64, big endian, modulo 1,000,000. The user compares them and confirms on the computer **[P]**. The handshake hash is made of what can be seen on the way, so the digits alone could be matched by trying; the order of these steps is what stops that.
7. `pair.done` carries the device token. Without a confirmation in 60 s **[P]** no token is made and the device key is forgotten.

A QR code that somebody else made leads to somebody else's computer. The phone cannot notice that. The code is to be scanned from the user's own screen.

| Protection | Rule |
| --- | --- |
| Lifetime | 5 minutes (ADAPTERS §6). It also ends when the command ends or the gateway restarts |
| Strength | 16 characters of a 32-letter alphabet, 80 random bits **[P]** |
| Guessing | 5 wrong codes in total end the pairing **[P]**. The count is not per address (§2). Only someone who knows the gateway key, so who saw a QR code, can try at all. While a pairing is open, at most 10 handshakes with unknown device keys are completed; the next one ends the pairing **[P]** |
| Replay | One use. The first correct code consumes it before the answer is written |
| On the way | Sealed for the pinned gateway key (§4.6) |
| At rest | Only in memory, as SHA-256, compared in constant time |
| One at a time | A new `openhubd pair` ends the old code |
| Lost answer | The phone does not retry the code (SECURITY §6). The user pairs again. A token never used is removed after 10 minutes **[P]** |
| Answers | A wrong code gives `code_invalid`, a right one that was just used or ended gives `code_expired`. When no pairing is open the handshake itself fails (§4.3), and the phone suggests a new QR code |

### 8.2 Device tokens

| Topic | Rule |
| --- | --- |
| Form | `ogp1_` and 256 random bits in base64url. The fixed prefix lets a secret guard find it |
| On the computer | SHA-256 of the token, public device key, device id, name, scopes, times of creation and last use. File mode `0600`. The token is random, so a slow password hash adds nothing |
| On the phone | Sealed in the vault, with the private device key (SECURITY §4) |
| On the way | Only inside the channel. **Not enough alone**: the device key must fit (§4.10) |
| Lifetime | Ends after 90 days without use **[P]** |
| Logs | Device id only, never the token (SECURITY §12) |

**Scopes** are given on the computer. The phone cannot widen its own.

| Scope | Allows | At pairing |
| --- | --- | --- |
| `view` | Read sessions and requests | On |
| `act` | Prompt, stop, create | On |
| `approve` | Answer requests | On **[P]** |
| `terminal` | Terminals | Off (SECURITY §14.7) |
| `change` | Change tools, files and settings | Off (SECURITY §14.0) |

The switches on the phone (D-47, D-50) stay in addition. Both must allow it.

### 8.3 Rotation

1. The phone sends `token.rotate` every 30 days **[P]** or when the user asks.
2. The gateway stores the hash of a new token next to the old one and answers with it.
3. The old token ends when the new one is first used, or the new one ends unused after 10 minutes. The phone keeps both until a `welcome` has answered the new one. It tries the new one first, and the old one only after `unauthorized`. So neither a lost answer nor a lost connection locks anybody out.
4. An old token that is used after its end is refused. The computer and the user's other phones are told, because two holders of one token are a sign of theft.

### 8.4 Revoking

`openhubd devices` lists devices; `openhubd revoke <device>` ends one. In this order:

1. The removal is written to disk.
2. Commands of the device that were not handed to a harness are refused.
3. **Every open WebSocket of the device gets `bye` and is closed with `4401`** and every HTTP transfer is cut. The gateway does not wait for the phone.
4. Its device key, subscriptions, waiting events, file tickets and push route are deleted.

The scope is checked again for each command, not only at the upgrade, so a change of scope works at once. Revoking does not undo what a harness already received, and does not erase what the phone has already stored. `openhubd` says both.

## 9. Approvals

I-8, SECURITY §7 and D-97 apply in full. This part says what the wire must carry.

### 9.1 The request

```json
{"id":"rq_1","rev":1,"kind":"approval","session":"s1",
 "source":{"harness":"h1","agent":"main","tool":"shell"},
 "cwd":"/home/u/app","exact":true,
 "action":{"form":"command","text":"rm -rf build","bytes":12},
 "digest":"78a83328…8c8b",
 "options":[{"id":"once","effect":"allow_once"},{"id":"no","effect":"deny"}]}
```

| Field | Rule |
| --- | --- |
| `kind` | `approval` from a harness; `question`; `agent_ask` from `request_approval` of an MCP client. The last is the agent's own claim and unlocks nothing (D-14, ADAPTERS §9) |
| `exact` | `true` only when the harness gave the complete action. Otherwise the phone offers no Allow |
| `action.text` | The bytes that the harness gave. Not trimmed, not normalised, not translated. Hidden characters stay; the phone makes them visible (SECURITY §7.2) |
| `action.bytes` | Full length in bytes. If it differs from what the phone holds, Allow stays off |
| `options` | From the harness. `effect` is `allow_once`, `allow_wider` with `reach`, or `deny`. An option whose reach is unknown is not offered |
| `rev` | Grows when anything changes. An answer to an older one is refused |

A summary written by an agent or model may be sent apart as `note`. It is labelled and never stands in place of the action.

### 9.2 Digest

SHA-256 over the bytes `ogp1-action` and one zero byte, then for each of `id`, `rev` in decimal, `kind`, `session`, `source.harness`, `source.agent`, `source.tool`, `cwd` and the full action text: the length in bytes as u32, big endian, then the UTF-8 bytes. A field that the harness did not give counts as empty, with the length 0.

The phone computes it from the text it shows and sends it with the answer. The gateway compares it with the action it holds. **The digest proves that both mean the same action, source and folder (I-8). It does not prove who sent it.**

### 9.3 Long actions

| Size | Rule |
| --- | --- |
| The whole request fits in one frame (§3.2) | In the frame |
| Up to 1 MiB **[P]** | `text` is absent and `in_parts` is `true`. The phone asks with `request.text` for `rev` and gets the text in numbered parts in the channel. Allow stays off until all bytes are there, the digest matches and the text was shown to its end |
| Larger, or not UTF-8 | `exact` is `false`, with the size and the reason. Deny is possible; Allow happens on the computer |

### 9.4 The answer

```json
{"v":1,"t":"request.answer","id":"…","body":{
  "request":"rq_1","rev":1,"option":"once","digest":"78a83328…8c8b",
  "conn":"<from welcome>","beat":118}}
```

The gateway accepts it only when **all** of this holds at that moment:

1. The device has the scope `approve`.
2. The request is open in the harness, with the same `rev` and `digest`.
3. `conn` is this connection.
4. `beat` was sent on this connection at most 25 s ago **[P]**, by the gateway's clock.

- **No answering offline or later.** Points 3 and 4 refuse an answer that waited in a buffer. The phone stores no answer and never sends one again after a reconnect. It shows the request again, and the user presses again.
- While an approval is open and the app is in front, the gateway sends `beat` with a growing number every 10 s **[P]**. With none open it sends none (I-12). A new or reopened card needs one `beat` before Allow works.
- The first valid answer wins. All other phones and the computer get `request.closed` with who and what. A second answer gets `closed`.
- The end of a request, a timeout, a crash or a revoked phone is never an Allow (SECURITY §7.6).
- If the harness does not confirm the answer, the state is `unknown` (§7.2). The phone says so and does not show "Allowed".
- One command answers one request. There is no "allow all".

## 10. Heartbeats

| Item | Rule |
| --- | --- |
| Ping | WebSocket ping by the gateway. Java answers it without waking Blood **[V]** |
| App in front | Every 25 s **[P]** |
| Link mode | Starts at 60 s and may grow to 240 s **[P]**: the longest that the connection survives (PERFORMANCE §6). P-12 decides |
| Lost | No byte for two intervals and 5 s **[P]**. Either side closes |
| `ping_ms` | Given in `welcome`. The phone sets the silence allowed on its socket from it |
| Reconnect | Backoff 1 s to 60 s with jitter, at once when the network returns (ARCHITECTURE §7) |

A ping proves a connection. It does not prove that a harness lives. The state of harnesses comes on `attention`.

## 11. Errors

An error answers a command, inside the channel: `{"t":"err","re":"…","body":{"code":"…","retry_ms":0,"note":"…"}}`. `note` is one short line without path, command or secret. The phone picks its own text by `code`.

| Code | HTTP or close | Meaning | Repeat? | Class in ADAPTERS §11 |
| --- | --- | --- | --- | --- |
| `bad_frame` | 400, `4400` | Not readable or against §3 | No | `protocol` |
| `too_large` | 413, `1009` | Over a limit | No | `refused` |
| `wrong_key` | `4401` without message 2, or seen by the phone alone | The handshake did not succeed (§4.3) | No, pair again | None fits. `certificate` until a class is added |
| `bad_host` | 421 | Name not in the list | No | `not_this_server` |
| `browser` | 403 | A browser header was there | No | `forbidden` |
| `unauthorized` | `4401` | Device key or token wrong, ended or revoked | No, sign in | `expired_sign_in` |
| `code_invalid` | – | Code wrong | No | `refused` |
| `code_expired` | – | Code old or used | New code | `expired_code` |
| `bad_ticket` | 403 | File ticket unknown, used or old | New ticket | `refused` |
| `version` | 426, `4426` | No common version | No | `incompatible` |
| `no_hello` | `4408` | No `hello` in time | Yes | `unreachable` |
| `scope` | – | The device may not do this | No | `switched_off` |
| `unsupported` | – | The gateway or harness cannot do this | No | `refused` |
| `not_found` | 404 | No such session, request or file | No | `refused` |
| `closed` | – | The request was already answered or ended | No | `changed` |
| `changed` | 409 | Another `rev` or `digest` | After reading | `changed` |
| `stale_answer` | – | `conn` or `beat` too old | After a new look | `changed` |
| `id_conflict` | – | Same `id`, other content | No | `protocol` |
| `busy` | 503 | Too many open commands | Later | `rate_limited` |
| `rate_limited` | 429, `4429` | Too fast, or the phone took nothing | After `retry_ms` | `rate_limited` |
| `harness_down` | – | The agent program does not run | No | `broken` |
| `harness_sign_in` | – | The agent needs a sign-in on the computer | No | `refused` |
| `internal` | 500, `1011` | Fault of the gateway | Later | `broken` |

"Repeat" is about the user or a new connection. No command is repeated by itself. `unknown` is a state, not an error (§7.2). A normal stop closes with `1001`.

## 12. Threat model

SECURITY §1 and REPORT §12 apply. This adds the gateway.

| # | Attacker | Measure | What remains |
| --- | --- | --- | --- |
| G-1 | A web page in a browser on the computer calls `127.0.0.1` with `fetch`, a form or an image (CSRF) | `Origin` and `Sec-Fetch-*` are refused. `GET` changes nothing. No cookie, no CORS header. Nothing happens without the handshake, and the page has no device key | The page can learn that something listens on the port |
| G-2 | The same page opens a **WebSocket**. Browsers allow that across origins | Browsers always send `Origin` there: `403`. Without it the handshake would still fail | As G-1 |
| G-3 | **DNS rebinding**: the page's own name now points to `127.0.0.1`, so the page counts as same origin | `Host` must be in the exact list of the port: `421`. No wildcard, no suffix. Then the handshake | – |
| G-4 | Somebody guesses the pairing code | The gateway key is needed first. Then 80 bits, 5 tries, only while `openhubd pair` runs | Someone who saw the QR code can end the pairing |
| G-5 | Someone photographs the QR code | One use, 5 minutes, six digits that a phone shows only when its own code was taken (§8.1), confirmed on the computer | The user confirms without looking |
| G-6 | **Replay** of recorded bytes | Fresh keys and a counter for each connection. A repeated message 1 leads to nothing (§4.3). `id` once per device; `conn` and `beat` for approvals | – |
| G-7 | A listener, or a machine in the middle, on a plain home network | The sealed channel and the pinned key | Times and sizes. No second layer: a fault in our channel shows everything there |
| G-8 | **A stolen phone** | App lock, sealed key and token, revoke with closing of open connections, scopes, expiry without use | An unlocked open app until it is revoked. Cached text on the phone |
| G-9 | **Another user of the same computer** | Loopback is open to all local users, so everything needs the handshake. Files `0600`, folder `0700`. Admin commands use a Unix socket with mode `0600` and a check of the peer's user id | They see that the port is open and can use up its connections. They can take the port while the gateway is off; the phone then refuses them, because they lack the gateway key |
| G-10 | **A malicious agent on the same computer**, same user | Agents get only named environment keys (SECURITY §11), never a key or token. Agents cannot answer requests (D-97). Each new device is shown on all paired phones | **No protection.** See §12.1 |
| G-11 | Text of an agent that looks like an approval | `agent_ask` is another kind and card. The action comes only from the harness | A person can still be persuaded |
| G-12 | The operator of a tunnel or proxy, also with a second certificate for the name | The phone pins the gateway key from the screen. Frames and files are sealed inside TLS. No "continue" when the key is wrong | Addresses, times, sizes, and blocking (§4.9). The user is told before a tunnel is turned on |
| G-13 | Too much traffic | Limits of §3.2 and §6, for all devices together | Through a tunnel, clients cannot be told apart before the handshake. Whoever knows the address can keep the phone out |
| G-14 | Downgrade | §2.2, rules 2 and 3. No unsealed mode exists | – |
| G-15 | A stolen gateway key | §4.8 | Until `key renew`, the thief can pose as the computer |
| G-16 | A mistake in the sealed channel itself | Unchanged Noise pattern, vectors, second implementation, second reader, TLS outside on public paths | Until that is done: unknown. This is why no tunnel is offered before |

### 12.1 What a grant, scope or token cannot protect against

1. **A program that runs as the same user.** It can read and change the files of the gateway, replace its program, run `openhubd pair`, type into a terminal, or run the command without asking anybody. All agents of a computer run as that user. Scopes and grants between them keep order. They are not a wall (D-96).
2. **An approval that is not enforced by the harness.** OGP carries the answer. Whether the agent waits for it is up to the harness. A PTY offers none.
3. **What happens after a valid Allow** (SECURITY §1). An exact command can call a script that has changed since.
4. **A wrong report by the harness.** The gateway shows exactly what it was given.
5. **A taken-over computer or an unlocked phone in other hands.**
6. **What was already read.** Revoking stops the future only.

The app and `openhubd pair` say point 1 in one sentence. Real separation needs another user account, a container or a virtual machine for the agent.

## 13. Test vectors and fixtures

Vectors are JSON in `fixtures/gateway/`, with stand-in values only (TESTING §3). The gateway and the phone read the same files. A second, independent implementation in the test tools checks them, so that one mistake is not made twice.

| Set | Cases |
| --- | --- |
| Frames | Every type once; duplicate key; bad UTF-8; 2^53; 65,519 bytes and one more; unknown field, event and command |
| Channel | Published Noise vectors for this pattern; ours for the prologue; wrong gateway key; unknown device key; replayed message 1; changed, repeated, missing and swapped frame; the frames numbered 65,535 to 65,537, across `Rekey`; all-zero key agreement; right token with another device key; faked close code |
| Files | One part changed, swapped, missing or cut; ticket used twice, old, or of another device; continued with a new ticket |
| Upgrade | Each check of §2.3, both ports with each other's names, each `Host` form, `Origin: null`, rebinding name, `Host` with other case, two `Host` headers |
| Resume | Exact end, one missing, window exceeded, other epoch, `after` in the future, connection lost in a snapshot, merged event with `from`, duplicate |
| Flow | No credit, slow phone, `sub.reset`, an approval while a session is loud |
| Commands | Repeat, conflict, crash before and after the handover, `never_seen` and then a late arrival |
| Pairing | Right, wrong five times, eleven unknown device keys, no digits without `pair.wait`, old, used, two at once, lost answer, restart |
| Tokens | Rotation with lost answer, old token after rotation, revoke with an open socket and a running file |
| Approvals | Digest; hidden characters; long text in parts; one byte missing; old `rev`; old `beat`; other `conn`; two phones at once; harness gone after the answer |

First digest vectors, computed with Python's `hashlib`. Fields: `rq_1`, `approval`, session `s1`, harness `h1`, agent `main`, tool `shell`, `/home/u/app`.

| `rev` | Action text | SHA-256 |
| --- | --- | --- |
| 1 | `rm -rf build` | `78a83328664a0343cd2d6af22d195bd5a31d61fd3a62513f48b1d6f683458c8b` |
| 2 | `rm -rf build` | `44fb5b1ddfc80024a02ed731f4b1791a820f5371a27a01562a026eb184926bd2` |
| 1 | `rm -rf ` + U+202E + `build` | `c66587a9d7ff6203c3a65b26386d59ddd30f5772d96ea64a6d10bf1ff4ba4faa` |

First handshake vector, for the arithmetic only. The prologue is the six bytes `ogp.v1`, not yet that of §4.3. The private keys are 32 equal bytes: device static `11`, device ephemeral `22`, gateway static `33`, gateway ephemeral `44`. Handshake hash after message 2: `ac4065c008f1bdc66124eb00ba6bd7bd1c508550a50b08bfc26c8520696e055f`. Blood and Python agree on it.

## 14. Open questions

**For the owner**

| # | Question | Proposal |
| --- | --- | --- |
| O-1 | Confirm six digits on the computer at pairing? | Yes. One more step, but it stops a photographed code |
| O-2 | May a paired phone approve at once, or is `approve` switched on separately? | At once. Approving is the main use |
| O-3 | On a plain home-network address OGP is now sealed. Does such a source still count as "not encrypted" (D-17, SECURITY §14.6)? | Yes, for now: the mark stays and no keys are typed there. Decide again after the second reading |
| O-4 | "Stopping `openhubd` leaves the user's agents intact" (ROADMAP §8). An agent over stdio loses its pipe when the gateway ends | Read it as: sessions and files can be continued, the running turn ends. A helper process that holds the pipes would be a larger design |
| O-5 | Who is the second reader of §4? | A person outside this project who knows such protocols. Without one, no tunnel and no links between computers |

**Engineering**

| # | Question |
| --- | --- |
| E-1 | **Answered in direction by D-113:** a bearer token alone is not enough, so §4 adds a device key and a pinned gateway key. Open: is the token still worth having beside the device key? It is kept here because rotation shows a copied credential and because SECURITY §11 names it |
| E-2 | Which harnesses can be asked by client id? Without that, `unknown` stays unknown |
| E-3 | Does every tunnel in use pass binary messages, the subprotocol and `OGP-Ticket`, and keep pings of 240 s? **[U]** |
| E-4 | Are ACP permission requests complete enough for `exact: true`? **[U]** until the gate |
| E-5 | Is the replay window right? Measure a long session of Claude Code first |
| E-6 | How are the logs of the gateway sealed at rest, when a program of the same user can read the key? |
| E-7 | A start needs three round trips after TLS: upgrade, handshake, `hello`. P-10 allows one. Messages 1 and 2 could travel in headers of the upgrade, which saves one. Measure first, then change the design or the budget |
| E-8 | Does the Ed25519 key of a computer (D-94) sign the gateway key, so that phone and other computers know one identity? |
| E-9 | Should the device key live in the Android Keystore, where it cannot be copied? SECURITY §9 has key agreement there from API 31, with P-256. Noise names no P-256, so this would leave the known pattern. Proposal: not in version 1 |
| E-10 | Is the speed of the functions in §4.4 good enough on the acceptance phone, for a handshake and for a file of 256 MiB? **[U]** |
