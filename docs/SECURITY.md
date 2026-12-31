# Security

OpenHub can allow commands on the user's computers. A mistake here is remote code execution, so the default answer is no.

## 1. What is protected, and from whom

| Asset | Worst case |
| --- | --- |
| Source credentials | Someone else controls the agents |
| Approval decisions | A command runs that the user did not mean to allow |
| Transcripts, code, commands | Private work leaks |
| Signing key | A false update replaces the app |

| Adversary | Answer |
| --- | --- |
| Network attacker | TLS with system trust, no bypass (§5) |
| Malicious content in a transcript, tool result or repository | Treated as data; cannot reach a control (§8) |
| A compromised source | Limited to its own rows; cannot act on other sources |
| Push relay or distributor operator | Sees timing and size, not content (§9) |
| Other apps on the phone | Private storage, non-exported components, validated intents |
| Someone holding the unlocked phone | App lock (§10) |
| Someone holding the signing key | New private key (§3) |

Out of scope: a rooted or compromised phone, a compromised computer, and what a harness does after a valid approval.

## 2. Boundaries

1. Bytes from a source are untrusted until decoded into `model/` types.
2. Links, QR codes, shared text, intents and push messages are untrusted input.
3. The bridge accepts only known ops, versions and lengths.
4. A source id is attached by the phone, not read from the message.

## 3. Signing

- `ir.aturzone.openhub` uses a new key, created offline by the owner (D-01). The key and its password never enter the repository, CI logs, a prompt or an agent's context.
- `.gitignore` blocks key files and signing properties; the secret guard checks for them again.
- Release builds are signed on the owner's machine until a CI signing decision exists. CI builds are unsigned or use a throwaway debug key.
- Each release publishes the APK's SHA-256 and the certificate fingerprint.
- Two encrypted offline backups of the key are kept; a lost key means another new package.
- The legacy key is compromised. OpenHub never trusts anything signed with it.

## 4. Secrets at rest

- Each source has a random 256-bit data key. A non-exportable Android Keystore key wraps it, in StrongBox where available.
- Credentials and bodies listed in ARCHITECTURE §8 are sealed with AES-256-GCM, a random nonce per value, and table, column and row id as associated data.
- Plain secrets exist only in memory while used. Whether the pinned Blood version can reliably clear a buffer is **[U]**; until known, secrets stay in Java's vault where possible.
- Transcripts, drafts and open requests are sealed before they reach SQLite (D-46). A kept request is shown, never answerable, until its source confirms it.
- Titles, folder names and addresses are not sealed. This is stated in Settings.
- Android backup and device transfer are disabled for all app data.

## 5. Transport

- Android's TLS stack, system trust store and hostname check. User-installed certificates are not trusted by default. A certificate error has no "continue" button.
- Cleartext is accepted only for the private ranges in D-17, with a permanent "not encrypted" mark. `NetPolicy` checks the **resolved** address, connects to that same address, and repeats the check for every redirect.
- Redirects never carry credentials to another origin and never go from HTTPS to HTTP.
- No secret in a URL. An adapter that cannot avoid it is not accepted.
- Limits for header, body, frame and message sizes are set per request by the adapter and capped by Java.

## 6. Pairing and links

- Accept `http` and `https` only. Reject user info, control characters and over-long input. Show the host before connecting to a new one.
- A further address of a source (D-61) gets a credential of its own. The server there is asked what it is first, without one, and is kept only when it lists a session that the phone knows from the source. When the usual address does not answer, no credential of it goes to another one, and only the usual address can end a sign-in.
- One-use codes are sent once, to one address, and removed from memory. A used code is never retried.
- Clipboard is read only after a tap. A pasted secret is not kept in history.
- `openhub://` links select something to show. No link signs in, sends, approves or changes a setting.

## 7. Approvals

The card must show the exact action, source and folder. These rules hold in every path:

1. Allow is disabled while the text is cut, the source is not live, or the request is already closed.
2. Bidirectional controls, zero-width characters and line breaks inside a command are shown visibly. The command is laid out left-to-right.
3. Allow answers one request id with "once". A wider scope is a separate choice that states its reach.
4. Buttons ignore taps for 400 ms after a card appears or its content changes, and when another window covers them.
5. Nothing approves by swipe, widget, voice, link, plugin, MCP tool or offline queue.
6. Silence, timeout, crash and lost connection never mean Allow.

