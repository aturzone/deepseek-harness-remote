# Third-party notices

DSH Remote is licensed under the GNU General Public License v3.0 or later (see LICENSE).

The repository contains source from tinyasr (https://github.com/dkaraush/tinyasr, commit 39021c5372df3d311c9968583c60331e03ab097b) under GPL-3.0-or-later, its quantized speech models (downloaded on demand, GPL-3.0-or-later), Silero VAD (MIT), and test clips referenced in scripts/test-voice-host.sh (LibriSpeech CC BY 4.0; hezarai/common-voice-13-fa). See licenses/tinyasr.txt, licenses/Silero-VAD.txt and licenses/GPL-3.0.txt. The APK contains the library as `lib/arm64-v8a/libdshasr.so` and loads it when voice typing is used for the first time. The speech models are not in the APK; the app downloads them on request, or imports a file from the phone.
