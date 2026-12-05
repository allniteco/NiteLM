# Phase 3A manual increment — source review and host-verified development transport

Base: f428948e0f76129aec590a9b549969c2e936efe5. This is a limited development increment, not a Phase 3A pass. No native engine or launcher assets were edited. No Cloudflare deployment or new model download was attempted. Android SDK/Gradle/device verification is unavailable in the authoring environment.

## Build first, without a development key

From the existing project (do not replace its .git, local.properties, native caches or user data), apply the provided patch after checking the working tree. Run:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

If the build fails, preserve the first relevant compiler error and send it for review. No app uninstall or data clearing is required. The release manifest still has no Internet permission. Debug now has Internet permission for the loopback test transport, with a network-security config that disallows other cleartext hosts. The code uses only a fixed loopback URL and refuses redirects. Release has an empty trust key and no distribution controls.

## Resume the existing downloads

Use the directory that contains Codex's existing partial files. The prior import guide used `$env:LOCALAPPDATA\NiteLM\models`; verify before invoking:

```powershell
$dir = Join-Path $env:LOCALAPPDATA 'NiteLM\models'
Get-ChildItem $dir -Force | Select-Object Name,Length
python -B tools/model-pipeline/pipeline.py acquire balanced $dir
python -B tools/model-pipeline/pipeline.py acquire advanced $dir
```

Do not delete partial files or download to a new location by accident. The acquisition pipeline validates SHA-256 and file size before renaming a `.part`. Stop if curl reports a failure and retain the partial. Do not load larger models before memory admission and model-quality tests.

## Local end-to-end signed catalog test (OnePlus)

Requires Python 3.11+, OpenSSL 3 on PATH, Android Studio toolchain, ADB, sufficient free space, and existing verified 0.8B model. The desktop server intentionally serves only the pinned reference artifact and binds only to 127.0.0.1. It does not use Cloudflare. It creates a development private key outside the repository; never share it. If OpenSSL is elsewhere use `--openssl C:\path\to\openssl.exe`.

Terminal A:

```powershell
$dir = Join-Path $env:LOCALAPPDATA 'NiteLM\models'
$fixture = Join-Path $env:LOCALAPPDATA 'NiteLM\catalog-fixture'
$model = Join-Path $dir 'Qwen3.5-0.8B-Q4_K_M.gguf'
python -B tools/model-pipeline/dev_server.py $fixture $model
```

Copy **only** the displayed base64 public key (SPKI). Terminal B:

```powershell
$key = Read-Host 'Paste development PUBLIC key only'
.\gradlew.bat "-PnitelmDevCatalogPublicKey=$key" :app:assembleDebug
adb devices -l
adb reverse tcp:8765 tcp:8765
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

If multiple devices are connected, use `adb -s <serial>` for each command. Use the same debug signing key as the existing installation; do not uninstall if the signature differs. The test relies on platform JCA Ed25519; on unsupported Android versions verification fails closed. Verify support on the OnePlus before testing older devices.

Open Model Store → Refresh signed catalog. Sequence 1 and the 0.8B model should appear. If the model is already installed, use the installed model to verify the listing; a duplicate download is intentionally blocked. To test a fresh transfer without deleting the existing app model, prefer a separate spare test device/emulator or first confirm that the host artifact is available for recovery, then explicitly unload and remove only the model via the app. Conversation data is not to be cleared.

Tap Download / resume. Pause during transfer; tap Download / resume again. Inspect terminal A for HTTP 206, confirm full SHA-256 verification and installation, then activate and generate. If fast USB transfer finishes before pause, use an interrupted-transfer test with a controlled server later rather than claiming pause was tested. After stopping the local server and removing the ADB reverse (`adb reverse --remove tcp:8765`), verify offline generation.

After process death, the bytes and validator remain on disk. Reopen and explicitly tap Download / resume; queue and progress UI restoration are not implemented. The transfer is scoped to the application ViewModel, not a foreground Android transfer service. Do not claim reliable background continuation. No auto-activation.

Optional revocation test only on a disposable test installation: stop server, then restart with `--sequence 2 --revoked`. Refresh and confirm the reference model cannot activate and a currently active model is unloaded. Revocation is intentionally irreversible for that content hash in the development catalog; do not perform this on your everyday test phone unless you accept that effect. Do not clear app data to bypass production revocation. Development key rotation and production trust provisioning are not implemented. For normal restart of the same fixture without changing sequence, add `--serve-existing`.

## Host verification

The original Python pipeline passed five tests. The standalone Kotlin/JVM smoke runner and a local HTTP server tested signed retrieval/cache, tampered bytes, wrong key ID, duplicate JSON keys, interrupted transfer, real HTTP 206 resume + final hash, signed revocation, rollback, missing tombstone, and conflicting same sequence. The fixture was synthetic bytes beginning with GGUF magic, not a valid model. Native parsing, Android networking and UI are unverified. Reproduce on a host with Java 17+, kotlinc, Python and OpenSSL:

```powershell
python -B tools/model-pipeline/test_distribution_host.py
python -B -m unittest discover -s tools/model-pipeline -v
```

## Remaining gates

- Compile/lint and test in Android Studio, including real GGUF end-to-end transfer and in-place upgrade preservation.
- Host–Android indigo discrepancy remains unresolved; native code deliberately untouched.
- Production HTTPS endpoints, trust-key provisioning/rotation, catalog expiration, persistent rollback policy across key changes, Wi-Fi/metered controls, foreground transfer service, persistent queue, automated retry, recovery UI, download telemetry and broader model validation remain unimplemented.
- Development catalog only: its synthetic HTTPS URL is mapped to a fixed loopback path. Never publish its manifest or key.
- Samsung, ARM64 16 KB runtime, accessibility, energy and fuzzing remain open.
- No publication, upload, bucket creation or application signing changes.
