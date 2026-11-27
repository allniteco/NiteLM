# Phase 2 implementation report

Phase 2 adds an ARM64 llama.cpp backend, app-private GGUF management, inference lifecycle and streaming UI, configurable CPU sampling, cancellation, hardware limits and a test harness. The application ID and existing local conversation format are retained.

The project initially had no Git metadata. The pre-change source was copied to a timestamped baseline outside the project and recorded as local commit `8cadda4` on `main`. Phase 2 is on `development/phase-2-native-intelligence`. No remote was configured. The audit identified a scripted debug engine, unavailable release inference, orphans from the original Android template, and an API 27 theme attribute in the API 26 base resource.

- Native linkage and runtime setup are in `app/src/main/cpp`, with packaging settings in `app/build.gradle.kts`.
- `NativeEngine.kt` and `ModelRepository.kt` implement runtime and storage boundaries. `Domain.kt`, `NiteViewModel.kt` and `LocalStore.kt` connect them to the application.
- `NiteApp.kt` and `Screens.kt` add model controls and lifecycle feedback within the existing Compose design.
- `Utf8StreamTest.kt`, `NativeInferenceTest.kt` and `tools/Measure-NativeInference.ps1` cover streaming and reproducible real-model checks.
- Both upstream licenses are retained in this directory. The model is stored outside the workspace and the APK.

See the other Phase 2 documents for provenance, import, benchmarking and remaining verification.

## Audited toolchain

| Component | Observed version |
| --- | --- |
| Gradle / AGP | 9.8.2 / 9.3.3 |
| Kotlin Compose compiler / Compose BOM | 2.4.21 / 2026.09.00 |
| Android SDK and Build Tools | Compile and target 37, min 26, Build Tools 36.0.0 for package checks |
| Native tools | NDK 29.0.14206865, CMake 3.31.6, Ninja 1.13.2 |
| Host tools | JDK 21, Git 2.55.0.windows.3, Python 3.15.1 |
| ADB | Platform Tools 37.0.1, protocol 1.0.41 |
| Primary device | CPH2719, Android 16, ARM64, 4,096-byte pages |

The audit retained existing Compose, AndroidX and Gradle versions. Phase 1 stored conversations in versioned atomic JSON and used a volatile scripted inference path. The native integration preserves the JSON schema with optional preference fields and removes the scripted path from both app variants. The earlier scripted engine remains available to JVM test fixtures.

## Verification and acceptance

| Area | Result |
| --- | --- |
| Debug, unsigned release APK and release bundle | Built with SDK 37, NDK 29.0.14206865 and CMake 3.31.6. |
| JVM tests | 10 passed, including split UTF-8 for Bengali and emoji. |
| Device instrumentation | Five regression tests on the final APK passed. A separate offline native lifecycle run passed and recorded 16 requests. |
| Android lint | Passed. A concurrent lint run hit an internal Compose detector exception. An isolated rerun completed without disabling or suppressing the detector. |
| R8 | The opt-in release R8 task passed. The mapping kept the JNI bridge class. Signed release runtime verification remains unverified. |
| Model provenance | The pinned 532,517,120-byte download matched the publisher's SHA-256. |
| Model lifecycle | Device instrumentation covered import, activation, cancellation, unloading, duplicate detection, removal and metadata reopening. Android document-picker import was verified separately in the app UI. |
| Offline inference | The OnePlus completed the real-model fixture with airplane mode enabled, Wi-Fi off, and no active default network. Original connectivity was restored. |
| Conversation behavior | Streaming and native cancellation were exercised. The MARBLE fixture recalled history and returned a different answer from a fresh session. Model quality remains task-dependent. |
| Sustained native stress | 100 generation, 20 multi-turn, 20 cancellation and 10 load/unload cycles completed on CPH2719. |
| Native packaging | ARM64 debug and release and x86-64 development APKs passed 16 KB ZIP alignment and ELF LOAD/RELRO inspection for both packaged libraries. |
| 16 KB runtime | Verified on the x86-64 16 KB Android emulator. Native initialization and the real-model lifecycle fixture passed with a 6 GiB guest. ARM64 16 KB runtime remains unverified. |
| Privacy | The app has no Internet permission. The debug manifest's one requested permission is AndroidX's same-package receiver permission. |
| Samsung SM-A155M | Unavailable. No device results. |
| Broader acceptance | Full TalkBack and four-theme regression, repeated Android lifecycle transitions, low-memory and severe-thermal injection on the phone, malicious binary fuzzing, and controlled battery or energy measurements remain open. |
| Distribution | Build artifacts and weights stayed local. No Git remote or artifact publication was used. |

## Reproduce

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest
.\gradlew.bat :app:lintDebug --max-workers=1
.\gradlew.bat :app:assembleRelease :app:bundleRelease
.\gradlew.bat -PnitelmMinifyRelease=true :app:minifyReleaseWithR8
.\gradlew.bat :app:installDebug
```

Follow `MODEL_IMPORT_GUIDE.md` to acquire, verify and copy the exact model. Select it through **Import Model**, activate it in **Installed Models**, and open a chat. Use `tools/Measure-NativeInference.ps1 -Model $model -Serial $serial -Offline` for the offline fixture or `-Stress` for additional native cycles.

## Verdict

**CONDITIONAL PASS.** The offline ARM64 inference path, model lifecycle, device performance and native stress workload are demonstrated on the primary OnePlus. The unavailable Samsung, broader lifecycle and accessibility coverage, and production security and energy measurements prevent full Phase 2 acceptance.
