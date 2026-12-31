# Push and Link mode: how OpenHub alerts a closed app

Date: 2026-12-31. Base: `main` at `a9f5ef0`. Specification only. No code was written and nothing ran on a phone.

## 1. Recommendation

1. **M3 ships Link mode, a refresh job and private notifications.** Nothing else.
2. **Link mode uses a foreground service of type `specialUse`.** D-11 is right and stays.
3. **M4 adds UnifiedPush as an option**, one registration per source, without the connector library.
4. **M5 adds the first sender we control**, `openhubd`, with standard Web Push encryption and VAPID.
5. **FCM is not built.** It breaks I-13 and needs a Google project that we would run.
6. **A push is a hint.** The app reads the true state from the source before it shows a decision.
7. **No notification has an Allow or Deny button.** Approvals happen only in the app. This changes SECURITY §7, D-06 and one M3 criterion, so it needs a decision (§11).
8. **No scaffolding lands now.** M0 is still open and AGENTS §7 allows only the current milestone. Land the decision text and the issues.

Three risks matter most:

- **P-12 may fail.** The server sets the heartbeat, not the phone. DSH 0.4 pings every 2 s (ADAPTERS §4.2). That is 14,400 pings per source in 8 h. OpenCode sends one every 15 s, which is 1,920. The rule "longest heartbeat the connection survives" (PERFORMANCE §6) cannot be met by the phone alone. Measure this first.
- **The acceptance phone cannot prove the Android 14 and 15 rules.** It runs Android 13. An Android 15 device or emulator is needed too.
- **OpenCode's push format is not Web Push.** It does not follow the current UnifiedPush rule. It may work with ntfy and fail with other distributors (§5.4).

## 2. How to read the labels

| Label | Meaning |
| --- | --- |
| **[R]** | I fetched this page or source file. The fetch tool summarises, so check exact words before quoting |
| **[S]** | Search extract of this page only. I did not open the page |
| **[Repo]** | From this repository. Not checked again |
| **Inferred** | My conclusion from the facts beside it |
| **Unverified** | Nobody has shown it. Test before relying on it |

`developer.android.com` refused the fetch with 403, so every Android documentation claim is **[S]**. Where I could, I checked it against Android source code **[R]**. The UnifiedPush server specification returned 404, so it is **[S]** too. Numbers in brackets point to the sources in §14.

## 3. Comparison

| | Link mode | UnifiedPush, own ntfy | UnifiedPush, public server | FCM | Refresh job |
| --- | --- | --- | --- | --- | --- |
| Works with every adapter | Yes | Only if the source can send | Same | Only through a relay | Yes |
| Extra server | None | The user's ntfy, over HTTPS | Someone else's | Google, plus our relay | None |
| Google services | No | No | Depends on the distributor | Yes [S][14] | No |
| Extra Java library | None | None, if we write the receiver | None | Firebase, breaks I-13 | None |
| Permanent notification | Ours | The distributor's, if it keeps its own connection | Same | None | None |
| Battery | One connection per source | One connection for all apps (Inferred) | Same | Lowest (Inferred) | Low |
| Who sees metadata | Nobody new | The user's own server | Its operator: timing, size, route | Google and the relay | Nobody new |
| Who sees content | Nobody | Nobody, if sealed | Nobody, if sealed | Nobody, if we seal it | Nobody |
| Usual delay when healthy | Seconds (target) | Seconds (Unverified) | Seconds (Unverified) | Seconds (Unverified) | 15 min or much more |
| Main weakness | Vendor battery managers, server heartbeat | Three parts must work | Trust and rate limits | Account, relay, single operator | Too slow for approvals |
| Milestone | **M3** | **M4** | M4, user's choice | **Never by default** | **M3**, safety net |

Other transports:

- **ntfy directly, without UnifiedPush.** The app would hold its own ntfy connection. That costs the same as Link mode and adds a server. Not built.
- **Mozilla autopush through Sunup, NextPush, Conversations.** These are UnifiedPush distributors [R][8]. They come free with UnifiedPush.
- **MQTT, XMPP or Matrix of our own.** Each needs a permanent connection and a client that we would write. No gain over Link mode. Not built.
- **SMS or email.** They leak metadata and cannot be withdrawn. Not built.

## 4. Android Link mode

### 4.1 Service type

The project has target SDK 35 and min SDK 29 [Repo].

| Type | Needs | Limit | Verdict |
| --- | --- | --- | --- |
| `specialUse` | `FOREGROUND_SERVICE_SPECIAL_USE` and a `<property>` that names the use [R][2] | No time limit documented [R][2]. May start at boot [S][3]. Google reviews the text for a Play listing [S][1] | **Use this** |
| `dataSync` | `FOREGROUND_SERVICE_DATA_SYNC` | 6 h in 24 h, shared by all such services, from Android 15 [R][2] [S][4]. Cannot start at boot [S][3] | **Rejected.** A night is longer than 6 h |
| `connectedDevice` | Its permission and one more, for example `CHANGE_NETWORK_STATE` [R][2] | No time limit documented. May start at boot [S][3] | **Second choice.** The user's computer is arguably an external device, but we would ask for a right we do not use |
| `remoteMessaging` | `FOREGROUND_SERVICE_REMOTE_MESSAGING` | No time limit documented. May start at boot [S][3] | **Rejected.** It is meant for moving text messages between the user's devices [S][1] |

