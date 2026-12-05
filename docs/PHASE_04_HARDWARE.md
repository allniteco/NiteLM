# Phase 04 inference and hardware qualification

The CPU runtime preserves the pinned llama.cpp revision, model weights, tokenizer, chat template and sampling configuration. It publishes the first sampled piece before decoding that token for the next step, and reuses UTF-8 buffers. On devices with sufficient RAM and thermal headroom it can reuse the native context allocation. It clears all KV and recurrent data before a new request and never reuses an earlier conversation's token state. The context is released after cancellation, backgrounding, memory restriction or 30 seconds of inactivity.

Requested inference settings are ceilings. Eligible CPU execution uses up to four logical threads, with lower limits for Battery Saver, moderate heat and low-RAM devices. Available memory and the device's RAM class constrain context size and output. Severe heat or low memory interrupts generation. Activity backgrounding stops foreground inference and loading while the separate WorkManager model transfer remains eligible to run.

## Excessive CPU exit

The historical OnePlus exit record classified NiteLM as empty, importance 400, with 115.48 seconds of CPU in a 300.11-second accounting window and a 25% limit. It contains no trace, so it does not identify the workload. Foreground lifecycle cancellation addresses work that could otherwise continue after the UI leaves the foreground. Thermal and memory controls provide independent stops during active inference.

## Matched OnePlus baseline

Three repetitions of three fixtures used the same checksum-verified 0.8B artifact, a 2,048-token context, four requested threads, greedy sampling and a 48-token output ceiling. Transfers were paused during both initial comparison runs. Android thermal status began at 0 for the baseline and 1 for the first candidate. Compare these samples as measurements from the same device and prompts with differing thermal conditions.

| Metric | Phase 03 baseline | Initial Phase 04 candidate |
| --- | ---: | ---: |
| Cold launch, median of five | 1,501 ms | 1,571 ms |
| Existing-task return, median ADB wait | 31 ms | 32 ms |
| Native model load, one sample | 721 ms | 668 ms |
| SHA-256 pass before native load, one sample | 826 ms | 920 ms |
| Short-prompt first token, median | 573 ms | 505 ms |
| 497-token prompt, median preparation/evaluation | 9,809 ms | 9,455 ms |
| Short-prompt decode, median | 19.29 tokens/s | 18.26 tokens/s |
| Short-prompt end-to-end, median | 3,036.5 ms | 3,063 ms |
| Process CPU, median across all requests | 11,253 ms | 12,036 ms |
| Maximum sampled PSS | 805,256 KiB | 751,484 KiB |

All nine paired responses have identical SHA-256 digests. Startup, decode throughput and CPU usage did not improve in this first comparison. Lower sampled PSS is an observation rather than a demonstrated allocator saving. The startup figures here precede the final initialization pass that reads preferences and scans installed models in one IO dispatch.

The separately compiled llama.cpp CPU benchmark on the Ryzen 7 7700 measured **354.95 prompt tokens/s** at 128 tokens and **45.95 generation tokens/s** at 64 tokens for the 0.8B model with four host threads. The host measurements are not comparable to mobile UI or thermal results.

## Reproducing the fixtures

Build an isolated ARM64 APK and test APK with `-PnitelmDeviceTestSuffix=phase04`. For the x86 16 KB runtime check, use `-PnitelmDeviceTestSuffix=phase04emu -PnitelmDevX86=true`. Stage the verified artifact as `files/phase04-fixture.gguf` in the isolated package. To exercise a downloaded artifact, leave that fixture absent and run the test in `com.allniteco.nitelm.phase04download`.

Run `HardwareBenchmarkTest#matchedInference` with `hardwareModel=0.8B`, `hardwareThreads=4` and `hardwareRepeats=3`. Set `hardwareOffline=true` to require no current Android default network. The test writes token counts, timings, sampled PSS, process CPU time, thermal and battery observations, and output hashes to `files/phase04-benchmark.json`. Run `HardwareBenchmarkTest#backgroundCancellationAndMemoryRecovery` with `hardwareLifecycle=true` to measure transition cancellation and streaming frames and verify recovery from a simulated low-memory callback.

The candidate still targets `com.allniteco.nitescan` only when explicitly built with `niteScanVersionCode`. Phase 02's Play signing, version, entitlement and legacy-data conditions remain open.

## Additional checks

- OnePlus CPH2719, Android 16 and 4 KB pages, passed the 13 existing Android regression tests. Backgrounding during an active response stopped inference and preserved the partial response. The transition took 930 ms including the test's ActivityScenario transition. A simulated low-memory callback unloaded the engine and the model reactivated successfully. The streaming frame sample had 17 frames with median 15.4 ms and p95 242.0 ms. The small sample includes the transition and has no matched Phase 03 frame trace.
- The Android 37 x86-64 emulator reported a 16,384-byte page size and passed the checksum-verified real-model fixture. This is a development ABI and page-size test. The ARM64 APK passed 16 KB ZIP alignment, and both ARM64 libraries had 16 KB load-segment alignment. An ARM64 16 KB runtime remains untested.
- The Galaxy A15 was unavailable for this run. GPU acceleration remains disabled. These results qualify the 0.8B artifact for the tested CPU paths. They do not expand the shipping model allowlist.
- A 36-request OnePlus stress run finished in 229.9 seconds with matching response digests within each repeated fixture. The requests used 783.1 process CPU seconds over 225.0 seconds of request time, equivalent to 3.48 busy logical cores on average. Peak sampled PSS was 782,481 KiB and RSS high-water mark was 831,832 KiB. The battery sensor rose from 35.2°C to 36.2°C and Android thermal status moved from 1 to 2. The USB-connected phone remained at 33%, so this does not qualify unplugged battery drain.
- A fresh distribution sandbox started with an empty model directory. It downloaded all 532,517,120 bytes from Hugging Face in about 21 minutes wall time, including two deliberate pauses for the matched benchmark runs. The final file matched the pinned hash and the partial was removed. The final build loaded that artifact and completed three prompts in airplane mode with no active Android network. Hash verification took 880 ms, native load took 560 ms, and the two short prompts reached their first token in 600 ms and 505 ms. Peak sampled PSS was 755,054 KiB.
- The final five-launch OnePlus repeat measured a median 1,693 ms cold and 37 ms for existing-task return. These measurements were taken after the device stress and offline runs. They show no startup improvement over the Phase 03 sample, and the runs did not match thermal conditions.
- The pinned repositories for 2B, 4B and 9B answered range probes. Full artifact acquisition did not complete. The contiguous host files reached 508,838,559, 64,425,984 and 32,763,904 bytes respectively. Retries and separate range requests did not complete the 2B file. Without complete local hashes and device runtime evidence, all three stay disabled in the Model Store.
