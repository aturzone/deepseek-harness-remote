# Native N1 review

Reviewed the uncommitted N1 change. **No P0 found.** Fix the P1 items before user QA.

**[R]** marks findings reproduced on a host JVM with scratch code outside the repository. The rest come from reading code. I ran 11 of the 12 test classes in the new `build-apk.sh` loop, all except `JsonTest`; all passed. I did not run the Blood tests, build an APK or use a phone. "Plan" means `N1-IMPLEMENTATION-PLAN.md`.

## P1: fix before QA

1. **Single sign-on on another host cannot be completed natively [R].** `DshAdapter.java:200`, `HarnessSession.java:212-223,354`, `connect.blood:280,578`.
   - A gateway that redirects to another host (Cloudflare Access, Authelia) gives `network/cross-origin`, which becomes `NOT_SERVER`: "This is not a DSH server".
   - `adapter.open` throws before `sink.borrow()`, so cookies from a web view sign-in are not imported (0 borrow calls in the run).
   - If the sign-in expires later, only `sync error` is sent. Blood stays at Ready, offers no sign-in, and does not check again after the web view closes.
   - **Fix:** map `cross-origin` to `METHOD`. In the `catch` of `probe`, borrow once and open again before failing. In `fail`, send the step for `METHOD` even when `signedIn`. Offer "Open web view" in the Home notice.

2. **Importing web view cookies replaces good native ones [R].** `CookieJar.java:139`.
   - The JavaDoc says a held cookie is kept, but `gw=GOOD` followed by an import of `gw=STALE` leaves `STALE`.
   - If only the DSH cookie expired, a stale web view gateway cookie also ends the gateway sign-in.
   - **Fix:** import into a copy of the jar and keep it only if the next `open` returns READY.

3. **Any startup exception discards the database.** `Store.java:1487-1510`.
   - `initialLoad` catches every `RuntimeException`, including a full disk or a bug in `refreshCaches` or `warmCachedRows`. A repeatable bug would reset the Store at each launch.
   - Settings and voice history are lost. `setAside` also deletes `-wal`, so the `.broken` copy can miss recent writes.
   - **Fix:** reset only on `SQLiteDatabaseCorruptException` or a failed upgrade; otherwise run without the cache. Warm caches in a separate `try`. Move `-wal` and `-shm` with the database.

4. **A permanent stream error reconnects forever [R, with a fake adapter].** `HarnessSession.java:337-344`, `DshAdapter.java:134-136`.
   - If a DSH version rejects `workspace/follow`, the client connects, fails and retries. One simulated hour made 124 full `session/list` calls.
   - **Fix:** in `dropped`, call `fail(failure, "")` when `!HarnessFailure.passes(kind)`. Map an unknown workspace endpoint to `VERSION`.

5. **An accepted password can look rejected [R].** `HarnessSession.java:225-233`.
   - `settle` also runs `enter()`. If the gateway accepts the password and the list then times out, the user sees the password form again. Nothing was retried in the next simulated hour.
   - **Fix:** catch failures of `signIn` separately. After it returns, send unreachable failures from `settle` to `fail`, which retries.

## P2: correctness

6. **A dead socket stays "live" after a network switch.** `HarnessSession.java:150` ignores `networkAvailable` while live, so the state is wrong for up to 45 s (`DshSocket.java:81`). Fix: reconnect when the default `Network` object changes. DSH pings every 2 s by default (per `ENGINEERING-REVIEW.md`), so a read timeout near 15 s would also be safe there.
7. **Password-only gateways are blocked.** `connect.blood:367` requires a user name, but `DshLogin.Form.userField` can be null. Fix: send "has user field" with the PASSWORD step, then hide the field and skip the check.
8. **The socket tries only one address.** `DshSocket.java:166` uses the first DNS result, so HTTP can work while live updates never connect on a broken IPv6 network. Fix: try each `InetAddress.getAllByName` result within one deadline.
9. **Without a usable database, Home loads forever.** `Store.requestHome:935` never calls back, so `Remote.waits` (`connect.blood:98`) keeps the skeleton moving and uses battery. Fix: always call back, and show "The list cannot be stored on this phone".
10. **"The session was not created" can be false.** `connect.blood:407` says so after a timeout, when the session may exist. Fix: say "DSH did not confirm the new session", then refresh the list.
11. **"Creating session…" can stay.** `HarnessSession.create:114` reports only `HarnessException`. Fix: also call `sink.created("", OTHER)` on `RuntimeException`.
12. **"Show N more" can do nothing.** `HomePage.java:89-108`: once 200 rows are used, a workspace still gets an "M" line that cannot expand. Workspace headers are not limited either. Fix: reserve rows for an expanded workspace, and count headers.
13. **Rows can move under a finger.** `on_rows` replaces the page at once, although the plan (`:202`) keeps the order fixed during a touch. Check on a phone.
14. **http links on a custom port can fail after a restart.** `DshHttp.java:160` needs `plainPort`, which is not saved. Fix: seed it from the Book address.

