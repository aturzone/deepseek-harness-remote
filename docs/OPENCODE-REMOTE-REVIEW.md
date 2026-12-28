# OpenCode remote review and what DSH Remote adopts

Reviewed from the public OpenCode docs (`opencode.ai/docs/cli/` and `opencode.ai/docs/cli/web/`) on 2026-12-28 and from this app's real-device tests. OpenCode is the reference the user asked us to study; it is not a dependency.

## How OpenCode remote works

- **Web UI from the same server.** OpenCode ships a web UI served from the same server that powers the TUI; it is available by default and password protected. `opencode serve`/the shared background service listens on `127.0.0.1:49374` (macOS/Linux/WSL; 28894 on Windows) by default.
- **Pairing is a one-use link + QR.** `opencode pair` prints a link (and QR) that signs a browser in with a session cookie. Links work once and expire in 5 minutes. The OpenCode app connects the same way by scanning the QR or pasting the link into its server address field.
- **Persistent paired sessions.** Paired sessions stay signed in until the server password changes; browser cookies expire after 400 days.
- **Remote access anywhere.** `opencode pair --remote` creates an OpenTunnel public relay (`opentunnel.xyz`, or a self-hosted relay via `OPENTUNNEL_API`); the relay is end-to-end encrypted and still requires the server password. The CLI asks before exposing the server.
- **Configurable server.** `opencode service set hostname|port|password|cors|remote ...`, `opencode service status`, `--standalone`, `--server <url>`, Docker, and an API reference are the server-side options.
- **Local forwarding.** When listening on localhost only, `ssh -L 49374:127.0.0.1:49374 host` forwards the port; the printed pair link is opened locally.

## Comparison with DSH Remote

| Capability | OpenCode remote | DSH Remote (this app) |
| --- | --- | --- |
| Sign-in link | one-time link, 5 min expiry, QR in terminal | DSH Remote connection QR, one-time login link/token, or native **Request to pair** with owner approval |
| Scan QR | OpenCode app scanner | native Blood QR scanner (ZXing, torch, DSH-neutral UI) |
| Paste link into server address | yes | yes; token is used once and only clean `scheme://host/path` is saved |
| Session persistence | 400-day cookie | WebView cookies persist per host; only the clean server address is stored in app settings |
| Sign out / revoke | change server password signs all out | **Sign out** clears this phone; **Remove server** clears its cookies (when host unique); DSH Settings → Remote connection can sign the device out |
| Remote reachability | built-in OpenTunnel relay | existing DSH remote access gateway/tunnel (deployment-owned; app connects to its URL) |
| Multiple servers | app server address field; one active connection at a time | native list with **Current** hero and **Saved** group; tap to switch; last three WebViews stay warm |
| Server manager | CLI `service set/status` | native add/edit/rename/remove, open in browser, reload, neutral server sheet; server URL passed to Web shell |
| Server identity | name in list | deterministic 5×5 dot mark per address, now **breathing** on the current server tile |
| Login UI | password form | remote-access gateway form restyled to DSH neutral controls, then DSH's native **Connect to this Host** token/pair page |
| Session UI | web UI | full DSH web UI (sessions, tools, approvals, uploads, voice, downloads, settings) in Android WebView |
| Local network HTTP | SSH forward or configure hostname | plain `http://` LAN addresses accepted; HTTPS recommended |

## Findings that shaped this app

1. **Pairing is a link, not a password to remember.** DSH already has QR/token/pairing; the app treats a scan or pasted link as the primary connect flow and stores only the clean URL. This matches OpenCode's "paste the link or scan the QR" model, with DSH's stronger owner-approval pairing.
2. **Persistent sign-in is expected.** Paired phones should reopen straight into the server; the app keeps WebView cookies and reuses warm pages, and "Open" / "Last used" in the server list reflects what is warm.
3. **A server switch must be fast.** OpenCode's CLI can point at another `--server`; on a phone the list is the switcher. Keeping up to three warm WebViews and hiding the Blood surface with `GONE` while a page is in front makes switching back instant and avoids the previous SurfaceView-over-WebView bug.
4. **Security belongs in the pairing model.** One-time links are not stored; gateway credentials stay in the WebView form; the app has no analytics; sign-out clears cookies and storage; the preview signing key is public and documented.
5. **Identity matters at a glance.** Instead of generic icons, each server's URL seeds a symmetric 5×5 dot mark (stable across renames). The current server's mark animates with a slow diagonal wave driven by the explicit frame-time transition engine (stops on reduce-motion, hidden pages and sheets), while saved rows stay static to keep idle work low.
6. **Not adopted:** OpenCode's password/Basic-only login, its OpenTunnel relay, and its single-server CLI model do not fit DSH's native Remote connection/device management or this multi-server app. DSH's native login is used after the pre-existing remote gateway; removing that gateway is a server-side production decision, not an app feature.

## Still worth adding later

- Native reachability/latency check for each saved server (beyond warm/cold state).
- A native device list/revoke screen using DSH's Remote connection API.
- Optional pairing-link expiry countdown/feedback when a scanned DSH link is rejected.