The Android version of ntfy also uses `specialUse` for its subscriber service [R][10]. That is a useful precedent for the same job.

Manifest for M3, each line with its reason as in the current file:

- `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`.
- `HubLinkService`, not exported, `specialUse`, subtype "persistent connection for agent approval requests" (D-11).
- A boot receiver for `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` that does nothing when Link mode is off. SECURITY §10 lists the exported components and must be updated if it has to be exported.

`specialUse` was added after Android 13. On the acceptance phone the type rules of Android 14 do not apply (Inferred). Start the service there without a type argument. Test it; Unverified.

### 4.2 When it may start

- The user turns on "Stay connected" while the app is visible. This is always allowed.
- From the background, Android 12 and later block a start and throw `ForegroundServiceStartNotAllowedException` [S][5]. Exceptions are boot, package replacement, a user's tap on a notification or widget, and a battery exemption [S][5].
- At boot, target SDK 35 allows `specialUse` [S][3]. The system sends the boot message after the first unlock for apps like ours (Inferred). Until then there are no alerts.
- After the system kills the process, the service asks to be restarted (`START_STICKY`). Whether the restart works on every version and vendor is Unverified.
- The refresh job cannot restart the service unless the user gave the battery exemption (Inferred from [5]). It must then post "Alerts stopped" instead.
- After a force stop nothing runs until the user opens the app (Inferred).

Every start catches the exception and reports it to Blood as a fact. Java decides nothing.

### 4.3 Doze, standby and battery exemption

- Android 13 source code lets a process with a foreground service use the network in Doze. The threshold is `PROCESS_STATE_BOUND_FOREGROUND_SERVICE` [R][6].
- The same threshold keeps its partial wake locks working in Doze [R][7].
- So Link mode should work **without** the battery exemption on stock Android (Inferred). The exemption mainly helps with restarts.
- **Do not add `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` in M3.** Open the system's list with `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`. Offer it only after Link mode was stopped by the system, or when the user asks.
- Google's rules accept a direct request from a messaging app that cannot use FCM [S][9]. We could add it later with a decision.
- Low Power Standby, where present, blocks the network even for foreground services [S][9].

**Timers.** The processor can sleep while the socket waits. A normal Java timeout does not advance during that sleep (Inferred). An incoming packet wakes the phone; a silent, dead connection does not. So:

- Hold a wake lock only while a message is handled, at most 10 s. Never hold one for the whole connection. Play treats 2 h of wake locks as bad behaviour [S][9].
- Use one inexact `setAndAllowWhileIdle` alarm, shared by all sources, to find dead links.
- In Doze such alarms are limited. The documentation gives one per 9 min in one place and about 15 min in another [S][9]. **A silently dead link can therefore go unnoticed for about 15 minutes, or longer.**

### 4.4 Xiaomi and other vendors

- Don't Kill My App says that background work on MIUI "simply does not work right" with default settings, and that no official interface exists [R][11].
- The user must set two things by hand: "Background autostart" and battery "No restrictions" [R][11].
- The app cannot read either setting reliably. It must never say that they are set.
- Setup shows a short guide and a button to the app's system page. No hidden interface is used (AGENTS §5, Java 4).
- The app proves it afterwards. It records the gaps in the connection and shows "Last night: connected 7 h 52 min of 8 h".
- Xiaomi is one case. Test it both with default settings and with the guide followed. Write down both results.

### 4.5 Notification permission

- A foreground service can run without `POST_NOTIFICATIONS`. Its notice then shows only in the Task Manager [S][12].
- For us that would be a connection that cannot alert. **Link mode does not turn on without the permission.** If it is taken away later, the service stops and the app says why.
- Ask when the user turns on "Stay connected", never at first start.
- The user can end the app in the Task Manager. That ends the whole process, not only the service [S][12]. Accept it. Do not restart. Say it at the next opening.
- Users can swipe the ongoing notice away on Android 13 unless it is marked ongoing [S][12]. Link mode must keep working when the notice is gone.
- Use separate channels: "Connection" (silent), "Needs you" (sound) and "Finished" (quiet). If the user blocks "Needs you", the app says that alerts are off.

### 4.6 Network change, heartbeat and reconnect

| Rule | Value |
| --- | --- |
| Network callback | Runs while Link mode is on. Today it runs only in front (`Network.java`) |
| Default network changes | Drop the old sockets, connect at once |
| No network | No timer and no attempt. Wait for the callback |
| First 10 minutes of failure | 1 s, doubling to 60 s, with the jitter of D-46. About 15 attempts |
| Next hour | One attempt each 5 min |
| After that | One attempt each 15 min |
| Same moment | Sources share one wake-up where possible |
| Wrong credential or certificate | Stop. Never retry. Ask the user |
| Heartbeat | The phone sends none if the server sends one. Otherwise one per 4 min to start, then measured |
| Link is "suspect" | After 2.5 heartbeats of silence, checked at the next wake-up |

The waiting times are minimums. Sleep can make them longer. The numbers are proposals, not measurements.

If DSH's 2 s ping breaks P-12, choose in this order:

1. Find out whether the server has a slower setting or a lighter stream. Unverified.
2. Offer Link mode for that source with the measured cost shown.
3. Leave that source on the refresh job until `openhubd` can push in M5.

Do not poll in secret and do not call it "connected".

