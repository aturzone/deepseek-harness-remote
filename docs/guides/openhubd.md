# openhubd and the hub model

OpenHub treats a **hub** as the computer that runs harnesses and agents. `openhubd` is the small
gateway on that computer: it owns the hub identity, starts harness servers on request, and hands
the phone the connection details for each harness binding. The phone still speaks the normal
adapter protocol to each harness; the gateway only manages the machine and its harnesses.

This gateway works on a private address (loopback, LAN, an SSH/adb forward, a user-run gated path
tunnel, or the optional OpenTunnel path described below) with a bearer token printed in the pairing
code. It has no relay and no OGP Noise channel yet; do not expose its port directly to the public
internet.

## Build and run on the computer

```sh
tools/build-gateway
```

This writes `dist/openhubd` and `dist/gateway-providers.json`. The provider file is built from
the adapter descriptors under `core/adapter/*/host-provider.json`; the gateway itself names no
harness.

Run the gateway on the computer. Use its loopback address for a local test (with an adb/ssh
forward from the phone), or a concrete LAN address the phone can reach:

```sh
./dist/openhubd serve \
  --bind 127.0.0.1 --port 47800 --name "Studio" \
  --providers dist/gateway-providers.json \
  --home "$HOME/.local/share/openhub-gateway"
```

The first run creates `$HOME/.local/share/openhub-gateway/gateway.state` (the hub id, display
name and a random 256-bit token). Keep this file private; it is the hub credential.

The provider binaries must be installed and on `PATH` (`opencode`, `pi-web`, `dsh`), or pointed
at explicitly with `OPENHUB_PROVIDER_<KIND>_BIN` (for example `OPENHUB_PROVIDER_PI_BIN`). The
gateway starts each provider in its own directory under the home and its own log
`$HOME/.local/share/openhub-gateway/harness/<kind>.log`.

## Through your own path tunnel (remote use)

When the computer already has a private remote-access edge with a path port gateway (for example a
signed-in reverse tunnel that maps `https://<edge>/<secret>/p/<port>/` to `127.0.0.1:<port>`), the
gateway and its harnesses can be reached through that same edge. Nothing has to be exposed publicly:
the edge login gate stays in front, and the gateway's bearer token is still required on every request.

Run `openhubd` on loopback with the base of the port gateway as `--public-base` (no trailing slash):

```sh
./dist/openhubd serve --bind 127.0.0.1 --port 47800 --name "Studio" \
  --providers dist/gateway-providers.json \
  --public-base "https://<your-edge>/<secret-path>/p"

./dist/openhubd pairing --bind 127.0.0.1 --port 47800 --home "$HOME/.local/share/openhub-gateway" \
  --public-base "https://<your-edge>/<secret-path>/p"
```

The pairing JSON then carries `https://<your-edge>/<secret-path>/p/47800` as its `url`; the phone
shows only the host (the path is never drawn in the address). On the first connect the phone sees the
edge sign-in page and asks for the edge username and password in the normal Connect form. It keeps
the resulting `ra_session` cookie and a refreshable sign-in inside the sealed gateway credential and
sends the cookie only to that host, on the gateway and on every harness under the hub. Harness
addresses created through the gateway are `<public-base>/<harness-port>`, so the same path gateway
carries the harness endpoints too (WebSocket and event streams included). A session stays valid while
the phone refreshes it; after a long offline period sign in again from Connect.

Keep the pairing JSON and the secret path out of chats, issues and logs. If the edge has no login
gate, do not use it: the gateway bearer token alone is not a replacement for the edge gate.

## Through OpenTunnel (optional)

OpenTunnel is an optional external program, not bundled or downloaded by OpenHub. Install
`opentunnel` (0.7.0 was tested) and provision a profile with the OpenTunnel CLI first; for example
`opentunnel --profile openhub up` and then `opentunnel --profile openhub status` to confirm the
hostname and certificate. The profile keeps its private key and `certificate.pem` under
`$XDG_DATA_HOME/opentunnel/<profile>/` (falling back to `~/.local/share/opentunnel/<profile>/`).

Run the gateway on loopback with `--opentunnel-profile` (use `--opentunnel-bin PATH` if the CLI is
not on `PATH`, and `--opentunnel-data DIR` only for a non-standard data root in tests/deployments):

