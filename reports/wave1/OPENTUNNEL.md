# OpenTunnel for `openhubd`: research and recommendation

Date: 2026-12-31. OpenTunnel source read at `240657e` (branch `dev`, 2026-12-30), latest release v0.7.0.

**How this was done.** The network worked in this session. The source was cloned and read. Public DNS, certificate logs and GitHub issues were queried. **Not run:** no tunnel was created, no OpenTunnel binary was started, no server was built, and nothing was tested on a phone. Everything about speed and uptime comes from its docs and from users' issues.

Labels: **Verified** (read or measured, with a source `[n]` from §12), **Owner-observed**, **Inferred** (my reasoning), **Unverified**.

## 1. Verdict

**Yes, as an optional path that the user turns on at the computer. Never as the only path, and never as a security layer.**

- It fits D-12 with no change. `openhubd` stays on loopback. An external `opentunnel` program ends TLS on the same computer. The phone needs only an HTTPS address.
- Run the CLI as a separate program. Do not embed the Rust library. Do not use the TypeScript SDK (I-2).
- **The operator cannot read traffic passively. It could still get a second certificate for the name and sit in the middle.** So OGP needs its own sealing and a gateway key pinned at pairing. A tunnel must not be offered for `openhubd` before that exists.
- **The hosted service is not steady enough to depend on.** Users reported outages on several days in December. It moved to new servers on 30 December.
- It does not wake a sleeping phone. It does not replace UnifiedPush.
- Self-hosting is possible but heavy. It does not replace the simple blind relay planned as MESH-12.

Timing: write the rules now, build the phone path in M5 after pairing works, and try computer-to-computer links in M6.

## 2. What it is

### The owner's facts, checked

| Owner-observed | Result |
| --- | --- |
| Rust CLI and server, TypeScript SDK | **Verified** [1] |
| Blind TLS tunnel; the client ends TLS; the server has no plaintext and no key | **Verified** in docs and client code [1][2][5]. "Blind" covers passive reading only; see §3 |
| `<random>.<id>.opentunnel.xyz`, or a named route | **Verified** [1]. Custom domains are not supported [15] |
| Hosted on Fly.io, MySQL, ZeroSSL | **Partly out of date.** MySQL (PlanetScale) and ZeroSSL: **Verified** [3][11]. Fly.io: the README still says so, but a maintainer wrote that they left the old edge on 2026-12-30 at 03:00 UTC [12]. Tunnel names now point to `inferno.anoma.ly`, and one address checked belongs to Vultr [10] |
| Can be self-hosted | **Verified** in docs [3]; not tried |
| Routing by TLS ClientHello/SNI over a WebSocket bridge | **Verified** [2][3] |
| Routes are not authentication | **Verified**; its docs say this plainly [1][4] |
| `--proxy-protocol` is optional | **Verified**; v1 or v2, off by default [2][4] |

### Protocol

- The client makes one WebSocket to `opentunnel.xyz`. It attaches with a bearer token and a list of routes. **Verified** [2].
- For each visitor the server sends `open` (visitor address, SNI, ALPN), then the raw TLS bytes in frames of up to 32 KiB. **Verified** [2].
- The client ends TLS and copies the plain bytes to a local port. It does not read or change HTTP. **Verified** [4][5].
- Only TCP with TLS on port 443. No UDP and no HTTP/3. No HTTP/2 to the visitor. **Verified** [14]. WebSocket and event streams over HTTP/1.1 should pass, because bytes are only copied. Event streams are confirmed by a maintainer [14]. WebSocket is **Inferred**.
- A connection with no traffic for 15 minutes is reset. **Verified** [3]. An older maintainer answer says idle streams are not cut [14]; the server document is newer. OGP needs its own ping.
- A lost bridge cuts every open visitor connection. **Verified** [13].

### How the certificate is made without the key leaving

