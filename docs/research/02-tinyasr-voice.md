# TinyASR voice dictation for DSH Remote: findings and integration plan

Research date: 2026-12-29. Subject: `dkaraush/tinyasr` at commit `39021c5372df` (2026-12-23, library version 10, no tags or releases) and `TelegramMessenger/TinyASR` on Hugging Face at `7a22af6ecb5b`.

Method: read the Rust source, both C headers and the web demo; ran the published WebAssembly build in Node 24; installed Rust under `/tmp` and built the library for the host and for `aarch64-linux-android` with NDK r28c; transcribed twelve public Persian and English clips. No phone was connected (`agent-phone devices` was empty), so nothing was measured on a device. Experiment files are in `/tmp/tinyasr-exp/` (volatile).

Legend: **[V]** verified by running or reading the source, **[I]** inferred, **[U]** not verified.

## 1. What TinyASR is

**Library.** Pure Rust, edition 2024, zero dependencies, no `build.rs`, crate types `rlib` and `staticlib`. The C API is behind the `c-api` feature. The release profile sets `panic = "abort"`. [V]

**Platforms and SIMD.** ARM64 picks its integer kernel at run time: `i8mm` (`smmla`), else `dotprod` (`sdot`), else plain NEON. Nothing needs a `-C target-feature` flag. Also ARM32 NEON, x86-64 (AVX-512 VNNI down to AVX) and wasm32 (SIMD128, relaxed SIMD). [V `src/kernels.rs`]

**C API** (`include/tinyasr.h`, `include/tinylid.h`) [V]:

- `tinyasr_load(bytes…)` copies from memory. `tinyasr_load_file(asr_path, vad_path, err, len)` streams the `.tzf` one tensor at a time.
- `tinyasr_set_threads(m, n)`. The default is the calling thread only. Extra threads inherit the caller's CPU affinity. The header's advice for Android is to pin the caller to the big cores and pass their count.
- Live: `tinyasr_session_new(m, lang, clock, beam, low_cpu, err, len)`, `_push(pcm, n)`, `_finish`, `_free`.
- Recording: `tinyasr_file_new(m, lang, beam, err, len)`, `_push`, `_finish`, `_next`, `_free`.
- Exactly one language per session. `""`, `"en,fa"` or a language the model lacks returns NULL with a readable reason.
- Objects are not thread-safe. Returned strings are UTF-8 JSON, valid until the next call on the same object.

**Audio.** Mono `float`, 16 kHz, range [-1, 1]. No resampler for recognition. [V]

**Output.** `push` and `finish` return a JSON array of events: `commit` (final words), `partial` (`open` + `tail`, replaces the previous partial), `replace` (only with `tinypar`) and `eou`. A word is `{"text","start","end"}` plus `"join":true` when no space precedes it. Text carries punctuation and capitalization; Persian keeps ZWNJ (`جنگ‌افزارهای`). [V]

**Model files.** Magic `TZF1`–`TZF7`, then integer settings, text settings (language codes) and INT4/INT8 tensors. The library has no gzip code: the host must unpack `.tzf.gz`. A `.gz`, a truncated file or a wrong language each gave a clean error string, no crash. [V]

**VAD, language ID, paragraphs.** Silero VAD (`silero_vad.onnx`, 2.2 MB, MIT) is required by `tinyasr_load`. `tinylid.bin` (4.4 MB, 79 classes) and `tinypar.tpar` (0.8 MB) are optional. [V]

**Timing.** Streaming chunk 320 ms. A sentence ends when the end-of-turn head says so at 0.24 s or 0.48 s of silence, or after 3 s. File mode cuts pieces of at most 20 s. [V]

**The Persian and English models** [V, parsed headers and ran]:

| File | Format, encoder | Languages | `.gz` bytes | Unpacked bytes |
| --- | --- | --- | --- | --- |
| `en-fa.tzf` | TZF3, Zipformer2 | `en`, `fa` | 30,111,631 | 34,619,127 |
| `fa.tzf` | TZF7, Zapformer | `fa` | 35,815,700 | 40,114,515 |
| `en-ru-uk.tzf` | TZF3, Zipformer2 | `en`, `ru`, `uk` | 33,400,935 | 38,257,705 |
| `silero_vad.onnx` | ONNX | — | 1,936,861 | 2,204,103 |

SHA-256 of the unpacked files:

```text
35464d05b0f542c898a1194fb7d5abcb99f2743760abcf4dc48934e08a0583c8  en-fa.tzf
a80a02ad9ebf8d07b44ab748f7117a76406dab060b4db24d919095e4aab18d8e  fa.tzf
78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69  en-ru-uk.tzf
f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31  silero_vad.onnx
```

- `en-fa` dates from 2026-11-19 and is absent from the web demo's model list and the README benchmark. `fa` is the 2026-12-14 "updated Persian" that the demo uses.
- With `lang=fa`, `fa.tzf` writes English speech in Latin letters (`…احتیاج دارم. لس interesting than his matter…`). `en-fa.tzf` drops English speech completely (empty result for an English clip). [V]
- English from `en-fa` and from `en-ru-uk` was near-identical on three clips; `en-ru-uk` decoded faster (33–48× against 26–29×). [V]
- The `fa.tzf.gz` on Hugging Face (35,815,690 bytes) and on GitHub differ in the gzip header only; both unpack to the same SHA-256. Pin hashes of unpacked files. Both hosts answer `Range` requests with 206. [V]

**License.** Library and models are GPL-3.0-or-later (`LICENSE`, `Cargo.toml`, the Hugging Face tag). The README asks distributors to release their app's source. Training data is YODAS v3 (CC BY 3.0). [V] DSH Remote's README says "No license has been chosen yet for the code of DSH Remote itself." [V] Shipping tinyasr, as a `.so` or as `.wasm`, requires [I, not legal advice]:

1. License the app code as GPL-3.0-or-later. Blood (MIT), ZXing (Apache-2.0), the DSH artwork (MIT) and Unicode-3.0 are compatible with GPLv3.
2. Add `licenses/GPL-3.0.txt` and NOTICE rows for tinyasr (with the pinned commit), Silero VAD (MIT) and YODAS (CC BY 3.0).
3. Publish the complete corresponding source of every released APK at the same place: the tagged repository with the vendored tinyasr source and the build scripts.
4. Show the license and source link in the app before the first model download.

## 2. Integration options

Measured on an Intel i7-13650HX, one thread unless noted [V]:

| Path | File pass | Live session (40 ms pushes) | Memory |
| --- | --- | --- | --- |
| Native C API, `en-fa` | 25–29× real time (beam 4); 66× with 4 threads | CPU 20% of real time, worst push 65 ms | 50 MB RSS loaded, 60–105 MB peak |
| Native C API, `fa` | 17× (beam 4) | not measured | 53 MB loaded, 66–78 MB peak |
| `tinyasr-relaxed.wasm`, `en-fa` | 10.4–12.5× (beam 1) | CPU 34–49%, worst push 150–684 ms | 82–98 MiB linear memory, never shrinks |
| `tinyasr.wasm` (SIMD128 only) | 5.3× | not measured | same |

Model load took 160–180 ms on every path. All twelve clips gave the expected sentence; errors were single words (section 4).

### a) Native library + JNI — recommended

Steps that ran here [V]:

```sh
rustup-init -y --no-modify-path --profile minimal --default-toolchain stable -t aarch64-linux-android
cargo build --release --features c-api --target aarch64-linux-android     # 13.0 s
$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android28-clang -O2 -fPIC -fvisibility=hidden -shared \
  -Iinclude dshasr_jni.c target/aarch64-linux-android/release/libtinyasr.a \
  -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384 -lm -ldl -o libdshasr.so
llvm-strip --strip-unneeded libdshasr.so
```