```sh
./dist/openhubd serve --bind 127.0.0.1 --port 47800 --name "Studio" \
  --providers dist/gateway-providers.json --opentunnel-profile openhub

./dist/openhubd pairing --bind 127.0.0.1 --port 47800 --name "Studio" \
  --home "$HOME/.local/share/openhub-gateway" --opentunnel-profile openhub
```

`--public-base` and `--opentunnel-profile` are mutually exclusive. At `serve` startup the gateway
prepares OpenTunnel routes for its own port and for every configured provider port (for the three
providers: 47810, 47811 and 47812) before it starts listening. Routes stay fixed while it serves, so
adding or removing a harness does not edit a route or reconnect the tunnel. Route names are random
and should be kept private; the startup line names only the profile.

The pairing JSON then carries the gateway route URL plus `pin` and `pin_host`:

- `pin` is the lower-case SHA-256 of the leaf certificate found in the profile's `certificate.pem`.
- `pin_host` is the tunnel hostname suffix (for example `<tunnel-id>.opentunnel.xyz`). The phone
  keeps both sealed in the gateway credential and requires the same leaf certificate on every
  request whose host equals or is a subdomain of `pin_host`: the gateway and every harness route.
  The normal TLS hostname check still runs; a certificate mismatch fails with a certificate error
  before any request is sent.

The OpenTunnel operator controls the domain and could issue another certificate, so this pin is
required for the path. It is not the sealed OGP channel of `docs/plans/OGP-V1.md`, which is still
open. Harness routes are minted at startup for all configured provider ports; if you change the
provider list or ports, restart the gateway. The gateway does not delete the profile's routes when it
stops, so a later run reuses them. `tools/install-gateway.sh` accepts
`OPENHUB_OPENTUNNEL_PROFILE` (and optional `OPENHUB_OPENTUNNEL_BIN`) instead of
`OPENHUB_PUBLIC_BASE` to start the gateway on this path.

## Set up the hub through the first harness

`tools/install-gateway.sh` is published with the `hub-gateway-0.1.0` release. A phone that already
has a live **direct** harness under a hub can use **Hub → hub → Set up hub on this computer**.
After the confirmation the phone starts a session on that harness whose prompt asks its agent to run
one command on the computer:

```sh
curl -fsSL https://github.com/aturzone/openhub/releases/download/hub-gateway-0.1.0/install-gateway.sh \
  | OPENHUB_NAME='<hub name>' [OPENHUB_PUBLIC_BASE='<path-gateway base>'] sh
```

The command installs `openhubd` and its provider descriptors under `~/.local/share/openhub-gateway`,
starts the gateway (loopback when a public tunnel base or OpenTunnel profile is given, otherwise all
interfaces so the LAN can reach it), and prints the pairing JSON. It accepts
`OPENHUB_PUBLIC_BASE` or `OPENHUB_OPENTUNNEL_PROFILE` (not both). The phone watches that session's answer for the code
between `<<<OPENHUB-PAIRING` and `OPENHUB-PAIRING>>>`, then continues through the normal Connect
screen (including the edge sign-in when the hub is reached through a tunnel). The gateway joins the
**same** hub and the direct binding stays as it is. The harness agent executes the command under its
own permissions; the user still has to approve whatever that harness asks.

The prebuilt gateway in this release is Linux x86_64. On another system install the gateway from
source and start it as above; the phone's Connect screen can still pair its JSON manually.

## Pair the phone

Print the pairing object while the gateway runs with the same flags:

```sh
./dist/openhubd pairing \
  --bind 127.0.0.1 --port 47800 --name "Studio" \
  --home "$HOME/.local/share/openhub-gateway"
```

The printed JSON (`openhub`, `hub`, `name`, `url`, `token`, plus optional `pin` and `pin_host` on
the OpenTunnel path) is what the QR code on the computer holds. In the app, open
**Hub → Connect a hub → Scan code** (or paste the pairing JSON into the address field; the token is
taken out of the address at once). On success the hub appears with one management binding and the
gateway's harness catalog.