**What must change in the code.** Today a covered app sends `Command.Pause` to every adapter (`core/app/runner.blood`), so connections close. Link mode needs a third state between Pause and Resume: "attention only". It carries requests, ends and failures, no transcript. DSH opens `$events` only while the app can answer [Repo], so its adapter needs a closer look.

### 4.7 Newer Android versions

- **Target SDK 37** makes local network access a runtime permission [S][13]. OpenHub often connects to a computer at home. Raising the target needs its own issue. A blocked TCP connection usually shows as a timeout [S][13], so the failure text must not blame the computer.
- **Android 18 beta** adds memory limits for background services, `specialUse` included [S][13]. The value is Unverified. Measure memory in Link mode without a surface.

### 4.8 State machine

One machine per source, plus one service switch. It lives in Blood reducers. Java reports facts only.

```text
            user on + permission              service started
   OFF ───────────────────────────► STARTING ───────────────► CONNECTING ◄───────────┐
    ▲                                  │ refused                 │   │                │
    │ user off (from any state)        ▼                         │   │ 401 / bad cert │
    │                               STOPPED                      │   └──► NEEDS_USER  │
    │                                  ▲                open     │                    │
    │              killed, found later │                         ▼                    │
    │                                  │                      SYNCING ── fail ──┐     │
    │                                  │              compared   │              │     │
    │                                  │                         ▼              ▼     │
    └──────────────────────────────────┴─────────────────────  LIVE         WAITING ──┤
                                                              │    ▲            ▲     │
                                                      silence │    │ data       │     │
                                                              ▼    │            │     │
                                                            SUSPECT ── closed ──┘     │
                                                                                      │
                    any connected state ── network lost ──► NO_NETWORK ── back ───────┘
```

| State | Entered when | Does | May claim |
| --- | --- | --- | --- |
| `OFF` | The user has not turned it on | Refresh job only | "Alerts can be late" |
| `STARTING` | The user, boot or an update | Shows the notice at once | "Connecting" |
| `CONNECTING` | Start, timer or network back | One attempt | "Connecting" |
| `SYNCING` | The stream is open | Reads all open requests, compares, then applies held events | "Connecting" |
| `LIVE` | The comparison is done | Waits | "Connected" |
| `SUSPECT` | Too long without data | One liveness check | "Checking" |
| `WAITING` | An attempt failed | One shared alarm | "Not reachable since 14:02" |
| `NO_NETWORK` | The phone has no network | Nothing at all | "Phone is offline" |
| `NEEDS_USER` | Credential or certificate refused | Nothing until the user acts | "Sign in again" |
| `STOPPED` | A refused start, or a gap found later | Posts one notice where possible | "Alerts stopped at 02:14" |

`LIVE` needs a finished comparison, not only an open socket. The wanted state (on or off) is stored. The true state is never stored as true: after a restart it begins at `STARTING`.

### 4.9 Words

| Case | English text |
| --- | --- |
| All live | Connected to 3 computers |
| Some down | 2 of 3 connected. Requests from "studio" will not alert you. |
| No network | Phone is offline. Alerts will come when it is back. |
| Stopped | Alerts stopped at 02:14. Open OpenHub to start them again. |
| Late alert | Needs you since 02:20 (arrived late) |
| Mode off | Without "Stay connected", alerts can be late or missing. |
| Vendor guide | This phone may stop OpenHub in the background. These two settings help. We cannot check them. |

- Never write "You will never miss a request" or "Real-time".
- The ongoing notice changes after 60 s of failure, not on every short drop.
- An outage over 15 min gives one quiet notice. One per outage, not one per attempt.
- Both text tables need every key. The Persian text is written with the feature.

## 5. UnifiedPush

### 5.1 How it works

A distributor is another app, chosen by the user, that receives for many apps. Version 3.1.0 of the Android specification [R][15]:

| Direction | Messages |
| --- | --- |
| App → distributor | `REGISTER`, `UNREGISTER`, `MESSAGE_ACK` |
| Distributor → app | `NEW_ENDPOINT`, `REGISTRATION_FAILED`, `MESSAGE`, `UNREGISTERED`, `TEMP_UNAVAILABLE` |

- The app finds the default distributor through `unifiedpush://link`, started for a result.
- `REGISTER` carries a random token of at most 100 bytes, and should carry the VAPID public key.
- The app proves who it is with `FLAG_SHARE_IDENTITY` from SDK 34, and with a `PendingIntent` called `pi` before that.
- The endpoint is at most 1,000 bytes. The message has 1 to 4,096 bytes.
- A registration without acknowledgement for 30 days is removed.
- The app exposes a `RAISE_TO_FOREGROUND` service. The distributor may bind to it for about 5 s, so that the app may start a foreground service.

### 5.2 Without the connector library

**Yes, it can be done, and I-13 requires it.** The protocol is made of broadcasts, one activity result and one bound service. All of these are in the Android SDK (Inferred). The official connector is mostly Kotlin [R][16], so it cannot be used.

| Part | Where |
| --- | --- |
| Receiver, link request, `REGISTER`, `MESSAGE_ACK`, bound service | Java `service/PushReceiver.java` and one helper. Bytes and ids only |
| Token per source, state, retry, wording | Blood |
| Key agreement, HKDF, AES-GCM | Java vault. The platform has all three (Inferred) |
| Package visibility for distributors | A `<queries>` entry in the manifest (Inferred, needed from Android 11) |