1. The client creates a P-256 key on the computer. **Verified** in code [5].
2. It sends only a signing request for `<id>.opentunnel.xyz` and `*.<id>.opentunnel.xyz`. **Verified** [2][5].
3. The server proves control of the domain to ZeroSSL with a DNS record in its own Cloudflare zone. **Verified** [3].
4. The client downloads the finished certificate. **Verified** [2].
5. Renewal starts 30 days before expiry and reuses the same request. **The key therefore stays the same until the tunnel is deleted.** **Verified** [2]. This makes key pinning practical.

### Accounts and limits (hosted defaults)

| Item | Value | Label |
| --- | --- | --- |
| Account | None. A token is shown once and saved on the computer | **Verified** [2][3] |
| Lost token or key | A new tunnel and a new address | **Inferred** |
| New tunnels per network address | 30 an hour on average, 10 at once | **Verified** [3] |
| New certificates per tunnel | 5 a day | **Verified** [3] |
| Routes | 128 per attach, 256 per tunnel | **Verified** [2][3] |
| Open connections | 256 per bridge, 1024 per tunnel on one server | **Verified** [3] |
| Unused tunnel | No automatic renewal after 90 days without a connection; it renews on the next connect | **Verified** [2] |
| Monthly traffic, price, uptime promise | None found | **Unverified** |
| Privacy policy or terms | `/privacy` and `/terms` on the site return 404 | **Verified** on 2026-12-31 |

### Self-hosting needs

| Need | Detail | Label |
| --- | --- | --- |
| Domain | Names for `<id>.<domain>` and `<route>.<id>.<domain>` must reach the server | **Verified** request flow [3]; exact DNS records **Inferred** |
| DNS control | Cloudflare token, or a script for another DNS host. DNS-01 is required for wildcards | **Verified** [3] |
| Certificate authority | ACME with external account binding. The code refuses to issue without those two values | **Verified** [6]. So Let's Encrypt, which does not use them, will not work unchanged: **Inferred** |
| Database | MySQL 8 | **Verified** [3] |
| Ports | Public 443. Port 80 is optional. Printed links assume 443, so other ports give broken links | **Verified** [3][16] |
| Program | Build from source or its Dockerfile. The server is not in the release files | **Verified** [1][17] |
| Clients | Set `OPENTUNNEL_API` | **Verified** [1] |

### Licence and maturity

- MIT. **Verified** [18]. It is compatible with OpenHub (D-22).
- Repository created 2026-03-30. 921 stars. 13 open items. Still 0.x. **Verified** [17].
- Releases came fast in October, then slowed: v0.5.0 on 10 October, v0.7.0 on 24 November. **Verified** [17].
- The protocol is written down, with test vectors shared by both clients. New versions get a new name, and old clients keep working. **Verified** [2]. This is a good sign.
- Outside pull requests are not accepted. **Verified** [1]. Problems go upstream as issues.
- Programs exist for Linux and macOS on x64 and arm64. There is none for Windows, and `cargo install` fails there. **Verified** [1][19].
- No security policy file and no published advisory were found. **Verified** absent on 2026-12-31. No independent audit was found: **Unverified**.
- An unauthenticated message could once crash a server task. It was reported in October and is closed. **Verified** [20].

### December reliability

All from public issues. These are user reports unless a maintainer is named.

- 9 December: TLS stalled for every name for hours [21].
- 9 to 21 December: one tunnel served about 7% of connections while another on the same host worked. Still open [22].
- 16 to 19 December: TLS timeouts again. Still open [23].
- 18 December: 300 to 1300 ms of extra delay from Brazil [24].
- 30 December: failures in China after the server move. A maintainer confirmed the cause and changed DNS [12].
- After a silent connection loss, a client can wait 50 to 80 seconds before its route is free. Still open [25].
- One reporter first blamed the service, then found that most drops were a sleeping computer [13].

**During several of these the tunnel said "online" while phones could not connect.** OpenHub must not show that state as proof (I-10).

## 3. Trust boundary

```text
phone ──TLS──▶ OpenTunnel server ──same TLS bytes──▶ opentunnel client ──plain, loopback──▶ openhubd
               sees name, address,                   ends TLS; owns key                    must check
               size, time                            runs as the user                      every device
```

