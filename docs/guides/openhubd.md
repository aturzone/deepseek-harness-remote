# openhubd and the hub model

OpenHub treats a **hub** as the computer that runs harnesses and agents. `openhubd` is the small
gateway on that computer: it owns the hub identity, starts harness servers on request, and hands
the phone the connection details for each harness binding. The phone still speaks the normal
adapter protocol to each harness; the gateway only manages the machine and its harnesses.

This early gateway works on a private address (loopback, LAN or an SSH/adb forward) with a bearer
token printed in the pairing code. It has no public tunnel, no relay and no Noise channel yet;
do not expose its port to the public internet.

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

## Pair the phone

Print the pairing object while the gateway runs with the same flags:

```sh
./dist/openhubd pairing \
  --bind 127.0.0.1 --port 47800 --name "Studio" \
  --home "$HOME/.local/share/openhub-gateway"
```

The printed JSON (`openhub`, `hub`, `name`, `url`, `token`) is what the QR code on the computer
holds. In the app, open **Hub → Connect a hub → Scan code** (or paste the pairing JSON into the
address field; the token is taken out of the address at once). On success the hub appears with
one management binding and the gateway's harness catalog.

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
| `POST /v1/harnesses/remove` `{"kind":"…"}` | Stop that harness process on the computer; the phone binding is removed separately |

The response to `add` carries the harness credential to the phone over this private channel.
The credential is sealed in the phone vault like every other source credential (I-9) and is
never written into a screen, snapshot, log or fixture.

## Limits and next work

- The channel is local/LAN HTTP with a bearer token, not the sealed OGP channel of
  `docs/plans/OGP-V1.md`. No tunnel or relay should be exposed until that design is reviewed.
- Installing OpenHub through the first harness from the phone (harness-run bootstrap) and
  remote harness installation beyond configured binaries are follow-up work tracked in #193.
- A gateway restart forgets running harness processes; their pid files under
  `$HOME/.local/share/openhub-gateway/harness/*/pid` can be used to stop them.