- The Rust install took 39 s and 729 MB (rustc 1.101.0, checksum matched). `static.rust-lang.org`, GitHub and Hugging Face were all reachable.
- A `staticlib` needs no linker setting and no `cargo-ndk`.
- The stripped `libdshasr.so` is 996,416 bytes (514 KB gzipped), needs only `libc`, `libm` and `libdl`, and its segments are 16 KB aligned. The APK grows from 1.9 MB to about 3 MB.
- Not run on ARM hardware [U]. The README states about 48× real time on a Galaxy Z Fold7. A mid-range phone with `dotprod` should reach 8–15× in file mode [I].

Risks: a Rust panic or allocation failure aborts the process; the API changed on 2026-12-23 and has no releases, so pin the commit; CI needs `rustup target add aarch64-linux-android`.

### b) WebAssembly in a hidden WebView — not recommended

- The published builds import only `env.now` and export the whole C API; the demo's worker code ran unchanged in Node. [V]
- WebView support, from MDN compatibility data [V]: SIMD128 from 91, reference types (which both builds declare) from 96, relaxed SIMD from 114, `DecompressionStream` from 80. `SharedArrayBuffer` and WebAssembly threads are **not supported in Android WebView**, so `tinyasr-mt*.wasm` cannot run.
- It is 2.0–2.7× slower than native on the same CPU, and 5× without relaxed SIMD. Live streaming already costs 34–49% of real time on a laptop, so partial text would not keep up on a mid-range phone [I].
- Loading holds the JS copy of the model and 82 MiB or more of linear memory in the renderer process. WebView shares one renderer between an app's WebViews [I], so an out-of-memory kill there also takes down the open DSH pages.
- The app has no AndroidX. The page, the `.wasm` and the 35 MB model would be served by hand through `shouldInterceptRequest` on a private `https` origin, and PCM would cross a JS bridge 25 times per second.
- Injecting into the DSH WebView itself is worse: it puts 35 MB of foreign code into the server's origin and depends on the DSH content security policy.

### c) Existing Android integrations

- **Official.** `TelegramMessenger/Telegram-Android` at 13.4.6 has `TMessagesProj/jni/tinyasr_jni.c`, `tinylid_jni.c` and `org/telegram/ui/Dictation/`. It links a prebuilt Rust bundle (`libtgrust.a`, 13 MB, rustc 1.99.1, tinyasr `70dc7786290e`) that also holds unrelated libraries and an older API, so it is not reusable. `DictationAudio.java` records with `AudioRecord(VOICE_RECOGNITION, 16000, CHANNEL_IN_MONO, ENCODING_PCM_16BIT)`, caps a recording at 10 minutes and converts with `/ 32768.0f` in JNI. [V]
- **`pavel-logachev/dsh-mobile`** (GPL-3.0) is an unofficial DSH Android client that ships tinyasr through a Rust `cdylib` using the `jni` crate (arm64 `.so` 742,568 bytes) with `en-ru-uk` in its assets. [V tree and sources; binaries not run]
- **`aminghaseminia/telegram-offline-asr-tinyasr`** repackages the engine as a CLI and a server. Its tree and its one release hold no Android code or binary. [V]
- No official prebuilt Android `.so` or AAR exists. Build from the pinned source.

## 3. Recommended design

**Engine.** A second library `libdshasr.so` (C JNI over `libtinyasr.a`), loaded lazily inside `try/catch (UnsatisfiedLinkError)`. One worker thread owns every tinyasr call; it pins itself to the big cores and passes their count to `tinyasr_set_threads`. JSON results cross JNI as `byte[]`, copied before the next call.

**Models.** Two language packs, downloaded on demand:

- فارسی → `fa.tzf` with `lang="fa"`. It keeps English technical terms, which matters when dictating to a coding agent.
- English → `en-ru-uk.tzf` with `lang="en"`.
- Each pack also needs `silero_vad.onnx`. `en-fa.tzf` is a 30 MB single-download alternative, at the cost of losing English words inside Persian speech.
- Skip `tinylid` at first: it was right on 5 of 5 clips, but with probabilities of only 0.08–0.42 on short Persian clips. Use a remembered فا/EN switch.