The pairing payload contains the bearer token: never paste it into a chat, an issue or a log.
`openhubd serve` never prints the token. `openhubd forget` writes a new identity and token; the
phones then have to pair again.

## Add harnesses from the phone

1. Open the hub in the app. Its **Hub gateway** row leads to the gateway binding.
2. Enable **Allow changes** on that binding (the normal second-press consent).
3. Back in the hub, tap **Add harness**, choose a harness the gateway offers, and confirm. The
   gateway starts it, the phone seals the harness credential, and the new harness appears under
   the same hub as its own binding with its real adapter.
4. Repeat for a second harness or kind. New sessions then choose **Hub → Harness → Agent**.
5. A harness added through the gateway has **Stop harness** on its row (after the normal
   confirmation). The gateway verifies that the owned process ended and reports pending, stopped,
   failed, refused, offline, unavailable or unknown truthfully. Stopping never forgets the phone
   binding, sign-in or history: **Forget on this phone** is a separate confirmation under Source.
   If the gateway process was restarted and no longer knows a harness it started earlier, it checks
   the pid file and process start identity before signalling; a stale or unrelated process is left
   running and refused.
6. A live direct harness under another hub on this phone can be attached to this hub from
   **Attach an existing harness**, after a confirmation naming the harness and both hubs. Its
   sessions and sealed credential follow the binding and the old hub disappears when it is empty.

If the phone only knows a harness that is already running on another endpoint, connect that
endpoint directly as before; attaching it to an existing hub is an explicit verified action.
The gateway refuses to start a provider whose binary is missing or fails to become ready, and
reports the reason on the phone instead of inventing a state.

## What the gateway API carries

All `/v1/*` routes require `Authorization: Bearer <token>` and refuse browser `Origin` /
`Sec-Fetch-*` headers and CORS preflights. Responses are `application/json` with `no-store`.

| Route | Purpose |
| --- | --- |
| `GET /v1/hub` | Hub id/name/version and the harness list with `installed` / `running` / `detail` |
| `GET /v1/harnesses` | The same harness offers |
| `POST /v1/harnesses/add` `{"kind":"…"}` | Start (or return) a harness and return its adapter id, address and credential for one binding |
| `POST /v1/harnesses/remove` `{"kind":"…","operation":"…"}` | Stop the owned harness process within a bounded wait and return `{ok, status, operation, kind, detail, pid}`. `status` is `stopped` only after verified exit; `failed`, `refused` or `unavailable` is reported otherwise. The phone binding is never removed by this route. |

The response to `add` carries the harness credential to the phone over this private channel.
The credential is sealed in the phone vault like every other source credential (I-9) and is
never written into a screen, snapshot, log or fixture.

## Limits and next work

- The channel is local/LAN HTTP, a user-run gated HTTPS path tunnel, or an optional external
  OpenTunnel profile whose leaf certificate is pinned by the phone, with a bearer token. It is not
  the sealed OGP channel of `docs/plans/OGP-V1.md`; no relay or un-gated public listener is
  provided. Do not expose the gateway port directly.
- The harness-run bootstrap asks the harness's agent to run the install command; the phone does not
  transport the binary itself, and there is no non-Linux prebuilt gateway in the 0.1.0 release.
  Providers must already be installed for the hub user (`dsh`, `opencode`, `pi-web`).
- A gateway restart recognises still-running harness processes from their pid files only when the
  recorded process start time still matches. Stale or unrelated processes are not
  signalled. It cannot recover a lost harness credential; adding that kind again restarts it.
- Old gateway replies without `status` are treated as unverified/unknown, never as stopped.
- Hub-level agent aliases/defaults and the sealed OGP transport remain open under #192/#193.


## Verified lifecycle outcomes (G01-R2)

`POST /v1/harnesses/remove` echoes the exact `operation` and `kind` and reports a verified
status. A stop is `stopped` only after the gateway has observed the owned process gone using its
`/proc/<pid>/stat` start identity; missing/unreadable/malformed observations are unknown and retain
recovery metadata. Replacement (`add`) refuses to start while an earlier process has an unresolved
termination outcome, and metadata-write failure does not leave an unowned child. Existing persisted
operations are restored as honest `unknown` recovery evidence rather than repeated automatically.
