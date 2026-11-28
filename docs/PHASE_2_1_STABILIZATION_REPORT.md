# Phase 2.1 stabilization report

**Conditional pass.** The current product still runs offline on the OnePlus, with unresolved quality and device coverage.

- Starting HEAD: b047e80, with Phase 2 a340b59 in its ancestry. Subsequent uncommitted UI and launcher asset changes were retained. A binary patch and copies of untracked source/assets were saved in the local temporary baseline folder before Phase 3 implementation.
- Device: OnePlus CPH2719, Android 16, ARM64, 4,096-byte pages. Its installed artifact and the host copy both matched the reference SHA-256. No Samsung Galaxy A15 or 16 KB ARM64 device was attached.
- Runtime: llama.cpp 8e23278c7c36f4429fb237467d50e2935a91e655. Archive SHA-256: 45fcd82e66d2ead60f6186d03eac4e8e09aed5d4a830201a03a05c30410331ce.
- The fresh offline run returned 14 completed generations and two cancellations with no active Android default network. Raw prompts, outputs, settings, resource observations and timings are in [Android data](PHASE_2_1_ANDROID_RAW.json).
- The new platform fixture covers draft persistence across backgrounding and Activity recreation. The defensive importer fixtures cover malformed input, an unsupported architecture, an oversized claim, cancellation, unsafe names and named-artifact checksum mismatch.
- Device process death while generating, rotation during generation, TalkBack, controlled energy capture, sanitizers and full native-parser fuzzing remain unverified.

## Final verification

- Build tasks passed for the debug APK, release APK, release bundle and opt-in R8. The R8 mapping preserved NativeBridge. Android lint reported 0 errors and 36 warnings.
- Ten JVM tests, ten regular device tests, and one separate offline lifecycle test passed. The final offline recheck is in [final data](PHASE_2_1_FINAL_OFFLINE_RAW.json). The lifecycle test asserts saved draft text in editable semantics across the state changes.
- Both APKs passed 16 KB ZIP alignment. That is a packaging check, not a substitute for ARM64 16 KB runtime validation. The APKs and bundle contained no GGUF or key files by extension.
- The device retained the same installed model checksum after an in-place APK update. Three post-update ADB cold launches took 1,134, 1,153 and 1,192 ms.