The cost is upkeep. The specification changes and we must follow it. Pin the version, and test against recorded broadcasts and one real distributor.

### 5.3 Trust on the phone

- The specification names no way to check who sent a broadcast. The secret token is the only check [R][15]. Use 128 random bits, one token per source. Drop unknown tokens in silence.
- Accept an endpoint only if it is `https`, at most 1,000 bytes, and has no user info or control characters.
- Show the host of the endpoint before it goes to a source.
- A changed endpoint is a new route. Send it to that source again and revoke the old one.
- The endpoint is a secret. SECURITY §9 already says so: sealed, never logged, never shown whole.
- Acknowledge a message after it is stored, not before.
- A distributor can drop, delay, repeat and count messages. It cannot read or forge sealed ones.

### 5.4 OpenCode's format is a problem

- UnifiedPush says that messages **must** be encrypted as in RFC 8291 [R][15].
- OpenCode sends JSON, `{"box": "..."}`, with its own encryption [Repo, ADAPTERS §5.4].
- ntfy accepts a text body as it is and does not check the encryption [R][17]. Delivery through ntfy is therefore likely (Inferred).
- The box fits. 2,700 bytes become 3,600 in base64, below 4,096.
- ntfy answers `200`, not `201` [R][17]. OpenCode accepts any status below 300 [Repo].
- ntfy can answer `507` when no phone has subscribed yet [R][17]. OpenCode then gives up after three attempts [Repo].
- RFC 8030 servers must refuse a request without a `TTL` header [R][18]. If OpenCode sends none, Sunup and similar servers will refuse it. Unverified.

**Decision:** show push for a source as working only after a test message made the full trip. Name the distributor that was tested. Do not claim "any distributor" for OpenCode. If it fails, keep Link mode and wait for `openhubd`.

### 5.5 Keys: `openhubd` in M5

| Secret | Made by | Kept by | Seen by the route |
| --- | --- | --- | --- |
| Receiving key pair, P-256, one per source | Phone | Phone only | No |
| Authentication secret, 16 bytes | Phone | Phone and that host | No |
| Message key pair and salt, new for each message | Host | Thrown away after use | Public part |
| VAPID signing key | Host | Host only | Public part |
| Endpoint | Distributor | Phone and that host | Yes |

- RFC 8291 gives the phone the receiving key and the 16-byte secret, and the sender a new key pair for each message [R][19].
- The phone gives its public key, secret and endpoint to the host over an authenticated and confidential channel. RFC 8291 requires that [R][19]. An `http` source cannot use push.
- VAPID proves the sender to the push server. It uses ES256, lasts at most 24 h, and its key must differ from the encryption key [R][20].
- A subscription tied to a VAPID key refuses all other senders [R][20]. A leaked endpoint is then much less useful.
- Whether ntfy enforces VAPID is Unverified. Do not count on it.
- Plain text is at most 3,993 bytes [R][19]. We use at most 1,024 and pad to a fixed size, because length is visible.
- The host rotates nothing by itself. The phone registers again after a restore, a lost vault key or a changed endpoint.
- On Android 10 and 11 the receiving key is a software key in the vault (SECURITY §9).

Content of a message: version, event id, kind, request id, session id, created time, expiry. **No command, path, title, address or token**, even though it is sealed.

### 5.6 The sending side: SSRF and HTTPS

An endpoint is an address that the phone gives to the host. A stolen phone or a bad distributor could point it at the inside of the user's network. Rules for `openhubd`:

1. `https` only, no user info, at most 1,000 bytes. RFC 8030 requires TLS too [R][18].
2. Resolve the name, check **every** address, and connect to the address that was checked. Repeat for each message.
3. Refuse loopback, private, link-local, unique-local, CGNAT, multicast and cloud metadata addresses.
4. A push server at home needs an exception by host name, **set on the computer**. The phone cannot set it.
5. Never follow a redirect. The UnifiedPush server specification says the same [S][21].
6. Return only a status class to the phone, never the body or headers.
7. 10 s timeout, small response limit, 20 messages per source per minute.
8. `404` and `410` remove the route. `429` waits. Anything else is tried again until the message expires.
9. Certificates are always checked.

The older check of an endpoint by a GET request looks optional or out of use [S][21]. Do not rely on it.

OpenCode is not our code. It asks for an HTTPS callback [Repo]. Whether it blocks private addresses is Unverified. Say this in its coverage document.

### 5.7 ntfy, run by the user

- Good first target: open source, own server, own Android app, UnifiedPush built in [R][22][8].
- With a self-hosted server the ntfy app keeps its own connection and does not use Google [R][22].
- A closed server must allow anonymous **writes** to topics that start with `up` [R][22]. The long random name is then the only protection. Our sealing covers the content.
- Messages are cached for 12 h by default [R][22]. Late delivery after a long flight is possible, so expiry must be checked on the phone.
- Its author reports 0–1% battery in 17 h on one phone [R][22]. That is one anecdote, not our measurement.
- The documentation shows how; OpenHub does not install, host or recommend a public server.
- The phone needs the vendor settings of §4.4 for the ntfy app too. Push does not remove the Xiaomi problem. It moves it to another app.

### 5.8 FCM

