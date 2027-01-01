# Pi with pi-web and OpenHub

OpenHub talks to **Pi** through **pi-web**, a small server that runs on the same computer as Pi and exposes Pi's sessions and chat over HTTP and SSE (D-147). Pi itself speaks only stdio JSONL/RPC, so something on the computer has to be the bridge. OpenHub does not start Pi or pi-web for you.

What OpenHub can do with Pi today is listed in [coverage/pi.md](../coverage/pi.md): read projects and sessions, stream updates, open transcripts with history, send prompts, queue/unqueue prompts, stop a run, create and rename sessions, and list/choose models. Approvals, questions, images, files, terminals, commands, schedules and push are not offered by this early adapter (see the inventory for what is open).

## 1. On the computer: install Pi and pi-web

1. Install Pi (`@earendil-works/pi-coding-agent`), sign in to a model provider and make sure Pi works in a terminal.
2. Install pi-web with Pi:

   ```bash
   pi install npm:@ygncode/pi-web@beta
   ```

   pi-web starts and listens on `127.0.0.1:31415` by default. The installer creates an access token; the token is what OpenHub will ask for.
3. Check that the API answers on the computer:

   ```bash
   curl http://127.0.0.1:31415/api/version
   ```

   Without a token on loopback it returns a small JSON body with `current` (for example `0.0.1-beta.64`) and `package: "@ygncode/pi-web"`. With a token configured, without one it answers `401 unauthorized`; with one:

   ```bash
   curl -H "Authorization: Bearer $PI_WEB_TOKEN" http://127.0.0.1:31415/api/version
   ```

   Use the token your installation has (`PI_WEB_TOKEN`; change it with `/pi-web set-token` in Pi, then restart pi-web). **Treat the token like an SSH key**: whoever has the address and token can drive Pi on that computer, run commands and read files with your rights. Do not expose pi-web to the public internet (no port forwarding, no Tailscale Funnel, no public proxy).

## 2. Make pi-web reachable from the phone

OpenHub needs an address and the token. Choose one of these paths; all keep the token in the request header:

- **Tailscale Serve (recommended).** Install Tailscale on the computer and the phone, sign in to both, keep `PI_WEB_TOKEN` set, and restart pi-web. pi-web publishes an HTTPS address such as `https://computer.your-tailnet.ts.net:31415` and prints it at startup. This is the address to type in OpenHub.
- **Same local network.** Bind pi-web to an address the phone can reach and keep the token set:

  ```bash
  pi-web -host 0.0.0.0 -p 31415
  ```

  (or the equivalent in the pi-web service configuration). Then use `http://computer-ip:31415` in OpenHub. The phone's transport refuses cleartext to public addresses; LAN addresses are accepted.
- **SSH forward.** Forward the loopback port over SSH from a computer the phone can reach, or use an SSH tunnel app on the phone; then use the forwarded local address. pi-web itself can stay bound to `127.0.0.1`.
- **Your own HTTPS reverse proxy.** Put pi-web behind an HTTPS proxy that passes the `Authorization` header through, and keep `PI_WEB_TOKEN` set.

Do not use `--insecure` unless you are testing on a trusted isolated network: it turns off the token check for other devices.

If you only want the API (no pi-web pages), pi-web can run headless; it requires a token:

```bash
PI_WEB_TOKEN="$(cat ~/.config/pi-web/env | sed -n 's/^PI_WEB_TOKEN=//p')" pi-web --headless -p 31415
```

For a permanent service, put `PI_WEB_TOKEN=...` in `~/.config/pi-web/env` (or the service environment) and restart pi-web with `/pi-web restart` in Pi. The normal installed pi-web on port 31415 already serves the same API; `--headless` only removes the web pages.

## 3. In OpenHub: connect the Pi source