**Who controls the name?** Anomaly does, through the domain, the Cloudflare zone and the ACME account. **Verified** [3][10].

**Who could get another certificate for it?**

- Anyone who controls that DNS zone can pass a DNS check for any name below it. That means Anomaly, Cloudflare, someone who steals the DNS token, or the domain registrar. **Inferred** from how DNS-01 works.
- The public code refuses a request for another tunnel's names. **Verified** [6]. That protects against other users. It does not protect against the operator, who can run other code.
- No CAA record was found for `opentunnel.xyz`. No rule therefore limits which authority may issue. **Verified** by DNS query [10].
- A maintainer accepts that a CAA record tied to the user's own account "would cover the mitm part" for a future custom-domain feature. **Verified** [15]. That feature does not exist.
- A false certificate should appear in the public logs. Nobody at OpenHub watches them, and it would be seen only afterwards. **Inferred**.

**So a normal TLS check on Android proves "a certificate for this name". It does not prove "my computer".**

**The bare name is weaker still.** Certificates for `*.opentunnel.xyz` from other authorities are in the public logs, the newest dated 2026-09-23. **Verified** [9]. Such a certificate covers `<id>.opentunnel.xyz` but not `<route>.<id>.opentunnel.xyz`. Never use the `@` route.

**What is public or visible?**

- The tunnel id is public. It is in certificate logs; one query returned 3,365 entries for the domain. **Verified** [9].
- The route name is not in those logs. It has 64 random bits. Guessing it is not realistic. **Verified** [5], conclusion **Inferred**.
- The route name is still not a secret. It is sent in clear in SNI and in the DNS lookup. The local network, the DNS resolver and OpenTunnel can see it. **Inferred** from TLS and DNS.
- A readable name such as `api` can be guessed, because the id is public. **Inferred**.

**On the computer.** The client sees all plaintext. Any program of the same user can read the key and token files. This is the same limit that D-96 already states for one computer.

## 4. Threats

| Threat | What OpenTunnel gives | What OpenHub must do |
| --- | --- | --- |
| Server reads traffic | It carries TLS it cannot open | Seal OGP anyway |
| Operator or DNS thief gets a second certificate | Nothing | Pin the gateway key from the QR code. Seal inside TLS. Refuse on mismatch, with no "continue" |
| Someone learns or guesses the address | 64 random bits | Require a paired device for everything. Before that, give one generic answer without name or version |
| Someone tries pairing codes from outside | Nothing | Pair on the local network or by scanning the QR at the computer. Code works once and for 5 minutes. Limit tries |
| Request looks local | Nothing. It arrives from `127.0.0.1` with any `Host` the visitor chose | Use a separate loopback port for the tunnel. Serve no local-only function there, above all not `openhubd mcp` |
| Replay by the server | TLS stops replay of recorded bytes | Per-connection keys, counters and unique command ids. A repeated Allow has no second effect |
| Old approval sent late | Nothing | Approval names request id and content. The gateway checks that it is still open (I-8) |
| Metadata at a third party | Server handles tunnel id, route, visitor address, times and sizes. Its analytics code sends tunnel id, byte counts and durations; no visitor address was seen in the connection event [7] | Say so before the user turns it on. No session name or title in a route name |
| Metadata in local files | The client log holds route names and visitor addresses, in a private folder [2] | Never copy that log into an OpenHub report (I-9) |
| Flooding by someone with the address | 256 connections per bridge | Limit unauthenticated connections and time. "New address" action |
| Service down, blocked or moved | Reconnects with backoff | Keep other addresses. Test the path end to end. Say "Not reachable through the tunnel" |
| `openhubd` stops but the tunnel stays | The CLI service starts at login by itself. Another program could take the port | Run the client as a child that ends with `openhubd`. The pinned key also protects the phone |
| Bad or changed client program | Installer checks a checksum from the same release page [8] | User installs it. OpenHub does not download it. Test a version range |