| For | Against |
| --- | --- |
| Wakes a phone in Doze and needs no own connection [S][14] | The client library needs Google Play services [S][14]. It breaks I-13 |
| Users know it | Sending needs our Firebase project, so either we run a relay or we share a server key |
| | Google sees route, time and size |
| | 4,096 bytes, no promise about order, and 100 waiting messages at most before all are dropped [S][14] |
| | High priority can be lowered when no visible notice follows [S][14] |

**Not built.** A user who wants Google's transport can choose the UnifiedPush distributor gCompat-UP [R][8]. That is the user's choice, outside our app. Its exact needs are Unverified.

## 6. Delivery

| Topic | Rule |
| --- | --- |
| Truth | The source holds the truth. A message only says "look now" |
| Guarantee | Link: every change while live, plus a full comparison after each connection. Push: at least once **until expiry**, if every part works |
| Dedupe | Key: source, request id, content revision. One notification per key |
| Replay | Seen event ids are kept until expiry. A repeat changes nothing and makes no sound |
| Two routes | The same request by Link and push gives one alert |
| Order | None is promised. RFC 8030 states none [R][18]. Revision wins, then the state read from the source |
| Expiry | Approval: `TTL` 1 h and high urgency. End or failure: 12 h, normal. Withdrawal: 1 h |
| Replacement | RFC 8030 `Topic` replaces a waiting message [R][18]. Use a random id per request. Support by ntfy is Unverified |
| Late | Expired message: read the source once, alert only if the request is still open, show its age |
| Source not reachable | Generic alert with time. No decision control |
| Withdrawal | Answered on the computer: remove the notification. A message that arrives after it must not bring it back |
| Acknowledgement | `MESSAGE_ACK` means the phone stored it. It does not mean that the user saw it |
| Sender's answer | `201` means accepted, not delivered [R][18]. Never show "delivered" |

The app **may** say: "Connected", "Last checked 14:02", "Test alert arrived in 3 s", "Sent to your push server".
The app **may not** say: "Delivered", "Seen", "Guaranteed", or "No requests" while a source is not live.

## 7. Notifications and security

1. **No button that decides.** Not Allow, not Deny, not on the lock screen and not elsewhere.
2. Default text, everywhere: "studio needs you", with the time. No command, path, session title, output or address.
3. Android's private visibility hides content only on a secure lock screen [R][23]. A user can choose to show everything there (Inferred). So hiding is not enough: **the full version has no command text either.**
4. The public version says only "OpenHub needs you".
5. A setting may add session titles. It is off and warns that they can appear on the lock screen. Commands are never offered.
6. A tap opens the request through `openhub://open` with local ids. App lock comes first. The approval card then follows I-8 and SECURITY §7.
7. The card is live only after the source has confirmed the request. Before that, Allow is disabled.
8. Pending intents are explicit and immutable (SECURITY §10).
9. Logs hold state names, durations and failure classes only. No host, endpoint, token or request id.
10. Limit: 20 alerts per source per minute. Above that, one summary.
11. Removing a source ends its stream, unregisters its route, and deletes keys and notifications. If the host cannot be told, the app says so.
12. Alerts and ages come from Blood. Java holds no words. A generic text is stored in advance for a message that cannot be opened (ARCHITECTURE §9).

## 8. Architecture

```text
M3   source ── stream ──► HubLinkService (Java: socket, wake lock, alarm, notice)
                              │ facts and bytes
                              ▼
                          headless Blood: adapter → link reducer → attention list
                              │
                              ▼
                          notify.post / notify.cancel / widgets

M4   source ── HTTPS ──► push server ──► distributor app ──► PushReceiver ──► same reducer ──► read source
M5   openhubd ─ RFC 8291 + VAPID ─► the same path
```

- One attention reducer serves Link, push, refresh and the open app. Dedupe lives only there.
- `link.start`, `link.stop`, `push.register`, `push.message` and `job.run` are already planned in ARCHITECTURE §5. Facts for "start refused", "network" and "alarm" are missing.
- Headless Blood from a service works at spike level (D-37). A start by broadcast is still open [Repo]. **Test this first in M3 and M4.**
- Push handling must be short. Store, acknowledge, post the generic notice, then read the source. If the read does not finish in time, the generic notice stays.
- `push_routes` in ARCHITECTURE §8 gains: token, distributor package, last success, tested or not. All sealed except the state.

## 9. Milestones

| Milestone | In | Out |
| --- | --- | --- |
| Now (M0 open) | Decision text, issues, this report | Any code, permission, receiver or empty setting |
| M3 | Link mode, refresh job, notifications, vendor guide, battery test | Push receiving, battery exemption request, notification buttons |
| M4 | UnifiedPush receiver without library, test message, OpenCode proof | A server of ours, other distributors as a promise |
| M5 | `openhubd` sender, RFC 8291, VAPID, SSRF rules, DSH watcher | Hosted relay |

**Changes to ROADMAP.** M3 now includes "push receiving is built and tested against a fake sender". Move it to M4. D-106 says the user may add a route from M4, and a receiver without a sender would be an exported component with no use.

**Why no scaffolding now.** M0 is blocked by S-6 and S-4. A permission without a working feature breaks I-10 and the manifest guard's purpose. The one useful early step is a measurement of battery cost with a throwaway app outside the product. That can run now if the owner lends the phone for some nights.

## 10. Acceptance criteria

### M3, Link mode

Write down device, Android version, build, network, and vendor settings for every run.

