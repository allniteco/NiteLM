# Phase 02 build and migration

Use JDK 21, SDK Platform 37, NDK 29.0.14206865 and CMake 3.31.6. The wrapper pins Gradle 9.8.2 and CMake verifies the pinned llama.cpp source archive by SHA-256. Use the pinned local archive option in the README if a fresh machine cannot fetch it. The offline commands below assume Gradle dependencies and native sources are already cached.

Run a clean build, then build the isolated device APKs and the unsigned migration candidate together. Code 43 is for local artifact verification only. The actual upload code must exceed the highest applicable code confirmed in Play Console.

```powershell
.\gradlew.bat --offline --no-build-cache :app:clean
.\gradlew.bat --offline --no-build-cache -PnitelmIsolatedDeviceTest=true -PniteScanVersionCode=43 :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:bundleRelease :app:testDebugUnitTest :app:lintDebug :app:lintRelease
```

Omit both properties for routine development under `com.allniteco.nitelm`. The test flag gives debug builds their own `com.allniteco.nitelm.phase02` sandbox. The version-code property affects release only and switches it to `com.allniteco.nitescan`. The namespace and native JNI symbols remain under `com.allniteco.nitelm`. Candidate release builds use ARM64 and remain unsigned.

For device verification, check that neither isolated package exists before installing the debug and instrumentation APKs. Run the instrumentation runner explicitly against the isolated install. Use a checksum-verified reference GGUF in that sandbox for the optional real-model lifecycle test. Keep the installed NiteScan and NiteLM packages available for comparison.

## Legacy records and export

The local NiteScan project and installed APK use version code 42. The local APK uses debug signing and its certificate matches the installed copy. The local NiteScan Git repository has no commits. Its configured remote has eight commits and points to `com.allniteco.qrnitescan`, a different package at version code 24. The remote cannot establish the target package's release history. Confirm the Play app-signing certificate or lineage, upload-key status and version codes across Play tracks before signing or attempting an update.

NiteScan stores document and collaboration JSON in private preferences and keeps PDFs, page images, originals, masters, versions and restored media in private directories. Its v1 ZIP backup includes document records and the listed media directories, with options for originals and collaboration. The ZIP can contain sensitive material. Export via NiteScan's own document-picker flow to a user-controlled protected destination. Validate sample restore and file counts on a disposable installation, since the legacy restore path replaces document state.

The v1 archive omits the private vault, encrypted profile and form drafts, and other settings. Plan a separate user-authorized export or continuity path for these items. The vault relies on AndroidKeyStore. Copying ciphertext or the v1 archive alone does not establish that vault content can be recovered. Confirm that protected content can be opened in NiteScan before any migration rehearsal.

Use synthetic scans, originals, versions, collaboration records and vault fixtures to rehearse a signed same-package upgrade on a disposable device or profile. Verify export integrity, private-file preservation, and continued user access. NiteLM currently provides no reader for the legacy schema and no scanner workflow. Keep the production update gated until those records and workflows have an approved continuity path. Data belonging to the separate NiteLM package needs its own user-directed transfer path if it is in scope.

The inspected local source and APKs for `com.allniteco.nitescan` have no billing permission or Play Billing integration. The QRNiteScan remote has a Play Billing implementation for in-app products under its own package. Existing Play products, subscriptions, backend grants or users' purchase entitlements for the target package need separate verification in Console before any change to access or fulfillment.
