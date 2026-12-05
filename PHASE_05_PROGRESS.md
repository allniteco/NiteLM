# Phase 05 recovery checkpoint

## Recovered on December 4, 2026

- Inspected Git status and diff summaries. There were 112 status entries spanning earlier phases and Phase 05. `git diff --check` passed. Existing changes were preserved.
- Recovered completed Phase 05 changes and the [screen-by-screen report](docs/PHASE_05_FUNCTIONALITY.md). The chat lifecycle, continuation, Markdown, model onboarding, storage recovery, history, and modes are already implemented.
- Recovered a successful clean build, 22 passing JVM tests, 15 OnePlus regression tests, the offline model-to-chat journey, restart and abrupt-kill recovery, and nine matched inference fixtures. Raw device logs remain in `%TEMP%/nitelm-phase05-results`.
- The handset is connected. Existing installed packages remain isolated from test work.

## Open at resumption

- Revalidate a fresh build and focused handset suite. Review external Markdown export, which the first device run did not exercise.
- Resume the pinned 2B and 4B artifacts. At resumption the host held 1,013,128,948 and 302,169,162 contiguous bytes respectively. The 9B file is partial and has no qualified handset configuration. The 0.8B allowlist remains unchanged.
- Keep the earlier Play identity, signing, entitlement, legacy-data, AI policy and device qualification blockers open.

## Export review

- Found an Activity Result race where export could read the currently selected chat when the picker returned. The request now retains its conversation ID and resolves it after storage initialization. Share and export use the same Markdown formatter. Added a device test for UTF-8, export beyond the intent limit, truncation of stale destination contents, and file-open failure. Fresh build and test results pending.

## Fresh build checkpoint

- Re-executed 149 Gradle tasks with the build cache disabled. Debug APK, instrumentation APK, unsigned migration APK, unsigned AAB, 22 JVM tests, and debug and release lint passed. Lint reported 0 errors and 44 warnings for each variant.
- The resulting APKs and AAB measured 22,526,342, 1,228,875, 18,705,008 and 16,394,395 bytes respectively.
- Started the fresh OnePlus regression in `com.allniteco.nitelm.phase05resume`. The pinned larger downloads are advancing intermittently. Their first resumed transfer in this session timed out after 140 seconds, leaving 2B at 1,071,509,424 bytes and 4B at 395,726,086 bytes.

## Fresh handset regression checkpoint

- All 16 Android regression tests passed in 72.804 seconds, including the new large Markdown export and error-path test and the 600-message failed-save recovery test.
- The unsigned release still declares `com.allniteco.nitescan`, local test code 43, ARM64, and the `com.allniteco.nitelm.MainActivity` launcher. APK ZIP alignment passed for 16 KB. Archive CRC checks passed for the release APK and AAB.
- Exercised the production Export Markdown button through Android DocumentsUI on the OnePlus. The file saved to local Downloads was 78,067 bytes and matched the expected SHA-256, including Unicode, all 2,000 fixture lines, and the incomplete-response marker. Removed only the generated QA output after verification.
- The long-chat Share action directed the user to Export Markdown. A short-chat Share action opened Android's system “Share text” chooser. Dismissed it without choosing a recipient.

## Acquisition checkpoint

- Three resumed transfer attempts advanced the 2B file to 1,241,624,622 bytes and 4B to 528,295,492 bytes before their request timeouts. The 9B partial remains 32,763,904 bytes. Started another 2B resume for its remaining 39,211,218 bytes. Keep both downloads disabled while qualification is pending.

- The final 2B resume completed at 1,280,835,840 bytes. A fresh SHA-256 matched the pinned catalog value `aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223`. Started PC and OnePlus native inference qualification using the verified artifact.

- The PC CPU benchmark ran three repetitions with four threads and zero GPU layers. It averaged 226.19 tokens/s for the 128-token prompt and 23.94 tokens/s for the 64-token generation. Raw results are in `%TEMP%/nitelm-phase05-recovery/pc-2b.json`.

## Native qualification checkpoint

- The checksum-verified 2B fixture passed the OnePlus native benchmark in 37.632 seconds. All three prompts produced 48 tokens. At four threads and 2,048 context, model load took 694 ms. Time to first token was 1.03–1.11 seconds for short prompts and 21.19 seconds for 497 tokens. Peak sampled PSS was 1,499,225 KiB. Android thermal status stayed at 0 during this short, USB-powered run. Removed the temporary handset model copy from the isolated benchmark sandbox. The verified host file and raw benchmark JSON are retained.
- The 2B result is a single handset smoke test on a 4 KB ARM64 runtime. Its public download remains disabled pending sustained and broader hardware qualification. The 4B download remains at 528,295,492 of 2,740,937,888 bytes after repeated transfer timeouts. 9B remains partial and disabled.

## Phase 05 verdict

- Production functionality and the fresh regression suite passed on the available OnePlus. Full Phase 05 remains conditional on larger-model qualification. A Galaxy A15 and a physical ARM64 16 KB runtime were unavailable. Sustained thermal, energy, actual HTTP 429 and physically full storage remain open. The injected storage failure verified recovery of the previous snapshot.
- Keep outstanding Phase 02–04 gates open, including Play version maximum, signing lineage and upload compatibility, purchases and entitlements, legacy sandbox/scanner migration, and Play AI policy, reporting and disclosures. Installed production packages and their data were preserved. No publication or Phase 06 work occurred.
