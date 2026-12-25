# Independent implementation verification

## Build and device lanes

Run from the repo root with the required SDK/NDK/CMake and the project's digest-pinned native inputs.

    .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
    .\gradlew.bat :app:assembleRelease :app:bundleRelease :app:lintRelease
    adb devices -l
    adb -s <serial> shell getconf PAGE_SIZE
    adb -s <serial> shell getprop ro.build.version.sdk
    adb -s <serial> shell getprop ro.product.cpu.abilist

Use an authorized test install. Match app/test variants and application IDs from Gradle and merged manifests. On a single explicitly selected device run connectedDebugAndroidTest with ANDROID_SERIAL set, or use adb -s with the actual instrumentation target and runner discovered from pm list instrumentation. Record selected classes and result XML. Gate release runtime checks on a release-like minified install with test signing separated from production credentials. Use ZIP alignment check (zipalign -c -P 16 -v 4 on APK) and inspect every packaged ELF LOAD alignment with NDK llvm-readelf -lW. Check splits from AAB as well as APK. Never use Android's page-size compatibility mode as passing evidence.

| Lane | Required coverage |
| --- | --- |
| API 26 ARM64, low RAM | Fresh start, migration fixture, text/chat/document baseline, canceled and broken SAF operations, packages under storage pressure. |
| API 30/31 physical where available | Background/lifecycle, SAF grant and backup/device transfer behavior, OEM differences. |
| API 34/35 | Service types, notification denied, audio focus, activity recreation, 16 KiB lane on available API 35+ image. |
| API 36/37 | Actual target behavior, job quota, adaptive windowing, predictive back and latest release-like smoke. Current known physical device API 36/4 KiB. |
| Larger Android windows | Tablet, foldable or emulator, landscape, split screen, hardware keyboard, 200% fonts, RTL and TalkBack. |
| CPU and audio diversity | Low/mid/high memory ARM64, feature dispatch and unsupported optional packs; speaker/wired/Bluetooth; 4 KiB and 16 KiB. x86-64 dev/emulator is supplementary. |

For test evidence record SDK/ABI, device class and OS build, page size, model and pack digests, network, free memory/storage, thread counts, settings, battery, temperature, candidate and comparator SHA. Exclude serials and personal content from committed logs. Package/version presence alone is not device behavior evidence.

## Benchmarks and regression rules

- Paired comparison on same device/model/settings, synthetic or licensed fixtures, same temperature band and run order alternated. Five warmups and 30 measured runs for p95 latency where practical. For cold starts use ten restarts and report median and observed worst if fewer than 20. Report sample count, failure count and outliers. Never mix cold and warm results. Record p50/p95 elapsed time, PSS, process deaths, model load, first token, tokens/s, cancel-to-idle, index size/latency and voice endpoints where applicable.
- Initial change budgets versus the Phase 00 measured baseline: p95 first token/load and app startup ≤110%; steady text throughput ≥95%; text-only peak PSS increase ≤64 MiB; p95 cancellation ≤500 ms where native operations already permit it, with no worsening from baseline in other cases. No crash/ANR in 30 repeated primary journeys or 100 short cancel/load cycles. Each device lane needs an explicit pass or blocker. Threshold changes require documented evidence and owner approval.
- Corruption and rollback probes use synthetic data: low/disk full, process kill before and after commits, stale callbacks, revoked URI, interrupted writes, concurrent jobs, archive limits, denied permissions, airplane mode, background/foreground and thermal stress. No destructive tests against personal app data.
- Confirm no network attempts in local-only journeys using a test-layer transport recorder and independent device observation where available. Verify no source text, prompts, credentials, meaningful file names or microphone data in logs/notifications/backups apart from explicit user-facing export or report. Check merged permissions and manifest export status.
- Preserve the CPU path and clean loading error on unsupported devices. Verify current user journeys for install/upgrade, navigation, export, model download/import, generation/cancel, continuation, branches, temperature/thread settings, rich markup, voice fallback, reporting and legacy recovery as applicable. Use existing named suites in each handoff and add the specific coverage provided there.

## Audit of Claude Code changes

1. Record claimed phase criteria, exact SHA, affected paths, dependencies and data migrations. Review the diff and applicability of each existing preservation requirement.
2. Reproduce on a clean test checkout and inspect merged manifest, APK/AAB, resolved dependencies and source/runtime correspondence. Use REA when packaging behavior is unclear.
3. Run unit, instrumentation and scenario checks and capture failures with synthetic fixtures and normal user entry points. Check process restart, permission denial, cancellation and rollback independently.
4. File each finding with severity, affected file and line, observed behavior, expected behavior, concise reproduction or failing fixture, impact, suggested correction and independent retest criteria. Critical issues include private data disclosure, destructive migration and unauthorized egress. Block release for verified critical issues, crash/data-loss major issues and missing mandatory lane evidence.
5. Verify the correction against the original failure, adjacent journeys and rollback. Require a forward-compatible escape hatch with stored data readable. Track unverified claims explicitly. Claude Code implements fixes; the auditor reports and retests.
