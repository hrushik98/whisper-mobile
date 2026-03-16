# Whisper Mobile

A fully **offline, on-device** speech-to-text Android app powered by [whisper.cpp](https://github.com/ggerganov/whisper.cpp) (OpenAI Whisper via GGML). No cloud, no API keys — everything runs locally on your device.

Built with Kotlin + Jetpack Compose + Android NDK/JNI.

---

## Screenshots

> _Coming soon_

---

## Features

- **100% offline** — transcription never leaves your device
- **whisper.cpp** inference via Android NDK (C++ compiled to ARM64)
- One-time model download from HuggingFace on first launch
- Supports 4 model sizes: Tiny, Base, Small, Medium
- 16kHz mono PCM recording → WAV → Whisper inference pipeline
- Animated waveform during recording
- Copy / Share transcription output
- Transcription history within the session
- Thread count tuning (default: 4 threads for big cores on Snapdragon devices)
- Material 3 dynamic theming (light + dark)

---

## Architecture

```
HuggingFace CDN
      │  (one-time model download on first launch)
      ▼
Internal Storage  ←──────────────────────┐
(filesDir/models/)                       │
      │                                  │
      ▼                                  │
AudioRecord (Mic)                  ModelDownloadManager
  16kHz Mono PCM                    (OkHttp streaming)
      │
      ▼
WAV file (cacheDir/audio/)
      │
      ▼
JNI Bridge  (Kotlin → C)
      │
      ▼
whisper.cpp (GGML inference, ARM64 NEON)
      │
      ▼
Transcription text → WhisperViewModel → Jetpack Compose UI
```

---

## Supported Models

All models are downloaded from the official [ggerganov/whisper.cpp](https://huggingface.co/ggerganov/whisper.cpp) HuggingFace repository.

| Model | Size | Speed | Accuracy |
|---|---|---|---|
| `ggml-tiny.en.bin` | ~75 MB | Fastest | Basic |
| `ggml-base.en.bin` | ~142 MB | Fast | Good |
| `ggml-small.en.bin` | ~466 MB | Balanced | **Recommended** |
| `ggml-medium.en.bin` | ~1.5 GB | Slower | Great |

> Recommended: **Small** model on any flagship device (e.g. Snapdragon 8 Gen 3). A 30-second clip transcribes in ~3–6 seconds.

---

## Tech Stack

| Layer | Technology |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose + Material 3 |
| Native inference | whisper.cpp v1.7.1 via Android NDK |
| Build system | CMake + FetchContent (auto-downloads whisper.cpp) |
| JNI Bridge | C (`jni_bridge.c`) |
| Networking | OkHttp 4 |
| Async | Kotlin Coroutines |
| Architecture | MVVM + StateFlow |

---

## Requirements

- Android 8.0+ (API 26+)
- ~500 MB free storage (for the Small model)
- Internet connection on first launch only (model download)

---

## Build Instructions

### Prerequisites

- Android Studio (latest stable)
- NDK installed via `SDK Manager → SDK Tools → NDK (Side by side)`
- CMake installed via `SDK Manager → SDK Tools → CMake`

### Steps

```bash
git clone https://github.com/hrushik98/whisper-mobile.git
cd whisper-mobile
```

Open in Android Studio, let Gradle sync complete (first sync will automatically download whisper.cpp v1.7.1 via CMake FetchContent), then run on a connected device.

> **Note:** CMake FetchContent clones whisper.cpp during the first build — this requires internet and takes a few minutes. Subsequent builds are cached.

### Build APK from terminal

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk
```

---

## Project Structure

```
app/src/main/
├── cpp/
│   ├── CMakeLists.txt          # Builds whisper_jni.so via FetchContent
│   └── jni_bridge.c            # JNI: WAV reading → whisper_full → text
├── java/com/whisper/mobile/
│   ├── MainActivity.kt         # NavHost: download → main → settings
│   ├── audio/
│   │   └── AudioRecorder.kt    # 16kHz PCM capture → WAV file
│   ├── data/
│   │   └── TranscriptionState.kt  # Sealed classes + WhisperModel enum
│   ├── jni/
│   │   └── WhisperJNI.kt       # external fun declarations
│   ├── model/
│   │   └── ModelDownloadManager.kt  # OkHttp streaming download
│   ├── viewmodel/
│   │   └── WhisperViewModel.kt  # State + coroutine orchestration
│   └── ui/
│       ├── screens/            # DownloadScreen, MainScreen, SettingsScreen
│       ├── components/         # WaveformAnimation, RecordButton
│       └── theme/              # Material3 theme
```

---

## How It Works

1. **First launch:** User selects a model size and downloads it from HuggingFace. Saved to `filesDir/models/` (no external storage permission needed).
2. **Model loading:** `WhisperJNI.loadModel()` calls `whisper_init_from_file_with_params()` in C and returns a context pointer held in the ViewModel.
3. **Recording:** `AudioRecord` captures 16kHz mono PCM. Raw bytes are accumulated and written to a `.wav` file with a proper RIFF header.
4. **Transcription:** `WhisperJNI.transcribeAudio()` reads the WAV, strips the 44-byte header, converts `int16` → `float32` (normalized to `[-1, 1]`), then calls `whisper_full()`. All segment text is concatenated and returned as a `String`.
5. **UI:** `WhisperViewModel` drives a `sealed class TranscriptionState` (`Idle → Recording → Processing → Done`) observed by Compose via `StateFlow`.

---

## License

MIT License — see [LICENSE](LICENSE) for details.

---

## Acknowledgements

- [whisper.cpp](https://github.com/ggerganov/whisper.cpp) by Georgi Gerganov
- [OpenAI Whisper](https://github.com/openai/whisper) original model
- [GGML](https://github.com/ggerganov/ggml) tensor library