**Download.** `HttpURLConnection` to `files/tinyasr/<name>.part` with `Range` resume, then `GZIPInputStream` to the final file while hashing, compare with the pinned SHA-256 of the unpacked file, rename atomically, delete the `.gz`. Before starting, show size, license and source link, and check for about 80 MB free. Sources in order: GitHub raw at the pinned commit, then Hugging Face `resolve/<revision>/models/…`. Add "import from file" through the existing `FilePicker` for networks where both hosts are blocked [I].

**Capture.** `AudioRecord` with `VOICE_RECOGNITION`, 16 kHz mono PCM16, on its own thread, converted to float in JNI. Limit 5 minutes. Pause, cancel and stop buttons. Stop in `onPause`.

**Recognition.** A live session, starting with `beam=1` and `low_cpu=1` and raising the beam to 4 if the phone has headroom; show partial text in a native overlay, not in the page. If the summed push time passes 70% of the audio time, buffer the rest and decode it with the file API at stop.

**Delivery.** At stop, insert the committed text into the focused DSH composer with `evaluateJavascript("document.execCommand('insertText', false, " + JSONObject.quote(text) + ")")`. The composer is a Lexical `contenteditable` [V in DSH source]; whether Lexical accepts this call is [U] and must be tested on the phone. If it returns `false` or nothing is focused, copy to the clipboard and say so.

**Lifecycle.** Load the models when the microphone button first appears (about 0.2 s on a laptop). Free them after 3 idle minutes and on `onTrimMemory(TRIM_MEMORY_RUNNING_CRITICAL)`. If the library or a model is missing or fails to load, hide the button; DSH's own server-side voice input still works through `MicrophoneGate`.

**Android pitfalls.**

- `RECORD_AUDIO` is already declared. The native request needs its own request code, and one `PromptQueue` must serve it and `MicrophoneGate`, because Android shows one prompt at a time.
- Two captures at once are unreliable: Android 9 allows one capture for the whole system, and later versions may silence one of two [I]. Refuse native dictation while the page holds the microphone, and the reverse.
- From Android 12 the system microphone switch delivers silence without an error. Report "no sound" when the peak stays under 0.001 for 2 s, as the web demo does.
- Recording only while the activity is in front needs no foreground service.
- `extractNativeLibs="false"` needs the new library stored uncompressed and 16 KB aligned, as the build script does for `libdshremote.so`; `scripts/check-apk.sh` line 39 allows exactly one library today.

**Test plan.**

1. Host gate: build the host `libtinyasr.a` and a C harness (`/tmp/tinyasr-exp/cli/asr_cli.c`). LibriSpeech `1272-128104-0000` must give "Mr. Quilter is the apostle of the middle classes and we are glad to welcome his gospel." Common Voice fa `common_voice_fa_18613332` must give `انعکاس مثبت دهید و اعتبار ببخشید`. Both passed here.
2. Negative loads: a `.gz`, a truncated file and a wrong language must return the error strings seen here.
3. Java tests beside `PolicyTest`: PCM16 to float, events to text (`commit`, `replace`, `partial`, `join`, `"\n"`), download resume and hash states.
4. Phone, without the microphone: push a WAV from test assets through JNI; compare the text and log the real-time factor and `VmHWM`.
5. Phone, by hand: permission denied and granted, microphone switch off, rotation, backgrounding and an incoming call while recording, low storage, download interrupted and resumed, hash mismatch, DSH voice input at the same time, Persian text with ZWNJ and line breaks inserted into the composer.

## 4. Experiment record

Sizes, hashes, speeds, memory, error strings and build results are in sections 1 and 2. Recognition results:

| Check | Result |
| --- | --- |
| Persian, `en-fa` | 5 of 6 clips matched the reference apart from punctuation and spelling variants; one lost a repeated word and changed a verb form |
| Persian, `fa` | 4 of 6 matched; one split word, one verb form |
| English, FLEURS 16 s clip | "Javanese" → "Japanese", "peanuts" → "peanutch" on `en-fa` |
| Live session | first partial after 0.32–1.72 s of audio; one `commit` at `finish` for single sentences |

## 5. File-level checklist

| File | Change |
| --- | --- |
| `LICENSE`, `README.md`, `NOTICE.md`, `licenses/GPL-3.0.txt` | Choose GPL-3.0-or-later; add tinyasr, Silero VAD and YODAS notices |
| `vendor/tinyasr/` | Source at `39021c5372df` (`src/`, `include/`, `Cargo.toml`, `LICENSE`, about 0.9 MB) with an `UPSTREAM-COMMIT` file |
| `app/native/dshasr_jni.c` | JNI wrapper; a compiling prototype is `/tmp/tinyasr-exp/jni/dshasr_jni.c` |
| `scripts/toolchain.sh`, `scripts/build-apk.sh` | Find `cargo`; build the static library; link and strip `libdshasr.so`; add it to the APK stored |
| `scripts/check-apk.sh` | Expect two libraries and the new license asset |
| `.github/workflows/ci.yml` | `rustup target add aarch64-linux-android` with a pinned toolchain; host harness test |
| `android/java/…/TinyAsr.java` | Native methods and the worker thread |
| `android/java/…/VoiceModels.java` | Pack registry, download, resume, unpack, hash, delete |
| `android/java/…/VoiceCapture.java` | `AudioRecord` thread, level meter, time limit |
| `android/java/…/VoiceOverlay.java`, `WebLayer.java` | Microphone button and recording bar above the page; right-to-left partial text |
| `WebShell.java` | `insertDictation(text)` |
| `MicrophoneGate.java`, `MainActivity.java` | Shared prompt queue, second request code, lifecycle stops, `onTrimMemory` |
| `NativeBridge.java`, `app/host.blood`, `core/model.blood`, `core/screens.blood` | Requests and events for a "Voice typing" settings screen: packs, progress, consent, delete |
| `android/res/values/strings.xml` | New texts |
| `android/tests/` | Java tests from the test plan |

Effort: 6–9 working days for the native path (build and CI 1, JNI and engine 1.5, model manager and settings screen 2, capture, overlay and insertion 2, tests and phone checks 1.5, licensing 0.5). Risk is medium-low. The WebAssembly path costs about the same and carries high risk in speed and memory.

## Summary

1. TinyASR is a dependency-free Rust library with a small C API; it wants 16 kHz mono float audio and unpacked `.tzf` files.
2. It built for `aarch64-linux-android` in 13 s with stable Rust 1.101 and NDK r28c; the JNI library is 1.0 MB.
3. Rust was not installed on the host, but installing it took 39 s and 729 MB; nothing blocks the native path.
4. Native decoding ran 17–48× real time on one laptop core and used about 50–105 MB; no phone was available to measure.
5. The published WebAssembly build works, but is 2–5× slower, single-threaded in WebView, and holds 82 MiB or more in the shared renderer.
6. Telegram's own Android app uses the native library with a C JNI bridge and `AudioRecord(VOICE_RECOGNITION, 16 kHz)`; no reusable prebuilt artifact exists.
7. Use `fa.tzf` for Persian, because it keeps English words, and `en-ru-uk.tzf` for English; `en-fa.tzf` is a smaller single download that drops English inside Persian.
8. Download packs on demand with resume, verify the SHA-256 of the unpacked file, and store them in `files/tinyasr/`.
9. Show partial text in a native overlay and insert the final text into the DSH composer; that insertion call still needs a test on the phone.
10. The library and models are GPL-3.0-or-later, and DSH Remote has no license yet: choosing GPL-3.0-or-later is a precondition for any release with this feature.