- [ ] **L-1 Speed.** App closed, screen off for 1 h, source live: 20 of 20 approvals alert within 10 s. Report median and worst.
- [ ] **L-2 Night.** 8 h with the screen off on the Xiaomi, guide followed: all source outages over 15 min are shown, and the app's record matches the log of the test server within 1 min.
- [ ] **L-3 Default settings.** The same night without the guide. The result is recorded, good or bad. The app never claims to be connected when it was not.
- [ ] **L-4 Battery.** P-12: at most 2% in 8 h with 3 sources, against nights with the app stopped. At least 3 nights each. Run it once with DSH 0.4 and once with OpenCode.
- [ ] **L-5 Network.** Wi-Fi to mobile and back, 10 times: live again within 15 s of a usable network. Nothing is lost or repeated.
- [ ] **L-6 Offline.** One hour in airplane mode: no attempt and no alarm. Live within 15 s afterwards.
- [ ] **L-7 Silent death.** The test server stops answering without closing. The app leaves `LIVE` within 20 min in Doze. The measured time is recorded.
- [ ] **L-8 Retry budget.** Server down for 1 h: at most 30 attempts per source. A `401` gives exactly one.
- [ ] **L-9 Boot.** After a restart and first unlock, Link mode comes back within 2 min, or the app says that it did not.
- [ ] **L-10 Android 15.** L-1, L-9 and more than 6 h of running pass on Android 15 or later. If only an emulator was used, the record says so.
- [ ] **L-11 Permission.** Without `POST_NOTIFICATIONS`, Link mode cannot turn on. Taking it away turns the mode off and says why.
- [ ] **L-12 Withdrawal.** Answered on the computer while live: the notification is gone within 10 s. After an outage: at the next comparison.
- [ ] **L-13 Privacy.** Screenshots of the lock screen with "show all" and "hide" contain no command, path, title or button. The log scan is clean.
- [ ] **L-14 Idle.** Link mode off: no service, no socket, no alarm, only the refresh job. Link mode on: no frame is drawn.

L-8 follows from §4.6: about 15 attempts in 10 min, then about 10 in the next 50 min.

### M4, UnifiedPush

- [ ] **U-1** No library in the APK and no Google service needed.
- [ ] **U-2** A test message makes the full trip with a self-hosted ntfy. The time is shown.
- [ ] **U-3** Closed app: 20 of 20 messages alert within 30 s with the distributor connected.
- [ ] **U-4** Replay, wrong token, wrong tag, wrong source, 4,097 bytes, empty body: no second alert, no crash, no key or text in the log.
- [ ] **U-5** An OpenCode message is delivered, or the failure is recorded and Link mode stays the answer.
- [ ] **U-6** Distributor removed or changed: the app says that push is off within 1 min of its next run.
- [ ] **U-7** A capture on the push server shows no readable content.
- [ ] **U-8** Link and push together give one alert per request.

### M5, sender

- [ ] **S-1** The test vectors of RFC 8291 pass on host and phone.
- [ ] **S-2** Endpoints with private, loopback, metadata, redirecting and name-changing addresses are all refused.
- [ ] **S-3** A home push server works only after the exception was made on the computer.
- [ ] **S-4** `404` and `410` remove the route, and the phone shows it.
- [ ] **S-5** Revoking a device stops its pushes at once.

## 11. Proposed decision text

Numbers are for the lead to assign. The first text can use D-106.

> ### D-106 Link mode first, UnifiedPush as an option
>
> **Decision.** Accepted by the owner. Resolves Q-4. M3 ships Link mode with a foreground service of type `specialUse` (D-11 confirmed), a refresh job and private notifications. From M4 the user may add a UnifiedPush route for a source that can send. The receiver is our own Java code without a library (I-13). `openhubd` sends from M5 with RFC 8291 and VAPID. Firebase is not built. No OpenHub server exists.
>
> **Default.** Link mode is off until the user turns it on. Push is off until a test message has arrived.
>
> **Why.** Link mode works with every adapter and adds no party. `dataSync` ends after 6 h in a day on Android 15. Firebase needs Google services, a third-party library and a relay.
>
> **Cost.** A permanent notice, battery (P-12), and vendor settings that the app cannot check.
>
> **Effect.** Changes the order in D-06: Link first, push as an option. Push receiving moves from M3 to M4 in ROADMAP §6. Q-4 leaves the open items; its number is not reused.

> ### D-xxx A notification never decides
>
> **Decision.** No notification has Allow, Deny or another control that answers a request. No notification contains a command, a path or output. A tap opens the request in the app.
>
> **Why.** I-8 asks for the exact action, source and folder. A notification can cut text, and the user's phone decides what its lock screen shows. The rule is also simpler to test than three conditions.
>
> **Effect.** Replaces "Allow from a notification" in SECURITY §7 and "can open or deny" in D-06. The M3 criterion "Allow-from-notification follows SECURITY §7" becomes "No notification has a control that answers".

> ### D-xxx What the app may say about alerts
>
> **Decision.** "Connected" needs an open stream **and** a finished comparison of open requests. Gaps are shown with their time. The app never promises delivery. A push is a hint and is checked at the source before a decision is offered.
>
> **Why.** I-10.

> ### D-xxx Rules for an endpoint
>
> **Decision.** One token, key pair and endpoint per source. The sender accepts `https` only, checks every resolved address, follows no redirect and refuses private addresses. An exception is made on the computer only. An `http` source has no push.
>
> **Why.** An endpoint makes the host send requests to an address it was given.

