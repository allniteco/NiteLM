# 00 · Baseline, fixes and release evidence

Create the release evidence record and fix verified defects in small independent changes. Capture candidate SHA, variant and dirty patches that affect reproducibility.

## Implementation

Kotlin paths in all handoffs are relative to app/src/main/java/com/allniteco/nitelm.

- Inspect app/build.gradle.kts, merged main/debug manifests, backup XMLs, core/GenerationService.kt, core/NiteViewModel.kt, core/LocalStore.kt, core/OffensiveReport.kt, distribution/ModelDownloadWorker.kt, native CMake and docs/LIVE_LEDGER.md.
- Main manifest sets allowBackup=false. Both backup XMLs are templates and are unreferenced. Wire explicit legacy cloud and API 31+ cloud/device-transfer exclusions for app-private data, DB/WAL and preferences. Verify actual merged rules and OEM behavior. SAF export stays explicit.
- Generation uses shortService. Timeout stops the service and start failures are caught silently. Verify whether generation continues after rejection or timeout. Define foreground-only fallback and persist partial output with a reason when execution cannot continue. Preserve foreground generation. Guard API-specific service calls.
- Record exact download, import, release admission, prefix reuse and Live support per variant. Reconcile stale repo documentation. Audit permissions and exported components. Inspect reporting preview and retry with a fake endpoint and synthetic data.
- Record dependency graph and exact digests. Inspect APK/AAB for all native libraries and 16 KiB ELF/ZIP alignment including optional or patched voice AARs. Use REA only for packaged behavior or JNI discrepancies. Preserve safe CPU dispatch.

## Gates and rollback

Run [verification](VERIFICATION.md). Record device tier, ABI, pages, signing lane, test results, frame times, load, first token, decode, peak PSS, cancellation, and foreground timeouts. Capture good and failure states on an authorized test build. Comparative performance claims require a matching baseline asset and device. Roll back each manifest, service or dependency change independently using a forward version. Do not restore a less protective backup policy.