## Security and privacy

- **Cookies are plaintext.** `CookieJar.save` uses mode 0600 in `noBackupFilesDir`. The plan (`:114,122`) requires AES-GCM with a Keystore key. Implement `Sealer`, or record why app-private storage is enough.
- **A removed server's cookie file can return.** A request that is still running can save cookies after the file was deleted. Fix: add a `closed` flag to `CookieJar` that stops `save`.
- **Sound:** TLS host checks for HTTP and WebSocket, no RPC redirects, no cookies to another host, `Secure` cookies never over http, and size limits on server data. The password is masked, warned about over http, cleared on submit, and absent from `Saved`. `allowBackup` is off. I saw no secrets in logs.

## Blood UI and 0.0.3 paths

- Back, panel and web view transitions are consistent in the code. A server without `native` keeps the web view path.
- `OP_ROWS` also hides the page (`MainActivity.onRequest`). Make that a separate request.
- `HarnessHost` belongs to the Activity, not the process as planned (`:147`). Recreation during sign-in loses the attempt. Rotation is safe through `configChanges`.
- Large fonts, contrast, TalkBack and frame rate still need a phone.

## Tests

- **Android wiring has no tests:** `HarnessHost`, `CookieFiles`, `CookieBridge`, `MainActivity` requests, Activity recreation, and network callbacks.
- **`Store` recovery and migration have no tests.** I applied `migrate1To2` to a v1 database in SQLite: the columns match a new v2 database and the row survived. Add this as the planned `store_schema_test.py`, plus corrupt-file and full-disk cases.
- **Regression tests to add:** items 1, 2, 4 and 5. `HarnessSessionTest.passwordOffline` covers a network failure, but not acceptance followed by a list failure.
- **No script runs** `BridgeProtocolTest`, `CropMathTest` or `VoiceEventsTest`.
- **Timing:** I found no sleeps in the socket, client or adapter tests. `DshSocketTest:179` measures elapsed time, so it may fail on slow CI.

## Architecture

- **Good:** `HarnessSession` knows only `HarnessAdapter`. The native path has no JavaScript, and `check.sh` enforces that.
- **DSH is fixed in shared code.** `HarnessHost.java:164-172` creates `DshHttp` and `DshAdapter` directly, and `CookieBridge` takes `DshHttp`. Add an adapter factory chosen by the `harness` column, and let the adapter own cookie import and export.
- **DSH wording is in shared screens:** `connect.blood:501,552,566` and `Failure.message`. Supply it as adapter data before a second harness.
- **`HarnessAdapter` has no `capabilities()`,** and nothing writes the `capabilities` column. Add both when the first feature differs between harnesses.
- **Cleanups:** `DshLogin.confirm` and `enter()` both fetch the full list; the `StoreSchema` JavaDoc still says v1.

## Top 5 before user QA

1. Single sign-on recovery (item 1).
2. Cookie import that keeps valid cookies (item 2).
3. Narrow database reset (item 3).
4. No endless reconnect on permanent errors (item 4).
5. Automatic retry after an accepted password (item 5).

## Top 5 follow-ups

1. Reconnect on network change, and try all addresses (items 6 and 8).
2. Password-only gateways (item 7).
3. Android tests for `HarnessHost`, cookies, and `Store` recovery and migration.
4. Encrypt cookies, or record the decision.
5. Adapter factory, with harness wording as adapter data.

## Summary

1. No P0 found; five P1 items should be fixed before user QA.
2. Single sign-on on another host fails natively, even after a web view sign-in.
3. Importing web view cookies can end a valid gateway sign-in.
4. Any startup exception in `Store` can discard settings and voice history.
5. A permanent stream error causes endless reconnects and full list requests.
6. A timeout after an accepted password asks for it again and stops retrying.
7. Transport security is sound, but the planned cookie encryption is missing.
8. The v1 to v2 migration gives the right schema, but no repository test covers it.
9. The 11 host test classes I ran pass; the Android wiring is untested.
10. The layers match the plan, except that `HarnessHost` and some screens are tied to DSH.
