# Gateway spike: can Blood run `openhubd` on Linux?

2026-12-31. Throwaway work for D-12 and D-93 (GW-01). Code: `/home/atur/Workspace/openhub-tmp/gateway-spike`. No product code was written.

**Answer: yes for the basic parts, on this Linux computer.** GW-01 is not finished: macOS, 24 hours and a real agent were not tried.

## 1. Setup

| Item | Value |
| --- | --- |
| Blood | 0.0.25, the version pinned in `tools/toolchain.toml` |
| Packages `http`, `pty` and what they need | Copied unmodified from `/home/atur/Workspace/blood` at `e0475d0f…`, the pinned commit; test files left out |
| System | Debian 13, Linux 6.12, x86-64, clang 19.1.7. Run as root |
| Clients | Small Python scripts, so that Blood does not test itself |

`std` has processes, sockets, polling, signals and Unix sockets. PTY and WebSocket are packages, not `std`. Neither is under `vendor/blood` today.

## 2. Verdicts

| # | Question | Verdict | API |
| --- | --- | --- | --- |
| 1 | Child with piped stdin, stdout and stderr | **Works** | `std.sys.spawn_io`, `IoChild` |
| 2 | Kill a stubborn child with its grandchild | **Works** | `IoChild.abort`, own process group |
| 3 | Open a PTY, type, resize, kill | **Works only through FFI** | `pkg/pty`: C file `pty.c`, needs `allow_ffi: true` |
| 4 | Listen on `127.0.0.1` | **Works** | `std.sys.Net.listen` |
| 5 | WebSocket upgrade and frames, as server | **Works** | `http.websocket_accept_key`, `ws_encode_frame`, `ws_decode_frame` |
| 6 | Refuse by `Host` and `Origin` before the upgrade | **Works** | Own code in the spike |
| 7 | Clean stop on SIGTERM | **Works** | `std.sys.Signals` with `std.sys.Poll` |
| 8 | Child, socket and signal in one program | **Works** | `scope`, `fork`, `PoolTasks` |
| 9 | Unix socket, mode `0600`, user id of the peer | **Works** | `std.sys.Unix.listen_with_mode`, `Unix.peer` |
| 10 | One Noise IK handshake and one sealed frame | **Works**, own code over `std.crypto` | `x25519_shared`, `chacha20_poly1305_seal`, `hmac_sha256` |
| 11 | macOS, Windows | Not tried | |
| 12 | 24 hours with flat memory | Not tried; 20 s only | |
| 13 | A real agent (ACP, Codex, Claude Code) | Not tried | |
| 14 | Many clients at once, slow clients, fragmented messages | Not tried | |
| 15 | SQLite on the host, file mode of a token store | Not tried | |

Nothing that was tried was impossible.

## 3. Commands and output

All from the spike folder. `blood` is `/home/atur/.blood/bin/blood`.

**Child** — `blood build spike_proc.main -o out/proc && timeout 30 out/proc`

```text
1 stdout: ready
2 echo: got:{"a":1}
3 stderr: warn
4 exit: code(3)
5 leader=1795043 grandchild=1795045
6 aborted
exit 0
```

The child of lines 5 and 6 ignores SIGTERM and has a `sleep 47`. Afterwards `pgrep` found neither.

**PTY** — `blood build spike_pty.main -o out/pty && timeout 30 out/pty`

```text
size=true resize=true
/dev/pts/0
31 107
hello
got:hello
40 90

closed signal=9
exit 0
```

**WebSocket and stop** — `blood build spike_ws.main -o out/ws && timeout 40 python3 ws_probe.py out/ws`

```text
origin   HTTP/1.1 403 Refused
host     HTTP/1.1 421 Refused
upgrade  HTTP/1.1 101 Switching Protocols accept-key ok: True
echo     سلام
60 kB    True
ping     (10, b'hi')
oversize 8 1009
SIGTERM close frame 8 1001
exit 0 after 0 ms; clean stop
port closed
```

**Together** — `blood build spike_mix.main -o out/mix && timeout 50 python3 mix_probe.py out/mix`

```text
ready mode 0o600
peer uid=0 pid=1796173 mine 0 1796173
SIGTERM exit 0 in 32 ms signal seen=true | child bytes read=50; clean stop
child gone
SIGKILL exit -9 in 1 ms
child gone
```

After SIGKILL the gateway cannot clean up. This child ended because it writes to a broken pipe. A child that is silent and ignores the end of its input may stay. That was not tried.

**Short load** — `timeout 55 python3 soak.py out/ws`

```text
1 listener on 127.0.0.1
connections 234375 RSS kB start 1968 during [1996, 1996, 1996] ... [1996, 1996, 1996] fds 6 -> 6
idle 10 s cpu ticks 0
exit 0
```

One connection after the other, for 20 s, each with 20 messages of 1 KiB. The rate looked too high, so a second script (`soak_check.py`) compared every byte and the kernel's own count: 5,000 connections, 102,800,000 correct bytes, 86 µs each, kernel count +5,000. The rate is real. It says nothing about TLS, JSON, storage or a tunnel.

**Sealed channel** (for OGP-V1 §4) — `blood build spike_seal.main -o out/seal && timeout 30 python3 seal_check.py out/seal`

```text
msg1 96 bytes equal
msg2 48 bytes equal
hash_i 32 bytes equal
hash_r 32 bytes equal
frame 21 bytes equal
wrong pin refused: true exit 0
```

"Equal" means that Blood and Python (`cryptography` 43.0.0) computed the same bytes from the same fixed keys. The author of both is the same, and no published Noise vector was used, so a shared misreading of the pattern would not show. It ran on this computer, not on a phone. `std` and the packages have no Noise state machine; `pkg/noise` is image noise.

At the end no process of the spike was left.

## 4. What this means for the design

1. **`IoChild` does not give out its file descriptors.** Its pipes cannot join the poll loop of the sockets. The spike used one task per child with a wait of 100 ms, which wakes the computer ten times a second. For "idle is free", use a blocking read in a thread per child, or `std.os` directly. The PTY does give a descriptor (`Pty.wait_handle`).
2. **The PTY needs C.** `pty.c` belongs to Blood's package. It can be vendored unmodified (I-13, I-14), but the gateway then has a C part, and AGENTS I-5 speaks only of the JNI bridge and vendored runtimes. Say so at the gate.
3. **`http` pulls in more than is needed:** `tls`, `tls.io`, `html`, `schedule`, and `verify` for its tests. Vendoring it means pinning all of them. The spike used three functions of it. The alternative is an own frame codec of small size.
4. **Blood marks its cryptography as unaudited and not for production.** The gateway needs SHA-1 for the WebSocket key, SHA-256 for token hashes, and for the sealed channel of D-113 also X25519 and ChaCha20-Poly1305. D-12 avoids Blood's TLS for this reason, and the channel brings the question back. Published vectors, a second implementation and a second reader are needed before a tunnel is offered.
5. **Two builds in one workspace at the same time fail** with "source was superseded by a newer owner". Build one after the other.
6. Blood is pre-alpha. These results hold for 0.0.25 only.

## 5. Recommendation

Keep Blood for the gate; nothing here calls for the Rust fallback of D-12. Before the decision record, finish GW-01: macOS, 24 hours, a silent child after a crash of the gateway, many clients at once, and one real ACP agent over stdio. For the sealed channel: published Noise vectors, and the same functions on the phone.
