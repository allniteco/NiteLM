# Phase 07 progress

## Baseline

- Preserved 124 prior working-tree entries. Phase 02–06 checkpoints and release gates are the baseline.
- ADB sees the OnePlus Nord CE5. The Galaxy A15 is unavailable. The PC is x64 and the current emulator inventory listed no AVDs.
- Phase 06 baseline lint reported 45 warnings per variant. Phase 05 recorded identical output hashes in nine matched 0.8B fixtures, with short decode dropping from 18.26 to 17.07 tokens/s under different thermal conditions.
- The 2B host artifact is complete at 1,280,835,840 bytes. The 4B partial begins at 528,295,492 of 2,740,937,888 bytes. The optional 9B remains disabled.

## Implementation and host checks

- Startup reads chat and model metadata concurrently on I/O dispatchers. Cumulative safety review now runs off the UI thread before any approved deltas reach UI or checkpoint storage.
- Added narrow Spanish, French and Bengali regression coverage, retaining combining marks used by Bengali and NFKC normalization. Comprehensive multilingual moderation remains open.
- Addressed selected lint findings, preserving synchronous persistence of rate-limit cooldowns.
- The pinned native host CLI rejected 96 seeded random, truncated and incomplete-header inputs. No timeouts, abnormal exits or successful loads occurred in 2.426 seconds. This was a bounded probe without sanitizers.
- Prepared managed HTTPS deployment instructions, a health check, and static privacy-policy HTML with pending publication details. No remote resources were created or published.

## Build and benchmarking checkpoint

- Fresh ARM64 build re-executed 149 tasks. All 31 JVM tests passed, including interrupted transfer, HTTP 429 simulation, low-space rejection, and the multilingual fixtures. Debug and release lint each reported 40 warnings and no errors, down from 45.
- ARM64 debug 22,566,606 bytes, test APK 1,321,862 bytes, unsigned release APK 18,728,356 bytes, AAB 16,416,258 bytes. Preserved ARM64 artifacts independently of the x86 development build.
- Re-staged the independently verified 2B model on the OnePlus. The first four-thread block averaged 12.07 decode tokens/s and 22.84 long-prompt tokens/s. The two-thread block averaged 5.74 and 8.95 respectively, with about 20% more process CPU time for identical fixture budgets. A repeat four-thread block and hash comparison are pending. All use the same pinned model and budgets.
- Located the earlier 16 KB x86 AVD under its separate temporary AVD home. The current handset reports 4,096-byte pages. The SDK has no installed ARM64 16 KB image.

## Matched handset measurements

- Six paired, alternating force-stop launches against the same saved-chat fixture measured 1,845 ms baseline median and 1,780.5 ms candidate median, about 3.5% lower. Individual times overlap. This mixed-device-session ADB run does not establish a controlled cold-start speedup.
- Repeated four-thread 2B blocks averaged 12.07 and 11.43 decode tokens/s and 22.84 and 22.13 long-prompt tokens/s. The two-thread block averaged 5.74 and 8.95 respectively. Both four-thread blocks produced the same six output hashes. Two of six differed when switching to two threads. Peak sampled PSS ranged from 1,480,473 to 1,495,369 KiB. These were USB-powered runs at Android thermal status 0. No battery-drain conclusion is supported.
- Retained existing thread defaults and the 0.8B production allowlist. 2B passed repeated short OnePlus workloads at four threads but wider sustained qualification is open.
- Verified ARM64 APK ZIP alignment, archive CRCs, and 16,384-byte load-segment alignment in both native libraries in the APK and AAB. This packaging result is separate from physical ARM64 16 KB runtime validation.

## Device regression and lifecycle