**Two layers are needed.** Layer 1 is Android TLS with system trust, unchanged (SECURITY §5). Layer 2 is OGP: a handshake that proves the pinned gateway key and the paired device key, then sealed frames. A bearer token alone is not enough: a server in the middle could take it and use it.

**Optional third check.** The phone can also pin the tunnel's TLS key, because it survives renewal. It is cheap, but it breaks when the tunnel is deleted and made again. It must not replace layer 2.

**This also touches OpenCode.** `opencode pair --remote` uses the same service, and OpenCode has no OGP layer. The certificate risk applies there today. A pin of the TLS key at pairing would help. That needs its own small study.

## 5. Fit with `openhubd`

### Phone to gateway: good fit

- The address is ordinary HTTPS. The app needs no tunnel code, no VPN permission and no new library. I-13 holds.
- OGP uses one WebSocket. The Java transport already has WebSocket support (ADAPTERS §6).
- The phone must offer HTTP/1.1.
- The gateway must accept the tunnel name in its Host check, and only on the tunnel port.
- Ping at least every 10 minutes while connected. Shorter times cost battery (I-12), so measure.
- Trust of the ZeroSSL chain on Android 10 is **Unverified**. Test it.

### Computer to computer: possible, with one open problem

- D-100 already puts "tunnel" second, after direct. Envelopes are sealed on every path, so the operator learns only metadata.
- One computer publishes an address, and the other dials it. Only one side needs a tunnel.
- **Open problem: the dialling side needs a TLS client.** The OpenTunnel CLI has no "connect to a tunnel" command [1]. D-12 avoids Blood's unaudited TLS. Choices: a small vetted external TLS program, Rust under D-12's fallback, or Blood TLS as a plain carrier for data that is already sealed. **GW-01 should answer this.** The push sender needs outgoing HTTPS too, so the question exists without tunnels.

### Alerts: little help

- A tunnel lets the phone reach the computer. It does not let the computer wake the phone.
- Link mode can use the tunnel while it holds a connection. Bridge drops will end that connection.
- Sealed push through UnifiedPush goes outward from the computer. It needs no tunnel.
- After a push, the phone can use the tunnel to re-read the request before it shows Allow. That is the useful part.

### Language: external program

| Way | Judgement |
| --- | --- |
| External CLI | **Choose this.** Keeps D-12 and one language. The user updates it. A crash stays separate |
| Rust crate inside `openhubd` | No. Large dependency tree. Reconsider only if GW-01 fails and `openhubd` becomes Rust |
| TypeScript SDK | No. I-2 |
| Own client in Blood | No. It would need TLS server code in Blood, which D-12 avoids |

The CLI has no JSON output that I found. Its status text and control socket are not a documented interface. The files in its protocol document are: `tunnel.json` holds the hostname, and the profile TOML holds the routes [2]. Read `tunnel.json`. Do not parse printed text.

### Alternatives

| Path | Who can read content | Needs | Best for |
| --- | --- | --- | --- |
| OpenTunnel | Nobody passively; operator by an active attack | One program, no account | Quick reach without an own domain |
| Tailscale | Nobody passively; its key server is trusted unless locked down | Account, app on both sides, Android VPN slot | Steady personal use. **Suggest first to people who already have it** |
| cloudflared | Cloudflare ends TLS and can read it | Account and own domain for a lasting name | People already on Cloudflare. OGP sealing is vital |
| Own relay (MESH-12) | Nobody; sees ids, sizes, times | A server the user runs, and code we must write | People who want no third party |
| SSH forward | Nobody, if the host key is checked | Reachable SSH server and an SSH app on the phone | Experts |

The Cloudflare statement is confirmed by an OpenTunnel maintainer [14]. The rest of the rows on Tailscale, cloudflared and SSH is general knowledge and was **not checked** in this session.

## 6. Recommendation

| When | What |
| --- | --- |
| Now | Correct the documents. Put tunnel rules into the OGP specification (allowed by D-93) |
| M4 | Nothing new for OpenCode addresses. Study TLS key pinning for them |
| M5, after GW-03 | Optional OpenTunnel path for the phone. Off by default |
| M6 | Try it for links between computers, after MESH-09 |
| Not planned | Hosting a relay for users, bundling the client, embedding the library |

