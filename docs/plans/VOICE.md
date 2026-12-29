# Voice typing in the native chat

The microphone button in the message field of a native session turns speech into text on the phone. The text goes to the end of the message, where the user reads, changes and sends it. Nothing is sent automatically. The web view keeps the voice input of DSH and does not use this feature.

## Parts

| File | Job |
| --- | --- |
| `voice/native/prebuilt/arm64-v8a/libdshasr.so` | TinyASR and its speech detector, packed uncompressed in the APK. `scripts/build-voice.sh` builds it from `vendor/tinyasr` |
| `TinyAsr` | JNI calls; loads the library at the first use |
| `VoiceController` | One dictation or model operation at a time, on its own thread. `MainActivity` creates it at the first `OP_VOICE` |
| `VoiceCapture`, `VoiceQueue` | `AudioRecord` at 16 kHz mono PCM; a queue of fixed size between the microphone and the recognizer |
| `VoiceModels` | Download, import, check and removal of the model files |
| `VoiceEvents` | The texts of the events |
| `MicrophoneGate` | The Android permission, shared with the web pages |
| `core/voice.blood` | State, the strip over the message field, and the sheet |

The numbers are `OP_VOICE` 23, `ON_VOICE` 17 (state line), `ON_VOICE_LEVEL` 18 (32 bytes) and `ON_VOICE_TEXT` 19 (`partial` or `final`, then the text). `VoiceMsg.command` lists the commands that Blood sends: `open`, `start`, `stop`, `cancel`, `lang:`, `download:`, `import:`, `delete:`, `cancel-model` and `consent`. The final text arrives before the state line that ends the dictation.

## A dictation

1. A tap on the microphone sends `start`. If voice typing is not turned on, a model is missing or the permission was refused, the sheet opens and says what to do.
2. While Android listens, the strip shows the level of the sound, the time and the last words. The keyboard closes when the dictation starts.
3. A second tap on the microphone, or the check mark in the strip, stops the recording. The rest of the sound is recognized, and the text is added to the message.
4. The cross drops the recording and its text.

| Event | Result |
| --- | --- |
| The app goes to the background | Recording stops; the text recognized so far is added to the message |
| The session, the server or the screen changes, or a web page opens | The dictation is dropped |
| Rotation, or a change of the font size | The dictation goes on; the activity is not created again |
| Android ends the process | The dictation is lost; the saved draft stays |
| Five minutes of recording | Recording stops and the text is added |
| A crash in the native code | Voice typing stays off until the app is started again |

A pause does not end the recording: the speech detector only divides the sound for the recognizer. The recognizer is freed from memory three minutes after the last dictation, or earlier when Android asks for memory.

## Models

No model is in the APK. The sheet (**⋯** in a session, then **Voice typing**) shows both languages with their state and size.

| File | Download | On the phone | Languages |
| --- | --- | --- | --- |
| `fa.tzf` | 35,815,700 bytes | 40,114,515 bytes | Persian |
| `en-ru-uk.tzf` | 33,400,935 bytes | 38,257,705 bytes | English in this app; the model also knows Russian and Ukrainian |
| `silero_vad.onnx` | 1,936,861 bytes | 2,204,103 bytes | Speech detector for both |

- **Download** gets the language and, if it is missing, the speech detector. The first source is the pinned commit of `raw.githubusercontent.com/dkaraush/tinyasr`, the second the pinned revision of `huggingface.co/TelegramMessenger/TinyASR`. It needs 80 MiB of free storage and can be cancelled.
- **Import a model file** opens the file picker of Android. It takes the `.tzf` file of that language, or the speech detector, plain or as `.gz`, and needs 48 MiB of free storage. A phone without a network needs both files, imported one after the other. While the detector is missing, the card says so.
- Every file must have the expected SHA-256. A wrong or damaged file is refused and nothing is installed. The hash is checked again before the native code reads a file.
- **Remove** deletes the model; the speech detector goes with the last one.
- The files are in `tinyasr` in the app's no-backup folder.

## Privacy

- The microphone is used only after a tap, with the Android permission, and while the app is visible. The screen stays on during a recording.
- Sound and text are not written to storage, to the log or to the clipboard. The recognized text is part of the draft of the message, which the app saves like typed text.
- Starting the app opens neither the microphone nor the network for this feature and does not load the library. Models are fetched only after **Download**.
- The user turns voice typing on once, after reading these terms in the sheet.

TinyASR and the models are GPL-3.0-or-later, Silero VAD is MIT. `NOTICE.md`, `licenses/` and `assets/licenses/` in the APK have the texts and the source links.

## Test list for a phone

The host tests cover the state, the texts, the model files, the queue and the layout in three appearances, five window sizes and three text sizes. The microphone, the native library and the Android dialogs need a phone:

1. New installation: open the app and a session. Android shows no microphone indicator.
2. Tap the microphone, turn voice typing on, download Persian, cancel at about half, download again.
3. Dictate in Persian; check partial text, the level, the time, the final text and that nothing is sent. Repeat in English.
4. Cancel a dictation with text in the message field: the text stays.
5. Refuse the permission, then refuse it for good: the sheet explains it. Allow it in the settings and dictate.
6. Press Home while recording: the indicator goes off, and the text is in the message on return. Repeat with the lock button and a phone call.
7. Turn the phone while recording. Go back to the list while recording: the indicator goes off.
8. Airplane mode: a download fails with a message; an import works; a file of the other language is refused.
9. Dictate while another app records, then on a phone with little free storage.
10. TalkBack: microphone, cancel, stop, language cards, buttons. Repeat with the largest text, in landscape and with animations turned off.
11. Open the web view and use the voice input of DSH.
12. Remove a model and check the storage of the app in the Android settings.

## Limits

- Only arm64. Other phones get a message.
- Persian and English only, one language at a time, chosen in the sheet.
- A long recording needs time after the stop until its text is complete.
- With animations turned off in Android, the level does not move; time and text still do.
- No history, no voice commands and no widget that starts a dictation.