1. Open **Settings → Connect a source** (or the Hub's connect action).
2. Enter the address — `https://computer.your-tailnet.ts.net:31415`, `http://computer-ip:31415`, or the forwarded address. An address without a scheme is treated as a nearby computer and uses `http://`.
3. OpenHub probes `GET <address>/api/version` without a token:
   - If pi-web is tokenless on loopback and answers with its version, the source is ready without a token.
   - A protected pi-web answers `401 unauthorized`; OpenHub shows a single **Secret** field for the token. Paste the token and continue.
4. OpenHub verifies the token with `GET /api/version` using `Authorization: Bearer <token>`. A wrong token is reported as an expired/wrong sign-in; the field stays available. On success the token is kept sealed in the source credential, never in an address, log or event.
5. The source becomes **Connected** and lists the projects and sessions pi-web sees in `~/.pi/agent/sessions`.

If you have more than one address for the same computer, connect with the first one; another address is only given the token after it answers like pi-web.

## 4. Working with Pi sessions in OpenHub

- **Open a session** to read its transcript. User messages, assistant text, thinking steps, tool calls and tool results appear; tool results are shown as code blocks with the tool name. Images and unknown parts appear as "Unknown" text, not pictures.
- **History:** long sessions over 200 entries open at the last 150 entries; load earlier pages from the transcript.
- **Send** a prompt: it goes as `multipart/form-data` to `/api/chat` with your text and the phone's client id. The same tap is not sent twice; a prompt whose connection dies is reported as failed and is not retried automatically.
- **Queue** a prompt (when the session is running): it is stored in pi-web's queue and shown in OpenHub. Remove it with Unqueue. Queue items added by another client appear with an id like `position:2` and can still be removed.
- **Stop** calls `/api/chat/cancel`. If Pi is running the session outside pi-web, pi-web refuses and OpenHub shows pi-web's words.
- **New session** asks for a folder path (the working directory) and creates a session through pi-web. **Rename** changes the session title.
- **Model list and choice** uses pi-web's `/api/models` and `/api/set-model`. Thinking level is not yet exposed in OpenHub.
- Live updates arrive through pi-web's SSE streams (`reload`, `run`, `queue`, status and index events). Answers appear when the saved transcript is read after a reload, not word by word; `chat-preview` is not drawn.

## 5. What does not work yet

- **Approvals and questions:** pi-web as shipped does not bridge Pi's RPC extension dialogs, so no approval card appears. Pi's own extensions and permission behavior still apply on the computer.
- **Images and files in prompts, files from the computer, diffs, terminals, commands, skills, MCP servers, schedules, usage/compact, archive/search/fork/delete, push notifications:** not implemented in this early adapter; see [coverage/pi.md](../coverage/pi.md) for every surface and outcome.
- **Phone run:** partial phone QA was done on 2027-01-01 (Xiaomi 2209116AG, Android 13) against a local headless pi-web with fixture sessions: Connect/sign-in (wrong and right token), Hub index with Pi mark, session transcript with thinking/tool output, prompt sending and live SSE reload all worked; see `docs/acceptance/2027-01-01-pi-qa.md`. Still not tested: a real Pi model turn, real HTTPS/Tailscale tunnel, long history paging, queue/unqueue/stop, new/rename/models UI, light/Persian/200%, TalkBack. New blocks arriving live are appended below the viewport without auto-scroll in that run.

## 6. If something fails

- `Not this server`: the address answered, but not like pi-web's `/api/version` (check the port, path, or that pi-web is running).
- `Sign-in expired` / token form returns again: confirm the token with `/pi-web token` (or your `PI_WEB_TOKEN`) and restart pi-web after changing it.
- `Unreachable`: check Tailscale/network, the bind address (`-host 0.0.0.0` for LAN), and that port 31415 is open in the local firewall. OpenHub retries a lost connection after 1 s, then with growing waits up to 60 s.
- `Refused` with pi-web's words (for example `working directory no longer exists`): the session's cwd is missing on the computer; fix the folder or stop using that session.
- On `401` responses from a reverse proxy that are not pi-web's `unauthorized...` text, OpenHub reports another sign-in page in front (`GatewaySignIn`); remove the proxy's own auth or pass the bearer token through.