**A notification never decides** (D-115). None has Allow, Deny or another control that answers. A tap opens the card in the app, after the app lock.

## 8. Untrusted content

- No HTML, script, remote style or font. Markdown becomes neutral blocks.
- Remote images are not loaded automatically: a request would reveal the reader. Images delivered by the source are decoded with size limits (ARCHITECTURE §5.5): only PNG, JPEG, WebP and GIF, by their first bytes, through the decoder of the system, and never SVG or HTML. A failed picture is asked for again only by the user. Their bytes and pixels stay in memory and are never logged or stored.
- An exported session is a plain file with everything in it, also private text, paths and outputs. The app says so and wants a second press. The user chooses the place in the chooser of the system, so no storage permission is needed. The app keeps no copy.
- External links show their full address first and open in the browser after a second tap. Only `http` and `https` without hidden characters open; Blood and Java both check it. An `http` page is marked as not encrypted.
- Text from an agent, tool, plugin or watched event cannot look like app chrome: it is always inside a block that names its origin.
- Terminal escape sequences are parsed for colour and position only; clipboard, title and link sequences are dropped.

## 9. Push

- Content is sealed end to end; the format is in ADAPTERS §5.4. Private keys never leave the phone.
- Android Keystore supports key agreement from API 31. On API 29–30 the P-256 key is held as software key material wrapped by the vault.
- A push is a hint. The app re-reads the request from the source before showing any decision control.
- A box that fails authentication gives the generic alert at most. Its error is not reported to the sender.
- Seen nonces are remembered per route until its expiry, so a replayed box does not alert twice. Rate limit: 20 per source per minute.
- The endpoint is a bearer capability: stored sealed, never shown or logged, revoked when a source is removed.
- A host that sends (from M5) treats the endpoint as untrusted: `https` only, every resolved address checked, no redirect, no private address unless an exception was made at the computer (D-114).

## 10. On the phone

- App lock uses the system biometric or device credential. It covers the app, the share target and what a notification opens.
- No notification contains a command, a path or an output, on the lock screen or elsewhere (D-115). Titles of sessions are left out unless the user turns them on.
- `FLAG_SECURE` is set by `system.secure` while a form has a hidden field or shows a pairing link (D-51), while the scanner is open (D-81), and while a text for another session seems to hold a secret, also while it is typed (D-112). Long hidden fields, such as variables and headers, are readable while they are typed. The rest of this rule is open: it is to be set on pairing, sign-in, lock and secret fields, and on all screens when "Hide in recents" is on.
- Only the launcher activity, share target and push receiver are exported, each with validated input. The receiver of the widgets is not: its broadcasts come from the system (D-131). Pending intents are immutable and explicit.
- A widget shows names of sources and titles of sessions on the home screen, and never what an agent asks, a path or an address. A pressed place only opens a screen; its text is checked again, because any app can start the activity (D-131).
- The manifest has `INTERNET` and `ACCESS_NETWORK_STATE` (D-46), which Android grants without asking. A file is chosen in the system's document chooser, so the app sees that one file and needs no storage permission.
- The camera runs only while the scanner is on the screen (D-80). Its pictures stay in memory until the next one. Neither a picture nor the text of a code is stored, logged or sent anywhere, and a covered app forgets a code that was read (D-81, D-83).
- Permissions are asked at first use: camera, microphone, notifications. No contacts, location or storage-wide permission.

## 11. Gateway, connectors, plugins and MCP

- `openhubd` binds to loopback and refuses a public address without an explicit setting. It checks Host and Origin and uses per-device tokens, stored hashed and revocable.
- The phone pins the key of the gateway at pairing, and OGP is sealed on every path. A tunnel or relay is never what protects the traffic: whoever controls its domain could get a second certificate (D-113).
- It runs as the user, never as root. The phone cannot supply a command line, path or environment value for a connector.
- Agents get only the environment keys their connector names.
- Plugin manifests are data with a strict schema (D-13). They cannot read credentials, answer approvals or name another source.
- MCP tools can ask and notify. `request_approval` returns the user's answer to the calling agent and grants no right in OpenHub or a harness.
- Each MCP client has its own key, limits and visible name.

## 12. Logs, reports and repository

- Logs contain event names, sizes, durations and failure classes. Never a URL, title, path, command, body or token.
- No analytics and no automatic crash upload. "Copy report" shows the redacted text first.
- Fixtures are redacted by a tool and checked by the secret guard (TESTING §3).
- Agent and test sessions use throwaway sources, not the owner's real transcripts.