**Conditions before it ships:** OGP sealing and key pinning work, the tunnel port is separate, and the path was tested from a mobile network.

### Exact config surface (proposal)

Host file, readable by the owner only:

```toml
[reach.opentunnel]
enabled = false                    # only the user, on this computer
command = "opentunnel"             # name or absolute path; never sent by the phone
profile = "openhub"                # separate from the default profile used by other apps
api = "https://opentunnel.xyz"     # or a self-hosted server
listen = "127.0.0.1:0"             # own port, tunnel traffic only; 0 = pick once and keep
```

Commands on the computer:

```text
openhubd reach opentunnel on       shows the notice, asks yes or no, then sets up
openhubd reach opentunnel off      stops the client, keeps the address
openhubd reach opentunnel renew    makes a new route name; the old address stops
openhubd reach opentunnel remove   deletes the tunnel; needs --yes
openhubd reach status              path, address, last time a phone got through
```

Fixed rules, not options:

- Random route only. No `@`, no readable name.
- Only the `listen` port is routed. No other port, and no port chosen by the phone.
- PROXY protocol stays off in version 1. If rate limits by visitor are needed later, use `v2` on this port only.
- The phone may see the state. It cannot turn the tunnel on.

**Start sequence.** Bind the port first. The first setup uses `opentunnel --profile openhub route add 127.0.0.1:<port>`, because this creates the tunnel. That command also installs a login service. So run `opentunnel --profile openhub down` next, then run `opentunnel --profile openhub serve` as a child. Pass `--api` when it is not the default. This order comes from reading the code [5] and is **not tested**.

**On the phone:** nothing to configure. The pairing code carries the addresses and the gateway key. The source shows "Through a tunnel" (ECOSYSTEM §4.3).

**Decision record needed:** one new entry: "OpenTunnel is an optional external path; OGP is sealed on every path; the gateway key is pinned at pairing". It adds to D-12 and D-100 and changes neither.

## 7. Risks

| Risk | Chance | Answer |
| --- | --- | --- |
| Hosted service fails again | High | Optional path, honest state, keep other addresses |
| OGP sealing has a mistake | Medium | Test vectors, a second implementation and a second reader, as D-100 asks |
| CLI changes its commands or files | Medium | Supported version range; clear error; no guessing |
| Free service ends, gets limits or terms | Medium; nothing is promised | Self-host setting; other paths |
| Users think "blind" means "safe to leave open" | Medium | Notice at setup; device check for everything |
| Same-user program reads the key | Low to medium | State the limit; pinned OGP key; remove and pair again |
| No Windows program | Certain today | Say that it is not available there |

## 8. What to tell the owner

> OpenTunnel gives your computer a web address that your phone can reach from anywhere. You need no account, and OpenHub runs no server.
>
> The company in the middle cannot simply read your traffic. But it owns the address, so in theory it could pretend to be your computer. We therefore add our own lock: the phone learns your computer's key when you scan the code, and it refuses anyone else.
>
> The company can still see when you connect, from which network address, and how much data moves.
>
> The address is not a password. Anyone who has it can knock, but only your paired phone gets in.
>
> The service is young and had several bad days in December. Use it as an extra way in, not the only one. If you already use Tailscale, keep it as the first choice.
>
> It does not make alerts arrive faster on a sleeping phone.
>
> You turn it on at the computer. It is off until you do.

**Question for the owner:** may M5 include this optional path, on condition that OGP sealing is finished first? I recommend yes.

## 9. Issue specs

Ids are local. Nothing was filed.

### OT-01 · Correct the tunnel facts in the documents

