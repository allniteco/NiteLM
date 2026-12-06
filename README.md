# NiteLM

AllNite Co. · Android application `com.allniteco.nitelm`

NiteLM combines a Jetpack Compose chat interface with a local ARM64 CPU inference runtime. Phase 2 adds GGUF import, model activation and unloading, native generation, cancellation, and local timing metrics. The app requires a separate model file. The reference model is Qwen3.5-0.8B Q4_K_M, quantized by Unsloth.

## Reporting issues

When reporting an issue, include:

- Android version and device model.
- Application version.
- Model name and quantization format.
- Steps to reproduce the issue.
- Expected and observed behavior.

Remove personal information from diagnostic logs before sharing.

## Project overview

NiteLM is a local-first AI assistant for Android, designed around on-device inference, privacy, and resource efficiency.

### Technical architecture

- **Interface:** Kotlin and Jetpack Compose.
- **Inference:** Native C++ runtime powered by llama.cpp.
- **Model format:** Quantized GGUF language models.
- **Execution:** On-device ARM64 CPU inference.
- **Privacy:** Local inference without requiring cloud processing.

## Project overview

NiteLM is a local-first AI assistant for Android, designed around on-device inference, privacy, and resource efficiency.

### Technical architecture

- **Interface:** Kotlin and Jetpack Compose.
- **Inference:** Native C++ runtime powered by llama.cpp.
- **Model format:** Quantized GGUF language models.
- **Execution:** On-device ARM64 CPU inference.
- **Privacy:** Local inference without requiring cloud processing.

## Build and install

Open this directory in Android Studio. Use JDK 21, Android SDK Platform 37, Android NDK `29.0.14206865`, and CMake `3.31.6` with Ninja. If CMake is installed outside the SDK, set `cmake.dir` in the untracked `local.properties` to its installation directory.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:installDebug
.\gradlew.bat :app:connectedDebugAndroidTest
.\gradlew.bat :app:assembleRelease :app:bundleRelease
```

The first native build downloads a SHA-256-pinned llama.cpp source archive. To reuse a verified download, pass `-PnitelmLlamaArchive=C:/path/to/runtime.tar.gz` to Gradle. Native dependency versions and the archive digest are in [CMakeLists.txt](app/src/main/cpp/CMakeLists.txt).

Follow the [model import guide](docs/MODEL_IMPORT_GUIDE.md) to download and verify the GGUF, copy it to the device, import it, and activate it from Installed Models. Debug APKs install over Phase 1 with the same signing key. The release configuration produces an unsigned APK unless a signing configuration is supplied.

See the [Phase 2 report](docs/PHASE_2_IMPLEMENTATION_REPORT.md) for measured results and verification gaps.

For a 16 KB x86-64 Android emulator, build the development ABI using `-PnitelmDevX86=true`. With both a phone and emulator connected, use their explicit ADB serials.

```powershell
.\gradlew.bat -PnitelmDevX86=true :app:assembleDebug :app:assembleDebugAndroidTest
adb -s emulator-5580 shell getconf PAGE_SIZE
```

The normal build produces ARM64 APKs. Use `-PnitelmMinifyRelease=true` to exercise R8 on the release build. The JNI keep rule preserves the bridge class and native method names.

## Model downloads

Model Store can download the verified Qwen3.5-0.8B Q4_K_M model for offline inference. Manual GGUF import remains available. See the [Phase 03 distribution and device verification guide](docs/PHASE_03_DISTRIBUTION.md).
