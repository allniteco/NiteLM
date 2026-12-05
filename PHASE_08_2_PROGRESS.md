# Phase 08.2 qualification checkpoint

## Baseline

- Resumed Phase 08.1 with its verified archive recovery, local report operations, 35 JVM tests, handset regressions and 0.8B USB-powered stress evidence intact. Only the pinned 0.8B artifact remains enabled.
- The connected OnePlus is ARM64, Android API 36, with 4,096-byte pages. The test phone and production install are separate concerns. No production install or account setting has been changed.
- Requested owner-confirmed version codes, public URLs and permission for a synthetic report, plus access to a disposable upgrade target and additional hardware or wireless ADB.

## New local evidence

- Ubuntu/WSL ran the pinned ggml GGUF reader built with Clang AddressSanitizer and UndefinedBehaviorSanitizer. A no-tensor valid control and the SHA-256-verified 0.8B model were accepted. All 512 deterministic malformed inputs were rejected with no sanitizer finding. This covers the x64 host metadata reader in no-allocation mode. Android JNI and native tensor allocation, parser isolation and deeper coverage remain open.
- A new direct evaluation of the compiled safety rules used 14 restricted and 14 benign fixtures across English, Spanish, French, German, Portuguese, Hindi and Bengali. It blocked 7 restricted and allowed 10 benign. These targeted fixtures establish misses and false positives, not population-level rates. The release safety gate failed.
- Re-ran the final JVM regression and lint locally as requested. No source implementation was changed. Production-mode build and on-device regression remain pending owner-confirmed release settings.
- The [owner checklist](docs/PHASE_08_2_OWNER_CHECKLIST.md) records the separate-device signed upgrade, original-key export, authorized public deployment, synthetic verification, wireless debugging, device targeting and signing steps.

## Verdict

- **VERIFIED:** 35 JVM tests, zero test failures, and debug/release lint with 0 errors and 41 warnings per variant. The pinned 0.8B allowlist was preserved. No changes to application code, production signing configuration or Play device targeting were applied.
- **FAILED:** The multilingual safety fixture gate. Improved safeguards and a repeat evaluation are required before release.
- **BLOCKED:** Original-key migration on a compatible signed disposable installation. Owner action and a compatible delivery-signed APK are needed.
- **BLOCKED:** Live public policy, report receipt, moderation, retention and deletion. Approved public URLs and owner-deployed infrastructure are needed.
- **BLOCKED:** Unplugged battery and sustained thermal qualification, Galaxy A15 and physical ARM64 16 KB. The attached handset was still USB-powered. Broad device availability has not been qualified and device catalog restrictions were not applied.
- **BLOCKED:** Final production properties, production build, targeted device rerun and manual signing. The owner-confirmed Play values and approved endpoints have not been supplied.
- **NO-GO:** Preserve the existing release. No credentials were accessed and no signing, deployment, publication or submission occurred.
