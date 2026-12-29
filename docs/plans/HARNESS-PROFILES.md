# Harness profiles

A harness is the kind of server the app connects to. DSH is the only one with a native client. This page describes the two registries and what a second adapter, such as OpenCode or a gateway, has to add. No such adapter exists yet.

## Parts

| Part | Contents |
| --- | --- |
| `core/profile.blood` | `Profile`: id, names, default identity, whether there is a native client, and the words for the sign-in help. `profile(id)` is the lookup. |
| `HarnessProfile.java` | The same ids with name, default identity, sign-in method, capabilities and the factory. `HarnessProfile.of(id)` is the lookup, `open` makes the connection. |
| `HarnessAccess.java` | What a factory returns: the adapter, the address, and the cookies of the sign-in. |
| `HarnessAdapter.java` | Sign-in, lists, sessions, messages and requests of one server. `HarnessSession` drives it. |
| `DshAccess.java`, `DshAdapter.java` | The DSH side. |

`Server.harness` in the saved list holds the id. A list without the field means DSH, so the Store schema did not change. `HarnessHost` and the widgets ask the profile of the saved server for its connection and never name DSH.

## Unknown kinds

An id that this version does not know, for example after a downgrade, is kept in the list and gets a profile without a native client. The server opens in the web view, the native row is missing from its menu, and `open` fails with `VERSION` before any request. A server is never addressed with the protocol of another kind. An id over 32 characters becomes `unknown`.

## Adding a harness

1. Write an adapter that implements `HarnessAdapter`, and a `HarnessAccess` for its sign-in. Keep both free of `android.` imports so that they run in the JVM tests. Map every failure to a number of `HarnessFailure`.
2. Add the profile to `HarnessProfile.KNOWN` and to `profile(id)` in `core/profile.blood`, with the same id. Update the test that says DSH is the only native one.
3. Decide how a new server gets its id. Today every added server is DSH. Either the user chooses, or the login link says it; do not guess from an unauthenticated answer.
4. If the sign-in is not made of cookies, change `HarnessAccess`: its three cookie methods and `CookieBridge` are the only places that assume them. Keep tokens out of the Book, the Store and logs.
5. Add the icon and identity as described in [HARNESS-IDENTITY.md](HARNESS-IDENTITY.md).
6. Test the adapter against a fake server, as `DshAdapterTest` does.

OpenCode has its own network API, so it can have a direct adapter. Claude Code, Codex, Gemini and others go through one gateway on the computer, which needs one adapter for all of them. [NATIVE-CLIENT.md](NATIVE-CLIENT.md) has the reasons.

## Limits

- `Capability` and `Login` describe a profile, but no screen reads them yet, because DSH has all capabilities and chooses its sign-in itself. The first adapter without chat or approvals has to hide those controls.
- `SessionMerge.Batch`, the transcript rows and the request cards are the common format. They were made from DSH data, so another adapter has to translate to them.
- The web view pages, the QR links and the page styles are for DSH.
- Some screens before a server exists, such as the welcome and scan screens, still name DSH.
