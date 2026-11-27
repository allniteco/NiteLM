# Performance baseline

Phase 1 measurements on OnePlus CPH2719, Android 16, ARM64, 4 KB pages.

| Phase 1 metric | Observation |
| --- | --- |
| Debug APK | 18,734,208 bytes |
| Cold activity launch | 1,453 ms, one ADB Activity Manager sample |
| Existing task brought forward | 34 ms ADB wait, one sample. Activity Manager did not classify this as a warm launch. |
| Startup frame capture | 4 frames, 3 marked janky, p50 200 ms, p95 750 ms. Small startup-only sample. |

The Phase 2 benchmark uses monotonic elapsed time, greedy sampling, 2,048 context tokens, 64 output tokens and two requested CPU threads. It outputs prompt and response token counts, time from request to first sampled token, prompt preparation and evaluation duration, generation duration and PSS snapshots. PSS is proportional set size, including a proportional share of shared resident pages. The samples do not measure peak process memory, managed heap, RSS or native allocation peaks.

Run the harness after installing both debug APKs.

```powershell
.\tools\Measure-NativeInference.ps1 -Model $model -Offline
```

## Measured OnePlus CPU baseline

The first native lifecycle run used the pinned Q4_K_M GGUF and two CPU threads. There were nine completed responses and two cancelled requests. Raw timings and outputs are in `PHASE_2_BENCHMARK_RAW.json`.

| Metric | Observation |
| --- | --- |
| Phase 2 cold launch | 1,226 ms, one ADB Activity Manager sample |
| App-private import and runtime validation | 2,191 ms |
| Subsequent model activation | 525 ms, after import and validation warmed the filesystem cache |
| First sampled token | 826–2,532 ms |
| Prompt processing | 24.86–26.95 tokens/s, includes context setup and chat formatting |
| Generation throughput | 10.10–14.11 tokens/s across all completed requests, including one- and two-token answers |
| PSS before / after model activation | 239,725 / 749,041 KiB |
| Maximum sampled post-request PSS | 828,713 KiB |
| PSS after unload | 316,559 KiB |
| Cancellation | 1 and 2 ms from harness cancel calls until stream completion in this run |
| UI sample | 153 frames during typing and generation, 36 janky, p50 15 ms, p95 38 ms |
| UI memory sample after response | 742,186 KiB PSS, 828,240 KiB RSS, 96,096 KiB native heap PSS and 5,124 KiB Dalvik heap PSS |
| Thermal state following UI run | Android status 0, USB powered |

Timing and memory results depend on the device scheduler, filesystem cache and concurrent workloads. The UI frame sample includes IME transitions. Android's native and Dalvik heap PSS figures are category-level resident-memory shares, while allocation and high-water-mark metrics in the subsequent stress fixture use different definitions.

## Thread tuning and stress run

On the same 20-token prompt with 64 generated tokens and greedy sampling:

| CPU threads | Prompt evaluation | First token | Generated tokens/s |
| --- | ---: | ---: | ---: |
| 2 | 772 ms | 843 ms | 14.35 |
| 3 | 573 ms | 627 ms | 14.99 |
| 4 | 435 ms | 481 ms | 18.74 |

This is a single matched-prompt comparison. The new-install default uses up to half the available logical CPUs, capped at four. Existing saved thread settings are retained. Android battery saver caps the runtime at two.

The native fixture completed in 456.622 seconds. It recorded 156 requests, including 100 additional generation cycles, 20 additional multi-turn runs, 20 additional cancellation runs and 10 additional load/unload cycles. The 22 total cancellation observations ranged from 0 to 17 ms at millisecond timer resolution. The stress run recorded Android thermal status 0 at every sampled request.

The highest measured process RSS high-water mark was 1,454,564 KiB. The maximum sampled Android PSS was 1,527,361 KiB. These are independent measurements with different accounting. The maximum sampled managed heap use was 14,066,560 bytes and the maximum native heap allocation snapshot was 622,610,424 bytes. The run finished at 317,038 KiB PSS after unload. Android process PSS can retain allocator pages and memory from test infrastructure after the weights are released.

Raw outputs and settings are in `PHASE_2_STRESS_RAW.json`. No controlled energy-per-request measurement was collected.

The final ARM64 debug APK measured 28,779,227 bytes. The unsigned release APK measured 22,362,026 bytes and the release AAB measured 20,043,529 bytes. The physical phone recorded a 1,068 ms cold activity launch and a 274 ms warm activity launch in the last ADB run.

The 16 KB x86-64 development emulator completed the native fixture in 116.307 seconds with a 6 GiB guest. The import took 5,382 ms, activation took 1,685 ms, and the one-word prompt reached its first token in 1,100 ms. This emulated result is a page-size compatibility check. See `PHASE_2_16K_RAW.json`.
