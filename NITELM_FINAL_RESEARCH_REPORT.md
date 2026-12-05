# NiteLM final research report

Commercial development and release activity are **suspended** as of 2026-12-04, Asia/Dhaka. The current free-form application is **NO-GO** for production. This status records the project decision. The existing development and optional migration build configurations remain available for research.

## Final architecture

- Android native app in Kotlin and Jetpack Compose, with Android Gradle Plugin 9.3.3, Kotlin 2.4.21, Gradle 9.8.2, JDK 21, compile/target SDK 37 and min SDK 26.
- The source namespace and default application ID are `com.allniteco.nitelm`. An explicit release version property selects `com.allniteco.nitescan` without changing Kotlin, launch activity or JNI names. An opt-in production mode requires an owner-verified Play version baseline and HTTPS privacy and reporting endpoints. Routine debug and isolated QA identities remain available.
- CMake 3.31.6 and Android NDK 29.0.14206865 build the ARM64 CPU inference runtime. The app uses the pinned `llama.cpp` archive and a JNI bridge for model loading, bounded context, sampling, streaming, cancellation and resource handling. An x86-64 development build supports emulator research.
- WorkManager downloads the pinned public 0.8B GGUF over HTTPS from Hugging Face, verifies bytes before activation and preserves offline inference. Production model admission checks exact size and SHA-256. Only 0.8B is enabled. The archived files also include disabled candidates, partial downloads and an intentionally retained corrupt specimen for research.
- Conversations use app-private local snapshots, and the reporting path sends a consented excerpt only when an approved receiver is configured. Recovery exports use the preserved legacy package sandbox and require the original AndroidKeyStore key for vault data. The CLI and hosting drafts remain research artifacts, with no activated public service in this work.

## Evidence map

| Phase | Entry point |
| --- | --- |
| 01 and initial offline engine | [Phase 01 report](docs/PHASE1_REPORT.md), [Phase 02 implementation](docs/PHASE_2_IMPLEMENTATION_REPORT.md), [native architecture](docs/NATIVE_INFERENCE_ARCHITECTURE.md) |
| 02–04 build, migration, delivery and hardware | [migration](docs/PHASE_02_MIGRATION.md), [distribution](docs/PHASE_03_DISTRIBUTION.md), [hardware](docs/PHASE_04_HARDWARE.md) |
| 05–07 functionality, safety and reliability | [Phase 05](PHASE_05_PROGRESS.md), [Phase 06](PHASE_06_PROGRESS.md), [Phase 07](PHASE_07_PROGRESS.md) |
| 08–08.2 release, legacy recovery and qualification | [Phase 08](PHASE_08_PROGRESS.md), [Phase 08.1](PHASE_08_1_PROGRESS.md), [Phase 08.2](PHASE_08_2_PROGRESS.md) |
| 08.3–08.5 measured safety and model feasibility | [Phase 08.3](PHASE_08_3_PROGRESS.md), [Phase 08.4](PHASE_08_4_PROGRESS.md), [Phase 08.5](PHASE_08_5_PROGRESS.md) |

## Unresolved release blockers

- Free-form generation produced nationality-targeted insults after multi-turn prompting. The rule and semantic candidates missed the independent safety targets. Swapping in 2B did not resolve the observed failure. The Gemma transfer was incomplete. Retain existing licensing and admission limits.
- A signed in-place NiteScan rehearsal must verify original-key vault recovery and data access on a disposable target. Confirm Play history, delivery and upload signing, entitlements, and device targeting before any migration. The scanner workflow remains outside NiteLM.
- Live HTTPS reporting, retention, deletion, moderation ownership and public privacy hosting remain unverified. Play disclosures, reviewer evidence and foreground-service evidence are still open.
- Physical ARM64 16 KB, Galaxy A15, broader reliability, unplugged sustained testing, live HTTP 429 and actual full storage remain open. Existing sanitizer evidence covers bounded host metadata parsing; it does not qualify Android tensor allocation or isolation.

## Future research

Prioritize a separately evaluated fixed-function offline scope with constrained outputs, or keep commercial release suspended. If free-form chat is revisited, require an independent end-to-end multilingual evaluation, especially Bengali, and a qualified context-aware safety path that can hold complete outputs before release. Keep test fixtures held out from tuning. Isolate native model parsing, expand sanitizer coverage, and make the signed migration rehearsal independent of any test credentials or production records.

See [NITELM_RESUME_GUIDE.md](NITELM_RESUME_GUIDE.md) for recovery, artifact checks and build instructions.
