# Approvals, saved transcripts and outbox (N2b)

Status: implemented and tested on the host. Not yet tried on a phone or against a running DSH.

This page has the parts that N2b added to the native chat. [NATIVE-CHAT.md](NATIVE-CHAT.md) has the rest.

## Layers

| Layer | Files | Knows DSH |
|---|---|---|
| Frames to requests, answers to outcomes | `DshAsks`, `DshAdapter.asks`, `DshAdapter.answer` | yes |
| Requests, their states, pages for Blood | `Ask`, `AskRoom`, `HarnessSession` | no |
| Saved transcripts, messages and drafts | `ChatCache`, `ChatRoom`, `HarnessHost`, `Store`, `StoreSchema` | no |
| Cards | `core/ask.blood`, `core/ask_view.blood` | no |

## DSH protocol

- **Open:** stream `$events` with `{args:{}}` on the socket that the list and the chat use. It is open only while a session is on the screen, the app is visible and the connection is live. Leaving the session, hiding the app or another server cancels it at once.
- **First frame:** `{type:"ready",clientId,host}`. After it the host names every request that still waits, with the `eventId` of before and without an end mark. A request that is not named within 1.5 seconds has ended.
- **Requests:** `{type:"waterfall",event,eventId,agentId,request}`. `agentId` is the session. The events are `approval/request` and `user-questions/request`. Frames `emit` and all others are ignored.
- **End:** `{type:"cancel",eventId}` goes to every client except the one that answered.
- **Answer:** `POST /api/$events/result` with `{clientId,eventId,outcome}`.

| Answer | `outcome` |
|---|---|
| Allow once, deny | `{kind:"result",value:"allowed-once"}`, `{kind:"result",value:"rejected"}` |
| Questions | `{kind:"result",value:{answers:[{id,selected:[labels],custom?}]}}` |
| Don’t answer | `{kind:"rejected",error:{name:"UserQuestionError",message,code:"ASK_CANCELLED"}}` |

- `{kind:"next"}` is never sent. It would hand the request to nobody.
- A late or repeated answer gets `ok:true` and does nothing. The app therefore says "Answer sent" and never "Approved".
- DSH has no "always" for `approval/request`. A question with an approval intent has it when the intent has `remember`, and only then do the buttons show.
- An approval has no arguments, risk level or time limit. The app takes the exact input from the `tool/call` with the same `callId`. When it is missing or cut, the card says so and Allow is not the main button.
- Only an owner can open `$events`. For another role the host answers `gateway/interactions-forbidden`, and the card leads to the web view.

## Requests and events

| Name | Number | a | b |
|---|---|---|---|
| `OP_ANSWER` | 36 | session and request id, one on each line | `y` `n` `Y` `N` `d`, or `r` and one line for each question |
| `OP_PROMPT_EDIT` | 37 | session | message id |
| `OP_PROMPT_REMOVE` | 38 | session | message id |
| `OP_DRAFT` | 39 | session | text of the message field |
| `ON_ASKS` | 27 | the page that `AskRoom` describes, always complete | |
| `ON_DRAFT` | 28 | server, session, `r` saved draft or `e` message to change, text | |

A line for a question is the places of the picked options with commas, a tab, and the escaped own words. `ON_CHAT` got the flag `k` (saved copy) and the states `pw`, `pwn` and `xu`.

## States

| Request | Shown |
|---|---|
| Open | the buttons work |
| Sending | no buttons |
| Checking | the connection was lost; the buttons are dim until the server names the request again |
| Answered | for 5 seconds |
| Ended | for 30 seconds: answered elsewhere, stopped or out of time |

| Message | Shown | Actions |
|---|---|---|
| On its way | Sending… | |
| Waits for the connection | Not sent yet | Edit if it was never tried, Remove |
| Held by the server | Queued | |
| Refused | Not sent, with the reason | Send again, Edit, Remove |
| Without an answer | Not confirmed | Send again, Remove |

- An answer goes out once and is never repeated by the app. Buttons do nothing for 0.6 seconds after the cards move, so a second tap can’t reach another request.
- A message keeps its id over restarts, and DSH takes an id once. It is tried up to 5 times, restarts included. A restored message that is older than an hour waits for the user. It leaves the outbox when it is in the transcript.
- An unconfirmed message can’t be edited, because the server may have the old text.

## Store version 3

Three new tables. Version 2 is not changed, and all of its rows stay.

| Table | Key | Columns | Limit for a server |
|---|---|---|---|
| `transcripts` | server, session | `saved_at`, `body` (JSON of `ChatCache`) | 30 sessions, each 120 rows and 120,000 characters |
| `outbox` | server, request | `session_id`, `text`, `state`, `failure`, `tries`, `created_at`, `updated_at` | 200 messages |
| `drafts` | server, session | `text`, `updated_at` | 50 drafts |

- Rows go away with the server and when its address changes. Each write names the address, so a late one can’t reach another server.
- Transcripts, messages and drafts are private app data. They hold no credentials that the app knows of, are not logged, and backup is off. Requests and unfinished answers are never saved.
- A saved transcript has no unfinished rows. It shows at once, and the first snapshot replaces it.

## Limits

- 20 requests and 120,000 characters in a page, 8 questions, 24 options, 8,000 characters of own words. A request that does not fit can be answered only in the web view.
- A time limit is named but not counted down or extended. The names of the arguments of `attachWait` and `holdTimeout` were not verified, so the app does not call them.
- A transcript is saved up to 3 seconds after a change, and a draft up to 0.4 seconds.
- A text over 200,000 characters is not saved.
- Requests of a session that is not open show only as "Needs input" in the list. A notification can tell of them for about 30 seconds after the user leaves the app; see [NATIVE-CLIENT.md](NATIVE-CLIENT.md#start-and-notifications).

## Check on a phone

1. Ask the agent for a command that needs approval. The card shows the exact command. Allow it, and see that DSH Web shows it as resolved.
2. Repeat with Deny, and with two approvals at once. Tap Allow twice quickly: the second one must stay open.
3. Open the same approval in DSH Web and answer it there. The card on the phone says that it ended.
4. Turn on airplane mode with a card open. The buttons are dim. Turn it off: the card works again.
5. Leave the session with a card open and come back. Hide the app and come back. The card is there once.
6. Answer a question with one option, with several, and with own words. The keyboard must not cover the field.
7. Answer three questions with Back and Next. Submit works only at the end.
8. Open a session, force-stop the app, turn on airplane mode and open it again: the saved copy shows and says so.
9. Send a message offline, force-stop the app, go online and start it: the message arrives once.
10. Type a text, wait a second, force-stop the app and open the session: the text is there.
11. Edit and remove a message that waits.
12. Remove the server, add it again and open the session offline: no old transcript shows.
13. Repeat 1 and 6 in DamDast and Night mint, at the largest font, in landscape, with reduced motion and with TalkBack.
14. Update from 0.0.7 with servers saved: they are all there and still signed in.
