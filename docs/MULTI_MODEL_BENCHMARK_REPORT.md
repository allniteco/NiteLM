# Multi-model benchmark report

Only the checksum-verified 0.8B model has fresh device results. The runs below use fixed prompts on the connected OnePlus, not equivalent repeated trials for all configurations.

| Metric | OnePlus CPH2719, Android 16 |
| --- | --- |
| Completed / cancelled | 14 / 2 |
| First token, min / median / max | 493 / 999 / 2,145 ms |
| Post-import model load | 521 ms |
| Import plus validation | 2,220 ms |
| PSS after model load | 747,771 KiB |
| Peak sampled request PSS | 830,437 KiB |
| PSS after unload | 311,723 KiB |
| Android thermal status | 0 on all fixture samples |

See [raw observations](PHASE_2_1_ANDROID_RAW.json) for per-prompt timing, 2/3/4-thread checks, current runtime outcomes and cancellation durations. Reproduce with the existing Measure-NativeInference harness. Tests compare candidate models only after immutable checksums, admission and runtime loading are verified. Cool/warm and context/output-length matrices, energy and low-end-device results are outstanding.
