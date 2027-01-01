# Pi through pi-web on the phone: QA steps

**I ran none of this.** Use Agent Phone, never raw adb. No phone evidence exists yet; this is the exact plan for a first run on the reference phone (Xiaomi 2209116AG `sweet`, Android 13).

## Before

1. On the computer, have Pi and pi-web (`pi install npm:@ygncode/pi-web@beta`), a known `PI_WEB_TOKEN`, and at least two Pi sessions: one with a text answer, one long session over 200 entries, plus a tool call/tool result if possible. Keep a fake or scripted model, or a real one, ready.
2. Make pi-web reachable from the phone: preferred `Tailscale Serve` (the pi-web HTTPS address such as `https://computer.tailnet.ts.net:31415`), or bind `pi-web -host 0.0.0.0 -p 31415` on the same LAN with the token set. Confirm from the computer:
   `curl -i http://127.0.0.1:31415/api/version` (or the HTTPS address) answers 401 `unauthorized...` without a token and 200 JSON with `-H "Authorization: Bearer $PI_WEB_TOKEN"`.
3. Build / choose the APK from this branch (debug or release): `dist/openhub-0.0.15-debug.apk` or `dist/openhub-0.0.15-release.apk` in the lead-pi copy. Set:
   ```bash
   AP="node /home/atur/Workspace/agent-phone/bin/agent-phone.mjs"
   P="ir.aturzone.openhub"
   $AP doctor --json
   $AP packages install /home/atur/Workspace/openhub-teams/lead-pi/dist/openhub-0.0.15-debug.apk --reinstall --json
   $AP intent force-stop $P --json; $AP intent start --component $P/.HubActivity --json
   ```
   Keep the phone unlocked for UI checks; if locked, use the Agent Phone unlock flow (never put any secret in a prompt/log).

## 1. Connect and sign-in (required)

1. Open **Settings → Connect a source**.
2. Type the pi-web address; tap **Connect**. Expect `GET /api/version` 401 `unauthorized...` and a single Secret field labeled generically (token).
3. Type a wrong token; tap Continue. Expect an expired/wrong sign-in failure and that the form stays usable.
4. Type the right token; tap Continue. Expect: “The source answered”, version `0.0.1-beta.64` (or the installed pi-web version), “The source is ready”, Done returns to Settings/Hub and the source is **Connected** with the Pi mark.
5. Check no token is visible on screen, in notifications, widgets, logs or fixtures. (Optional: rotate the token on the computer with `/pi-web set-token`, restart pi-web; expect the source to go **Sign in again** and sign-in again works.)
6. Negative: enter an address of another server (not pi-web); expect `Not this server` after probes. Enter a gateway returning 302; expect another sign-in page (`GatewaySignIn`), not a token form.

## 2. Hub and session (required)

1. Hub lists the same projects and sessions as pi-web (`~/.pi/agent/sessions`). Open the project/session count matches.
2. Start a run with a scripted/real Pi model and watch the session on the Hub: it becomes **Working** during the run and back to **Idle** after `run`/`status-delta`. There is no **Needs you** or unread state for Pi (pi-web has none) — verify none is invented.
3. Open a session with text + thinking + tool call + tool result. Verify: user/assistant text, a folded thinking step, a tool step with name/argument, and the tool result as a full code block. `Unknown` appears for any image/unknown part, not a broken screen.
4. Open a session with >200 entries. Verify it opens at the last 150 entries and “load earlier” pages back through the whole transcript; repeat to the beginning without gaps or duplicates.
5. Close and reopen; verify the transcript matches pi-web.

## 3. Prompt, queue and stop (required)

1. With a session idle, send a short prompt. Verify it reaches pi-web (`/api/chat` accepts multipart), the transcript updates after `reload`, and the answer appears. Tap Send twice quickly on the same draft only sends once.
2. While a turn runs, send another prompt as **Queue**. Verify it shows in the queue (client id preserved), remains after reopening the session, and can be removed with Unqueue.
3. While a turn runs, tap **Stop**. Verify the call ends and the session stops in pi-web.
4. If a session is running from a terminal `pi` outside pi-web, Stop should show pi-web's refusal words (`running outside pi-web...`), not a false success.
5. Kill pi-web or turn off Wi-Fi during a run; verify the app shows cached content with age/Stale and a retry wait (1 s, then growing to 60 s), then reconnects and reads index/transcript again when the network/pi-web returns. A prompt whose answer was lost must show a failure, not be sent twice.

## 4. Actions and models (required)

1. **Rename** a session; verify the title changes in the Hub and in pi-web.
2. **New session** with a folder path that exists on the computer; verify it appears in the Hub and pi-web and can be opened. Try an empty path: expect pi-web's refusal `path is required`.
3. Open **Models/ReadChoices**: verify the list from `/api/models` shows name/provider and the current model is selected. Choose another model; verify pi-web accepts `/api/set-model` and a subsequent message uses it (if a model/provider is available). Verify thinking level is not shown (not claimed).
4. Check the source screen shows version and no unsupported controls (no approvals, files, terminals, commands, schedules, push).

## 5. Look, language and accessibility

1. Check the Connect screen and a Pi session in **light**, **dark**, **English**, **Persian/RTL**, **100%** and **200%** text. The Pi descriptor mark appears in Connect/Hub; no Pi-specific styling exists outside the mark.
2. TalkBack: Connect form (token Secret field, Continue, errors), Hub/session list, transcript blocks, composer/queue/stop. Note the exact device, Android version, build id, date and results.
3. Reduced motion: mark animation and navigation still behave.

## What must NOT appear (honesty check)

- No approval card, Allow/Deny, question card or Needs-you state (C-3 not offered by pi-web at `61e0d01`).
- No steer control/send-now/send-later, no file/image attachment, no image display, no full-output reader/cut action, no usage/context meter or Compact, no archive/search/fork/delete, no terminal, no commands/skills/MCP/agents/schedules, no closed-app push notification.
- No token in any UI, log, notification, widget or report; no fabricated live/working state when pi-web is offline.

Record results in `docs/acceptance/` (or this folder) with device/build/date and what was not tested.