- **Labels:** `type/docs` `area/gateway` `area/security` `priority/p2` · **Milestone:** now
- **Scope:** ECOSYSTEM §4.3 and its table, the OpenTunnel row in DECISIONS, SECURITY §5 and §11.
- **Accepted when:**
  - [ ] The protocol is no longer marked **[U]**, and the source commit is named
  - [ ] The text says that the operator could obtain a second certificate
  - [ ] Route names are described as visible on the network, not only as "not authentication"
  - [ ] The decision record of §6 is accepted or refused by the owner

### OT-02 · OGP: pinned gateway key and sealed frames on every path

- **Labels:** `type/spec` `area/gateway` `area/security` `priority/p1` · **Milestone:** M5 gate · part of GW-02
- **Scope:** handshake, key in the QR code, frame sealing, replay rules, key change, revocation.
- **Accepted when:**
  - [ ] A test server in the middle with a valid certificate for the name learns no token or content and can change nothing
  - [ ] A wrong gateway key stops the connection, with no way to continue
  - [ ] Replayed, reordered and dropped frames are detected; a repeated command acts once
  - [ ] Test vectors exist, and a second person has read the design

### OT-03 · Decide how `openhubd` makes outgoing TLS connections

- **Labels:** `type/research` `area/gateway` `area/security` `priority/p1` · **Milestone:** M5 gate · part of GW-01
- **Scope:** push sending and dialling another computer. Compare an external program, Rust and Blood TLS.
- **Accepted when:**
  - [ ] Each choice was run against a real HTTPS server and against a wrong certificate
  - [ ] One choice is recorded as a decision with its limits

### OT-04 · Optional OpenTunnel path for the phone

- **Labels:** `type/feature` `area/gateway` `area/security` `priority/p2` `status/blocked` · **Milestone:** M5 · **Depends on:** OT-02, GW-03, GW-07
- **Scope:** the config and commands of §6, the separate port, the child process, the notice, the state.
- **Accepted when:**
  - [ ] Off by default; the phone cannot turn it on
  - [ ] The tunnel port answers nothing useful to an unpaired caller and offers no local-only function
  - [ ] A forged `Host: localhost` and forged forwarding headers change nothing
  - [ ] Stopping or killing `openhubd` ends the client; no login service is left behind
  - [ ] Missing, too old and too new CLI versions each give a clear message
  - [ ] "Reachable" is shown only after a phone got through, with its age
  - [ ] No address, route, token or client log line appears in OpenHub logs

### OT-05 · Test the tunnel path on a real phone

- **Labels:** `type/research` `area/gateway` `area/performance` `priority/p2` `status/blocked` · **Milestone:** M5 · **Depends on:** OT-04
- **Scope:** mobile data, Wi-Fi, Android 10 and a current version, the hosted service, throwaway data only.
- **Accepted when:**
  - [ ] The certificate chain is accepted on Android 10 without any exception
  - [ ] Connect time, round trip and drops over 24 hours are recorded beside a direct or Tailscale path
  - [ ] Bridge loss, computer sleep and a network change recover without a repeated command
  - [ ] Idle battery use stays within PERFORMANCE

### OT-06 · Pin the TLS key for OpenCode tunnel addresses

- **Labels:** `type/research` `area/opencode` `area/security` `priority/p2` · **Milestone:** M4
- **Scope:** can the phone learn the key safely at pairing, and what happens when the tunnel is made again?
- **Accepted when:**
  - [ ] The key is shown to survive one real renewal, or the opposite is recorded
  - [ ] A written choice: pin from the pairing code, trust on first use, or state the risk only
  - [ ] A changed key never leads to a silent connection

### OT-07 · Tunnel path between two computers

- **Labels:** `type/feature` `area/agent-mesh` `area/security` `priority/p2` `status/blocked` · **Milestone:** M6 · **Depends on:** MESH-09, OT-03, OT-04
- **Scope:** one side publishes, the other dials. Direct is tried first.
- **Accepted when:**
  - [ ] The same sealed envelopes are used on direct and tunnel paths
  - [ ] The path in use is shown
  - [ ] Losing the tunnel in the middle of a message gives one effect or "unknown", never two

### OT-08 · Try a self-hosted OpenTunnel server