**Q-4, closing line:** "Resolved by D-106: Link mode by default. A push route is the user's own, optional, from M4. An ntfy server of the owner is needed only to accept M4."

**For the owner.** One question remains: agree that notifications have no Deny button either? Default: yes, no buttons.

## 12. What cannot be promised

- That an alert always arrives. The phone, its vendor, the network and the computer can each prevent it.
- That Link mode survives on every Xiaomi. No official interface exists to ask for it.
- That the app notices at once when it is stopped. A stopped app cannot speak. It can only tell later.
- That a silent, dead connection is found within 10 s in Doze. Allow about 15 min or longer.
- That 10 s holds during an outage. It holds only while the source is `LIVE`.
- That P-12 is met with DSH 0.4. Its ping makes this doubtful.
- That push hides timing. The server and distributor see when and how much.
- That OpenCode push works with every distributor, or at all, until it is tested.
- That a Play listing would be accepted with `specialUse`.

## 13. Issue specs

Labels come from DEVELOPMENT §1. `area/notifications` is proposed in `docs/research/openbot/ISSUES.md` but is not in that list, so it is not used. PUSH-2, PUSH-4 and PUSH-7 refine HUB-01, HUB-02 and HUB-03 there. Update those; do not open duplicates.

### PUSH-1 · Record D-106 and close Q-4

- **Labels:** `type/docs` `area/security` `priority/p1` `status/needs-decision`
- **Size:** S. **When:** now
- **Scope:** the texts of §11 in DECISIONS, SECURITY §7 and §9, ROADMAP §6 and §7, ARCHITECTURE §9, PERFORMANCE §6.
- **Not included:** code.
- **Accepted when:**
  - [ ] Q-4 is closed, and no document still ranks push before Link mode
  - [ ] The owner has answered the question about buttons
  - [ ] PERFORMANCE §6 says that the server may set the heartbeat

### PUSH-2 · Link mode service and state machine (HUB-01)

- **Labels:** `type/feature` `area/security` `area/performance` `area/adapters` `priority/p1` `status/blocked`
- **Milestone:** M3. **Size:** L, split into service, reducer and adapter mode. **Depends on:** M2 accepted, PUSH-1, PUSH-3
- **Scope:** `HubLinkService`, boot receiver, network callback, alarm, "attention only" for adapters, the states of §4.8, the texts of §4.9.
- **Not included:** push, battery exemption request.
- **Invariants:** I-3, I-4, I-6, I-9, I-10, I-12, I-13.
- **Accepted when:**
  - [ ] L-1, L-2, L-3, L-5 to L-11 and L-14 pass or are recorded
  - [ ] Reducer tests cover every arrow of §4.8
  - [ ] Each new permission has its reason in the manifest and in SECURITY §10
- **Verification:** reducer, Java host, bridge, phone, Android 15.

### PUSH-3 · Measure the battery cost of a held connection

- **Labels:** `type/research` `area/performance` `area/dsh` `area/opencode` `priority/p1` `status/audit`
- **Milestone:** before PUSH-2. **Size:** M. **Depends on:** the owner's phone for some nights
- **Scope:** a throwaway app outside the product. Pings of 2 s, 15 s, 45 s and 4 min. Wi-Fi and mobile. Can the DSH interval be changed?
- **Accepted when:**
  - [ ] At least 3 nights for each main case, with raw numbers
  - [ ] A recommendation for P-12, per source kind
  - [ ] Nothing of the app enters the repository

### PUSH-4 · Private notifications (HUB-02)

- **Labels:** `type/feature` `area/security` `area/ui-ux` `area/i18n` `priority/p1` `status/blocked`
- **Milestone:** M3. **Size:** M. **Depends on:** PUSH-1, PUSH-2
- **Scope:** three channels, dedupe, withdrawal, late alerts, the permission question, opening the request.
- **Not included:** any control that answers.
- **Accepted when:**
  - [ ] L-12 and L-13 pass
  - [ ] A guard or test fails when a notification gets an action
  - [ ] Light, dark, English and Persian were seen on the phone

### PUSH-5 · Refresh job as a safety net

- **Labels:** `type/feature` `area/performance` `area/adapters` `priority/p2` `status/blocked`
- **Milestone:** M3. **Size:** S. **Depends on:** PUSH-4
- **Scope:** `JobScheduler`, at least 15 min apart, one comparison per source.
- **Accepted when:**
  - [ ] A request found late shows its age
  - [ ] A stopped Link mode is reported by the job when the job runs
  - [ ] No text calls this mode instant

### PUSH-6 · Guide for vendor battery settings

- **Labels:** `type/feature` `area/ui-ux` `area/i18n` `area/accessibility` `priority/p2` `status/blocked`
- **Milestone:** M3. **Size:** S. **Depends on:** PUSH-2
- **Scope:** short guide, button to the system page, the record of the last night.
- **Accepted when:**
  - [ ] The app does not claim to know the settings
  - [ ] No hidden interface is used
  - [ ] The steps were followed on the acceptance phone, with its MIUI version written down
  - [ ] The page works with TalkBack and at 200%

### PUSH-7 · UnifiedPush receiver without a library (HUB-03)

