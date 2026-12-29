# Native session chat

Status: implemented and tested on the host. Not yet tried on a phone.

A session opened from the native Home is shown by Blood: transcript, streaming, sending and stopping. The web view stays one tap away in the session menu. Approvals, questions, saved transcripts and the outbox are in [N2B.md](N2B.md).

## Layers

| Layer | Files | Knows DSH |
|---|---|---|
| Frames to transcript rows | `DshClient`, `ChatDecode`, `DshAdapter.Follower` | yes |
| Rows, unsent messages, pages for Blood | `ChatRoom`, `HarnessSession`, `HarnessHost` | no |
| State, parsing, scroll follow | `core/chat.blood`, `core/chat_text.blood` | no |
| Screen | `core/chat_view.blood` | no |

The chat uses the connection that already follows the list. No second socket is opened. `$events` is open only while a session is on the screen.

## DSH protocol

- **Open:** stream `session/follow` with `{address:{kind:"session",sessionId}, maxMessages:60, turnWindow:{minMessages:20,minTurns:2}, activate:true, assistantStream:true}`. Its first item is a `snapshot` with `records`, `cursor`, `projections` and an optional running `assistantStream`. A reconnect opens the stream again, so the new snapshot fills every gap.
- **Events:** `user/message`, `assistant/message`, `tool/call`, `tool/result`, `turn/start`, `turn/end`, `compaction/end`. Events at or before the cursor are dropped.
- **Streamed answers:** `assistant-stream` frames `start`, `chunk` (with `index`) and `end`. The stored message replaces the streamed rows. An abandoned attempt is removed.
- **Replace operations** of compaction and pruning do not remove rows that are on the screen.
- **Prompt:** `session/prompt` with `{request:{requestId,sessionId,mode:"queue",content:[{type:"text",text}]}}`.
- **Same id again:** checked in `session-controller/src/commands.ts` (`hasPromptRequest`): DSH accepts a `requestId` once, also when the message is still in its inbox or was removed from it. A prompt whose answer was lost can be sent again with the same id.
- **Stop:** `session/cancel` with `{request:{sessionId}}`.

## Requests and events

| Request | Number | a | b |
|---|---|---|---|
| `OP_OPEN_SESSION` | 14 | session | |
| `OP_CLOSE_SESSION` | 31 | session | |
| `OP_PROMPT` | 32 | session | text |
| `OP_PROMPT_AGAIN` | 33 | session | id of the refused message |
| `OP_STOP` | 34 | session | |

Opening the session that is already open sends its whole page again. Blood does this when a page does not fit its rows.

`ON_CHAT` (26) is a page of lines with tabs between the columns. `\\`, `\n` and `\t` are escaped.

```
C1  server  session  wait|live|failed  failure  flags  keep
R   id  kind  state  name  text  result
A   id  text
```

- The first `keep` rows stay as they are. The nth line after the head stands for row `keep + n`.
- `R` puts a row there. `A` adds text to the end of the row that is there. Rows after the last line go away.
- Flags: `r` running, `s` stopping, `m` older messages are left out, `k` rows from an earlier start.
- Kinds: `u` user, `a` answer, `t` thinking, `c` tool, `e` error, `n` note.
- States: `l` live, `x` failed, `xu` not confirmed, `p` on its way, `pw` waits for the connection, `pwn` the same and never tried, `q` queued by the server. `c` is added to a row that was cut.
- Limits: 160 rows and 160,000 characters in a page, 12,000 characters in a row. Pages are at least 60 ms apart and are sent from the main thread.

## Behavior

- **Sending:** the message is a row at once, with an id made before the first try. It is tried up to 5 times with that id. After that, or when the server refuses it, the row says why and offers Send again. Leaving the session does not stop a message that is on its way.
- **Leaving:** Back closes the stream and shows Home. The work goes on. The last 6 transcripts and the last 20 drafts stay in memory for the connection, and the Store has more of both.
- **Background:** the connection, with the open session, closes 30 seconds after the app is hidden, and a new snapshot loads on return.
- **Connection lost or signed out:** the transcript stays, and a notice says what is wrong. Signing in leads back to the session.
- **Scrolling:** the end stays in view until the user moves up. Latest goes back to it.
- **Motion:** the working dots and the header mark use the breath of the app. They stand still under reduced motion, and a session at rest asks for no frames.
- **Privacy:** messages and drafts are in the Store, and not in the saved state or the log.

## Verification

- `scripts/check.sh`: 165 Blood tests, no lint findings in `core` and `app`. The session screen and its cards are checked for cut text, small targets and weak contrast in every appearance and window size at font scales 1.0, 1.3 and 2.0.
- `scripts/build-apk.sh`: 1,585 Java checks, and 62 checks of the Store schema with SQLite. For the chat: `ChatDecodeTest` 49, `ChatRoomTest` 74, `ChatCacheTest` 18, `AskRoomTest` 97, `DshSessionStreamTest` 12, `DshAdapterTest` 121, `HarnessSessionTest` 138.

## Limitations

- The app returns to the session list when Android ended the process.
- Older messages than the window of the snapshot are only in the web view.
- Markdown is shown in blocks. Links, inline styles and images are plain text, and tables are text in one width.
- Not included: attachments, model choice, rename and search. Voice in the message field is described in [VOICE.md](VOICE.md).
