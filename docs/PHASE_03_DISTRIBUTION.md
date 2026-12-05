# Phase 03 model distribution

Model Store offers the runtime-validated Qwen3.5-0.8B Q4_K_M artifact from a public Hugging Face repository. The app uses a commit-pinned URL, verified HTTPS connections and restricted Hugging Face CDN redirects. It sends no prompts, account credentials or tokens. The consent dialog gives the transfer size and warns that mobile data may be used. Inference runs in the local native engine after installation.

| Quantization | Revision | Bytes | SHA-256 | Release status |
| --- | --- | ---: | --- | --- |
| [0.8B Q4_K_M](https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/6ab461498e2023f6e3c1baea90a8f0fe38ab64d0/Qwen3.5-0.8B-Q4_K_M.gguf) | `6ab461498e2023f6e3c1baea90a8f0fe38ab64d0` | 532,517,120 | `bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517` | Enabled |
| [2B Q4_K_M](https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/f6d5376be1edb4d416d56da11e5397a961aca8ae/Qwen3.5-2B-Q4_K_M.gguf) | `f6d5376be1edb4d416d56da11e5397a961aca8ae` | 1,280,835,840 | `aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223` | Device validation pending |
| [4B Q4_K_M](https://huggingface.co/unsloth/Qwen3.5-4B-GGUF/resolve/e87f176479d0855a907a41277aca2f8ee7a09523/Qwen3.5-4B-Q4_K_M.gguf) | `e87f176479d0855a907a41277aca2f8ee7a09523` | 2,740,937,888 | `00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4` | Device validation pending |
| [9B Q4_K_M](https://huggingface.co/unsloth/Qwen3.5-9B-GGUF/resolve/3885219b6810b007914f3a7950a8d1b469d598a5/Qwen3.5-9B-Q4_K_M.gguf) | `3885219b6810b007914f3a7950a8d1b469d598a5` | 5,680,522,464 | `03b74727a860a56338e042c4420bb3f04b2fec5734175f4cb9fa853daf52b7e8` | Device validation pending |

Hugging Face's revision API reports all four repositories public, ungated and Apache-2.0, with the exact listed byte counts and LFS SHA-256 values. The upstream Qwen license and project notices remain in the repository. The APK and bundle contain no model weights.

## Transfer and storage behavior

WorkManager stores background work and waits for a connected network. The foreground data-sync task shows a notification when Android permits notifications. Pause retains partial bytes. Resume uses the saved strong ETag and sends Range and If-Range. Cancel discards the partial after the active writer releases it. Network errors use exponential backoff. A valid HTTP Retry-After sets an earliest retry time that survives app process death. Android background limits, force stops, quota and data-sync time limits can delay execution.

The partial and final artifact occupy the same private filesystem. The installer checks free space, full length, whole-file SHA-256 and GGUF metadata, then atomically moves the verified file into the model repository. Files that have not passed validation are outside the installed model directory. Activation hashes model bytes before native loading. The existing manual importer remains available.

## Disposable device verification

```powershell
.\gradlew.bat --offline --no-build-cache :app:clean
.\gradlew.bat --offline --no-build-cache -PnitelmDeviceTestSuffix=phase03 -PniteScanVersionCode=43 :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:bundleRelease :app:testDebugUnitTest :app:lintDebug :app:lintRelease
```

The `phase03` suffix applies to debug only. Code 43 is a local release-artifact check. The production application ID remains opt-in and the release artifacts remain unsigned. Install the debug and test APKs into the disposable Phase 03 sandbox. The live test class accepts `phase03` instrumentation arguments `download`, `pause`, `resume`, `cancel`, and `offline`. The offline test temporarily alters one byte in the disposable installed model, verifies activation rejects it, restores it, then checks local generation with no active Android network.

The legacy loopback fixtures under the publishing tools remain for historical reproduction and are outside the Android application. Phase 02's Play Console, signing, entitlement and legacy-data gates remain open.

## December 4, 2026 verification

- PC acquired the full 0.8B file across two requests. The resumed request returned HTTP 206 and transferred 381,227,264 bytes in 376.9 seconds. The complete file matched the pinned SHA-256.
- OnePlus CPH2719, Android 16, exercised the real HTTPS transfer, consent, pause, resume, cancel, network loss and isolated process death. The partial survived both interruptions and grew again after recovery. One 15.18-second window transferred 6,963,200 bytes.
- To complete the installation test in a bounded run, the isolated app was paused after about 49 MB of live transfer. A PC-verified prefix of 530,419,968 bytes was staged with the real CDN validator. WorkManager retrieved the final 2,097,152 bytes from Hugging Face and promoted the SHA-256-verified full model. That resume-to-install sequence took 122 seconds including retries. A full unseeded handset transfer remains unmeasured.
- With airplane mode on and no active default network, a one-byte mutation was rejected before native activation. After restoring the byte, verification plus load took 1,061 ms. Loaded PSS was 784,731 KiB. One two-thread, 2,048-context prompt reached its first token in 716 ms and completed 11 generated tokens in 1,291 ms.
- Deterministic tests exercise HTTP 429 and Retry-After, low storage before the HTTP request, range and redirect validation, cancellation, and checksum rejection. Live CDN throttling with HTTP 429 and a physically full device were not induced. The larger variants still require on-device load and generation qualification.