- **Labels:** `type/feature` `area/security` `area/adapters` `priority/p2` `status/blocked`
- **Milestone:** M4. **Size:** L. **Depends on:** PUSH-4, a start of headless Blood by broadcast
- **Scope:** §5.1 to §5.3, `vault.agree`, `push_routes`, test message.
- **Accepted when:**
  - [ ] U-1 to U-4 and U-6 to U-8 pass
  - [ ] Recorded broadcasts of version 3.1.0 replay on the host
  - [ ] SECURITY §10 lists the exported parts

### PUSH-8 · Prove OpenCode push through ntfy

- **Labels:** `type/research` `area/opencode` `area/security` `priority/p2` `status/blocked`
- **Milestone:** M4. **Size:** M. **Depends on:** PUSH-7, an HTTPS ntfy server of the owner
- **Scope:** headers it sends, `TTL`, `507`, ntfy and one RFC 8030 server, private callback addresses.
- **Accepted when:**
  - [ ] U-5 is recorded with versions
  - [ ] ADAPTERS §5.4 has no open item about delivery
  - [ ] The capability appears only for combinations that worked

### PUSH-9 · Push sender in `openhubd`

- **Labels:** `type/spec` `area/gateway` `area/security` `priority/p2` `status/blocked`
- **Milestone:** M5, behind its design gate. **Size:** L. **Depends on:** the gateway specification, PUSH-7
- **Scope:** §5.5, §5.6 and §6. The DSH watcher uses it.
- **Accepted when:**
  - [ ] S-1 to S-5 pass
  - [ ] The threat model names the endpoint as untrusted input

### PUSH-10 · Plan for newer Android versions

- **Labels:** `type/research` `area/security` `area/release` `priority/p3` `status/audit`
- **Size:** S
- **Scope:** the local network permission at target SDK 37, memory limits in Android 18.
- **Accepted when:**
  - [ ] The first screen that needs the permission is named
  - [ ] Memory in Link mode has been measured
  - [ ] The target SDK does not change before both are done

## 14. Sources

Fetched **[R]** or search extract **[S]**, all on 2026-12-31.

| # | Source | How |
| --- | --- | --- |
| 1 | https://developer.android.com/develop/background-work/services/fgs/service-types | S, fetch gave 403 |
| 2 | https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/master/core/java/android/content/pm/ServiceInfo.java | R |
| 3 | https://developer.android.com/about/versions/15/reference/compat-framework-changes and https://developer.android.com/about/versions/15/behavior-changes-15 | S |
| 4 | https://developer.android.com/develop/background-work/services/fgs/timeout | S |
| 5 | https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start | S |
| 6 | https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android13-release/core/java/android/net/NetworkPolicyManager.java | R |
| 7 | https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android13-release/services/core/java/com/android/server/power/PowerManagerService.java | R |
| 8 | https://unifiedpush.org/users/distributors/ | R |
| 9 | https://developer.android.com/training/monitoring-device-state/doze-standby, https://developer.android.com/reference/android/app/AlarmManager, https://developer.android.com/reference/kotlin/android/os/PowerManager.html, https://developer.android.com/topic/performance/power/power-details, and for wake locks https://developer.android.com/blog/posts/battery-technical-quality-enforcement-is-here-how-to-optimize-common-wake-lock-use-cases | S |
| 10 | https://raw.githubusercontent.com/binwiederhier/ntfy-android/main/app/src/main/AndroidManifest.xml | R |
| 11 | https://dontkillmyapp.com/xiaomi (MIUI only, not HyperOS) | R |
| 12 | https://developer.android.com/develop/ui/compose/notifications/notification-permission and https://developer.android.com/develop/ui/views/notifications/build-notification | S |
| 13 | https://developer.android.com/privacy-and-security/local-network-permission and https://developer.android.com/about/versions/18/features-and-changes (beta) | S |
| 14 | https://firebase.google.com/docs/android/android-play-services, https://firebase.google.com/docs/cloud-messaging/android-message-priority, https://firebase.google.com/docs/cloud-messaging/customize-messages/set-message-type, https://firebase.google.com/docs/cloud-messaging/customize-messages/collapsible-message-types | S |
| 15 | https://unifiedpush.org/developers/spec/android/ (AND_3.1.0) | R |
| 16 | https://codeberg.org/UnifiedPush/android-connector (3.3.6; licence and dependencies not shown) | R |
| 17 | https://raw.githubusercontent.com/binwiederhier/ntfy/main/server/server.go | R, in part |
| 18 | https://www.rfc-editor.org/rfc/rfc8030.txt | R |
| 19 | https://www.rfc-editor.org/rfc/rfc8291.txt | R |
| 20 | https://www.rfc-editor.org/rfc/rfc8292.txt | R |
| 21 | https://unifiedpush.org/developers/spec/server/ | S, fetch gave 404 |
| 22 | https://docs.ntfy.sh/config/, https://docs.ntfy.sh/subscribe/phone/, https://docs.ntfy.sh/publish/, https://docs.ntfy.sh/faq/ | R, `config` and `publish` in part |
| 23 | https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/master/core/java/android/app/Notification.java | R, in part |

Repository: AGENTS, SECURITY, ARCHITECTURE, ROADMAP, PERFORMANCE, ADAPTERS §4–§6, DECISIONS (D-06, D-11, D-17, D-37, D-46, Q-4), DEVELOPMENT, the manifest, `tools/toolchain.toml`, `Network.java`, `Wire.java`, `core/app/runner.blood`, and `docs/research/openbot/`.