- **Labels:** `type/research` `area/gateway` `priority/p3` · **Milestone:** M6, before MESH-12 is built
- **Scope:** throwaway domain, MySQL, ZeroSSL. Compare the effort with MESH-12.
- **Accepted when:**
  - [ ] Setup steps, cost and memory use are recorded
  - [ ] It is known which certificate authorities work
  - [ ] A recommendation says whether MESH-12 is still needed

## 10. Not verified

- Real speed, uptime and behaviour from the owner's networks.
- That the hosted servers run the public code.
- What the hosting providers and Cloudflare log, and for how long. No privacy text was found.
- Whether logs beyond the parts I read hold visitor addresses. A rate-limit table does hold the address of the computer that creates a tunnel [3].
- The ZeroSSL chain on Android 10.
- The start sequence of §6, and self-hosting.
- That key and certificate stay matched through a real renewal. Only documents and code were read.

## 11. Working notes

Research files are in `/tmp/ot-8ut1` (source clone) and `/tmp/ot-crt.json` (certificate log answer). They can be deleted. Other people's changes were present in the repository during this work; none are mine. The answers to D-93 and D-100 ("accepted") come from that uncommitted text.

## 12. Sources

All read on 2026-12-31. Source files are at commit `240657e43f90329e21634f7fd5142446c314ff5b`, under `https://github.com/anomalyco/opentunnel/blob/240657e/`.

1. README and CLI README: https://github.com/anomalyco/opentunnel/blob/240657e/README.md , https://github.com/anomalyco/opentunnel/blob/240657e/packages/cli/README.md
2. Protocol: https://github.com/anomalyco/opentunnel/blob/240657e/docs/protocol.md
3. Server: https://github.com/anomalyco/opentunnel/blob/240657e/docs/server.md
4. Trust boundary: https://github.com/anomalyco/opentunnel/blob/240657e/docs/trust-boundary.md
5. Client code: `crates/opentunnel/src/provision.rs`, `crates/opentunnel/src/tunnel.rs`, `crates/opentunnel-cli/src/main.rs`, `config.rs`, `daemon.rs`
6. Certificate checks and issuing: `crates/opentunnel-server/src/csr.rs`, `acme.rs`
7. Analytics: `crates/opentunnel-server/src/analytics.rs`, `relay.rs`, `service.rs`
8. Installer: `packages/website/public/install`
9. Certificate logs: https://crt.sh/?q=opentunnel.xyz
10. DNS over HTTPS queries to https://cloudflare-dns.com/dns-query (A, NS, CAA, PTR); address owner: https://rdap.arin.net/registry/ip/104.238.167.228
11. Deployment files: `fly.toml`, `thermite.js`, `.github/workflows/deploy-inferno.yml`
12. Server move and China failures: https://github.com/anomalyco/opentunnel/issues/122 , https://github.com/anomalyco/opentunnel/issues/116
13. Bridge resets, with the reporter's correction: https://github.com/anomalyco/opentunnel/issues/96
14. Maintainer on Cloudflare, HTTP/2, HTTP/3 and event streams: https://github.com/anomalyco/opentunnel/issues/28
15. Custom domains and CAA: https://github.com/anomalyco/opentunnel/issues/67
16. Ports other than 443: https://github.com/anomalyco/opentunnel/issues/118
17. Repository and releases: https://api.github.com/repos/anomalyco/opentunnel , https://github.com/anomalyco/opentunnel/releases
18. Licence: https://github.com/anomalyco/opentunnel/blob/240657e/LICENSE
19. Windows: https://github.com/anomalyco/opentunnel/issues/95
20. Server panic: https://github.com/anomalyco/opentunnel/issues/51
21. 9 December: https://github.com/anomalyco/opentunnel/issues/102
22. One tunnel at 7%: https://github.com/anomalyco/opentunnel/issues/104
23. 16 December: https://github.com/anomalyco/opentunnel/issues/110
24. Delay from Brazil: https://github.com/anomalyco/opentunnel/issues/114
25. Route conflict wait: https://github.com/anomalyco/opentunnel/issues/123