## 13. Release checklist

- [ ] Signature matches the published fingerprint; version is higher than the last one.
- [ ] Guards pass; merged manifest has no new permission or exported component.
- [ ] Vendored commits match `tools/toolchain.toml`; their known issues were reviewed.
- [ ] TLS failure, redirect, cleartext and DNS-change tests pass.
- [ ] Approval tests pass: cut text, hidden characters, covered window, answered elsewhere, lost connection.
- [ ] A logcat capture of a full session contains no secret or content.
- [ ] From M4: the rules in §14 pass for every tool surface in the release.
- [ ] Owner acceptance is recorded (ROADMAP §1).

## 14. Tools, terminals, files and remote control

Changing a tool can be as powerful as running a command: a hook, an MCP server or a plugin is code on the computer.

0. **Opt-in.** A change of the computer itself needs "Allow changes on this computer" for that source on this phone (D-50). It is off at first, takes a second press, is checked in the shared state, and is neither an approval nor the terminal access of 7.
1. **Exact change.** `change_item` shows the full change before it is sent: every command, argument, path, address, requested right and the scope it applies to. The rules of §7 for cut text, hidden characters, covered windows and closed or offline sources apply here too.
2. **Through the harness.** The phone sends a change only through an operation the harness offers, or one `openhubd` performs on a documented file. Gateway connectors are the exception: they are installed on the computer only (§11).
3. **No silent overwrite.** A change names the revision it was made from; a newer one is shown, not replaced. OpenCode has no revisions of files: the bytes are read again right before the writing and compared. A change within that one request is not noticed.
4. **Installing** names the publisher and origin. For DSH (D-56) the server looks at the package first; what it found is shown, and only a second press that says that new code will run installs it. What carries the connection of the phone cannot be switched, updated or removed there. A catalogue description is the publisher's claim and is labelled so.
5. **Widening rights** (permission mode, rule, sandbox) states its reach and lifetime, needs its own confirmation, and never happens as part of an approval. The shared state asks twice for every subject of `Rights`, whatever an adapter says, and for a typed command that does the same (D-53).
6. **Keys** typed for a provider or MCP server go to the computer over an encrypted connection and are not stored on the phone. A source marked "not encrypted" cannot receive them, and there is no "send anyway" (D-116). App and account sign-in finishes in the user's browser. For OpenCode this holds for every hidden field (D-51): an `http` address gets none, except one of this phone itself, such as the near end of an SSH forward. DSH follows the same rule (D-57); of a key that is there the phone learns only that it is set and where from. Its settings are never read, because they may hold keys (D-60).
7. **Terminal** input is full access to the computer as that user. It is off per source until enabled on the computer. Pasted text with several lines is shown before it is sent. OpenCode has no such switch on the computer: whoever has its password has its terminals. The adapter can do it (D-46), so for such a source the switch is on the phone: "Allow terminal and shell on this phone", for one source at a time, off until the user turns it on with a second press after reading what it means. The state layer refuses every command that lists, opens, watches, types into or ends a terminal, and every shell command, while it is off, whatever a screen asks for. Turning it off leaves a watched terminal at once and forgets its text. It is kept as the id of the source alone and goes when the source is removed. It protects against a mistake and a borrowed phone, not against someone who has the password of the server.
8. **Files** stay inside folders allowed on the computer; the host resolves links before checking. The adapter also refuses `..`, absolute paths and `~` before it asks, because not every server does. Received files are never opened automatically.
9. **Screen, browser and computer control** need consent on the computer, show an indicator there, and end with the screen, the connection or a stop from either side. An approval visible on the shared screen is still answered through its own card where the source provides one.
10. **Microphone** in live voice and meetings has a visible state and a named destination. Voice never approves (§7).
11. **Automations and webhooks** created from the phone show when they run and with which rights. Webhook addresses and secrets stay on the host.
12. **Transfer between devices** (M8) is encrypted end to end and confirmed on both devices.
13. **Text for another session** (D-112) leaves this phone only by a press on the whole text that is shown. It can hold what a stranger wrote, so its origin stands in the first line and every part is fenced; that does not make the text trustworthy, and the rights of the other session still decide what it can do. Lines with a common form of a secret are named before. Text and choices are never stored or logged; only the link is.