- All 18 focused OnePlus regression tests passed in 130.234 seconds. Offline end-to-end chat/import passed in 41.232 seconds. The host then force-stopped the isolated app after observing an incomplete reply committed while generation was active. Fresh instrumentation recovered that reply.
- Background cancellation settled in 1,025 ms and the app unloaded and reactivated the model after an injected low-memory callback. Seven sampled frames had p50 94.48 ms and p95 139.17 ms. Historical Phase 04 captured 17 frames at p95 242.05 ms and cancellation in 930 ms. Sample sizes and conditions differ, so frame jank and the slower observed cancellation remain open.
- The x86_64 emulator reported 16,384-byte pages and passed the checksum-verified 0.8B three-prompt native benchmark. Native startup/invalid model and both report protocol tests also passed. The Compose onboarding test hit Espresso's Android 37.1 reflective input API incompatibility. UiAutomator independently confirmed that onboarding rendered on that same image.
- Four contiguous 4B HTTPS attempts timed out after reaching 804,769,799 bytes. Additional nonoverlapping range fragments and an isolated Xet-client attempt are pending. No 4B runtime was admitted.

## Final performance and model evidence

| OnePlus 0.8B metric | Phase 04 | Phase 05 | Phase 07 |
| --- | ---: | ---: | ---: |
| Median short prompt first token, ms | 505 | 494 | 515.5 |
| Median short decode, tokens/s | 18.26 | 17.07 | 21.03 |
| Median 497-token prefill, tokens/s | 52.56 | 53.26 | 51.41 |
| Peak sampled PSS, KiB | 751,484 | 757,920 | 806,438 |
| Native model load, ms | 668 | 646 | 582 |

All nine matched greedy outputs had identical SHA-256 across phases. Android thermal status was 1 in Phases 04 and 07 and 0 in Phase 05. These are repeat measurements using corresponding prompt and output settings. They do not identify a causal speedup. Phase 07 decoded faster while first-token latency, long prefill and memory were worse than Phase 05. The seven-frame lifecycle median was 94.48 ms versus the historical 17-frame median of 15.4 ms, so frame consistency remains open.

- PC rehashed 2B and measured 207.85 prompt and 24.86 generation tokens/s at four CPU threads over three repeats. Wider device, controlled battery and prolonged thermal qualification are open.
- Stopped the 4B attempts after repeated timeouts and a zero-byte Xet attempt. Retained the contiguous 804,769,799-byte artifact and 322,717,793 bytes of separate nonoverlapping range fragments. Full checksum verification was impossible. 4B and optional 9B remain disabled. Only 0.8B is supported for public download.
- Restored the normal local build outputs to ARM64 after the x86 development build. The restored instrumentation APK was 1,233,127 bytes. The staged instrumentation APK used for device tests was 1,321,862 bytes. No release signing, deployment or publication occurred.

## Release blockers

- Confirm Play track version ceilings, app signing lineage and upload-key compatibility, and historical purchases, subscriptions and entitlements. Version code 43 remains local only.
- Rehearse a signed upgrade with disposable NiteScan data. Establish continuity for scans, originals, versions, collaboration, protected vault, encrypted profile, drafts and settings. Resolve scanner workflow and any separately installed NiteLM data migration in scope.
- Validate 2B on wider hardware and for sustained operation, finish 4B acquisition and qualification, cover the unavailable Galaxy A15, and verify physical ARM64 16 KB runtime. Continue frame latency, cancellation, memory, ANR, accessibility, unplugged energy and sustained thermal qualification. Fix the Android 37.1 Espresso test harness incompatibility.
- Induce real HTTP 429 and full device storage safely. Current results cover simulation and earlier real interruption/resume. Complete Android foreground service evidence and outstanding OS notification/timeout checks.
- Validate multilingual safety and false positives at realistic scale. Complete sanitizer fuzz coverage and native custom-model parser isolation. A bounded random/truncation probe cannot qualify the parser.
- Approve and host the public privacy policy. Approve and deploy the managed report endpoint, confirm live device receipts, and verify monitoring, abuse controls, moderation, retention and deletion. Complete the Play declarations and evidence only in a later authorized release phase.

Phase 07 stabilized parts of the application and passed the focused regression paths. It did not pass the full production release gate.
