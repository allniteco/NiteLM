# NiteLM — Phase 1 frontend foundation

AllNite Co. · version 0.1.0 (1) · `com.allniteco.nitelm`

This is an independent native Android Studio **source project**, based on the supplied UI concepts and selectively adapted RapidMRT corner-shape and typography components. It is not a renamed RapidMRT or NiteScan application. The package ID and namespace are both `com.allniteco.nitelm`.

## Open in Android Studio (Windows)

1. Extract the ZIP to a normal writable folder, e.g. `C:\Users\User\AndroidStudioProjects\NiteLM` (avoid nested duplicate project folders).
2. In Android Studio choose **File > Open** and select the extracted `NiteLM` directory containing `settings.gradle.kts`.
3. Use the IDE's compatible Gradle JDK (Java 17+; use the same JDK/toolchain that builds your supplied RapidMRT project). Install Android SDK Platform 37 if needed.
4. Sync Gradle with Internet access. Do not copy `local.properties` or signing credentials from another project.
5. Select the `app` run configuration and `debug` variant; connect a test phone with USB debugging and press Run.

From PowerShell in the project root:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:installDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```

Toolchain is intentionally aligned with the supplied RapidMRT archive: AGP 9.3.3, Kotlin Compose plugin 2.4.21, Compose BOM 2026.09.00, Gradle 9.8.2, min SDK 26 and compile/target SDK 37. Exact artifacts and SDK availability must be confirmed by a successful sync on your machine. If the IDE recommends changes, capture the exact error first; do not change versions indiscriminately.

## What works in the source implementation

- New chat, scripted streaming in **debug only**, stop, regenerate, local history, search, pin, bookmark, rename, share text, duplicate, branch and delete.
- Home and Focus layouts, adaptive intelligence selector, attachment picker (metadata preview only), model catalog/filter/details and quantization preference preview.
- Installed/download empty states, real device RAM/storage/battery/CPU information, candidate recommendations, inference preference controls, privacy, storage and appearance settings.
- Four themes: Light, Dark, Black, System. Android font scaling plus an additional text-size preference, reduced optional motion, edge-to-edge and IME-aware composer.
- App-private local JSON with atomic writes, separate inference interface, no network permission, no advertising or telemetry. No model files are bundled.
- Exact supplied white monogram on black with an inset adaptive foreground. Original SVG is preserved in `docs/`.

## Important boundaries

Debug responses are clearly scripted demonstrations, not an AI. Release uses an unavailable engine and cannot produce mock AI responses. No real inference, model downloads/import parsing, remote compute, live web tools, voice or vision analysis are integrated. No application-level encryption or complete localization. Technical formatting currently supports simple Markdown-style headings, bullets and monospaced fenced code, not full LaTeX, tables or chart rendering. Task-progress UI is basic streaming status, not the advanced tool activity workflow from the reference. Several future workspaces are explicitly labeled placeholders; download state variants beyond empty states require a later transfer engine. Real visual fidelity, accessibility, Android compilation and device performance remain unverified. No APK/AAB or signing key is included.

## Next milestone

First successfully build and run the debug app on your two test devices. Verify screen density, keyboard insets, font scaling, navigation, process restart and persistence. Then integrate a single pinned GGUF model and llama.cpp through `IntelligenceEngine`; only after that add a signed model registry and Cloudflare downloads. Do not publish Phase 1.

See `docs/PHASE1_REPORT.md` for the route inventory, verification results and known gaps.
