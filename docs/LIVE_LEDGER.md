# NiteLM Live engineering ledger

Persistent record for the Live voice production mission (owner request, 2026-12-09). Branch `live-perf`, one local
commit per verified phase; nothing pushed or merged without the owner. Raw benchmark JSON is kept outside the repo in
`C:\Users\User\NiteLM-assets\` (file named per run below).

## Devices

| Device | Status |
| --- | --- |
| OnePlus CPH2719, 8 cores (4 x 2.2 GHz, 3 x 3.2 GHz, 1 x 3.35 GHz), 7.3 GiB RAM, arm64 (MediaTek) | Available over USB (`HUDMQ875BYXCK7AY`) |
| Samsung Galaxy A15 | **Not available**: no low-end validation possible until one is attached |

## How latency is measured

`LiveVoiceBenchmarkTest#english` (androidTest): Whisper on a question the voice itself spoke, the active model until
its first speakable piece, then the voice's first audio chunk. `speechEndToFirstAudioMs` adds the fixed end-of-turn
silence (500 ms) the Live screen waits for. Not included: microphone capture, VAD frame delay, and speaker output
latency. Round 0 of each run is warm-up and excluded from percentiles. Model: smallest installed (0.8B Q4_K_M).

## Audit findings (phase 1)

Verified by reading code (V), or a hypothesis still to be checked on the device (H).

| # | Finding | Kind | Status |
| --- | --- | --- | --- |
| A1 | A turn ends only after 500 ms of VAD silence; ASR starts after that | V | Open: adaptive or speculative endpointing |
| A2 | ASR is batch Whisper base.en int8 on the whole utterance, after the turn ends; no streaming | V | Open |
| A3 | The Live style instructions (~35 tokens) were inside the latest user message, so they were re-read every turn | V | Fixed (C2) |
| A4 | A stop during token decode wiped the kept memory and prefix checkpoint, so interrupted turns re-read the whole prompt | V | Fixed (C1) |
| A5 | Speech starts at the first sentence end, or a clause end after 20 chars; Pocket TTS takes ~0.9 s for its first chunk of that piece | V (measured) | Open: biggest remaining stage |
| A6 | Capture uses VOICE_COMMUNICATION with AEC/NS effects, playback uses USAGE_ASSISTANT, and the audio mode is never set to IN_COMMUNICATION, so the platform echo canceller may not see the voice as its reference (self-triggered barge-in risk) | H | Open: needs a speaker test |
| A7 | Barge-in path: VAD 32 ms frames, 64 ms speech onset, then track pause+flush, with 20 ms playback slices | V | Open: barge-in-to-silence not measured |
| A8 | The final remainder is spoken from the stored message using offsets taken from the streaming preview; if the two texts differ, speech could repeat or skip | H | Open |
| A9 | Speech threads take at most half the cores (max 4); the model uses 4 threads; contention between them is unmeasured | V | Open |

## Changes

| # | Change | Commit | Evidence |
| --- | --- | --- | --- |
| C0 | 2B/4B allowed in release; 0.8B is the reference | `a6130fd` (main) | Owner imported 2B on device |
| C1 | `inference.cpp`: an aborted decode (stop) keeps past tokens and the checkpoint; the benchmark now stops like the app (`engine.cancel`) | `fc581bd` | Prompt read p50 1.1-2.9 s to 0.4-0.9 s, 79/138 tokens reused |
| C2 | `GenerationRequest.style`: the Live style is part of the system message, read once and reused | `570f245` | Baseline vs after below |
| C3 | Test-only native hooks (token trace, forced batch splits, checkpoint position); PromptReuseTest asserts exact restored state | P1 commit | P1 section |

## Benchmarks (0.8B, English, 20 warm rounds each)

| Stage (ms) | Baseline after C1 p50 / p95 | After C2 p50 / p95 |
| --- | --- | --- |
| ASR (Whisper base.en int8) | 349 / 376 | 368 / 408 |
| Prompt read | 471 / 915 | **200 / 268** |
| Model to first speakable piece | 914 / 1444 | **621 / 699** |
| TTS first chunk (Pocket TTS int8) | 951 / 1105 | 921 / 991 |
| TTS real-time factor | 0.47 / 0.53 | 0.46 / 0.51 |
| **Speech end to first audio** (incl. 500 ms endpoint) | 2741 / 3479 | **2419 / 2635** |

Files: `bench-0.8b-en-baseline.json`, `bench-0.8b-en-style-in-system.json`. Thermal status 0-1, battery 35-36 C,
battery saver off. Earlier 2B run for reference (5 rounds, before C1): first audio excl. endpoint 6.1-8.0 s.

## Targets

| Target | Status |
| --- | --- |
| Speech end to first audio p50 <= 900 ms, p95 <= 1500 ms | **Not met**: 2419 / 2635 ms. The fixed 500 ms endpoint plus ~920 ms TTS first chunk already exceed 900 ms |
| Barge-in to audio stop <= 100 ms | Not measured |
| TTS RTF <= 0.5 | Borderline: p50 0.46, p95 0.51 |
| WER English <= 5%, Bengali <= 10% | Not measured: no test set defined yet |
| No underruns, duplicate speech, self-triggered turns, crashes, deadlocks | Not measured |
| 60-minute session | Not run |

## P1: PromptReuseTest (resolved, C3)

After C2 the test failed on turn 3: "Sheruan" with reused memory, "Sherpa" without (6th word, every run). Evidence from
per-token traces (token id, top logit, lead over the runner-up; test-only hooks `trace`, `splits`, `checkpointTokens`):

| Comparison (4 turns, 0.8B, greedy) | Tokens | Max top-logit difference |
| --- | --- | --- |
| Fresh vs fresh again | identical | 0.0000 |
| Fresh vs reused | turn 3 diverges at token 6, where fresh's lead was 0.239 | up to 0.2208 before divergence |
| Reused vs fresh read **in the reused run's batches** | identical | **0.0000** on every turn |

So restoring memory is exact, and the engine is deterministic for a given batching. Qwen3.5's output depends on how
the prompt is split into batches (up to ~0.2 logits), enough to flip near-ties. The old assertion (same text as a
differently batched run) tested batch invariance, which the engine never had. The new one is stricter on what reuse
must guarantee: bit-identical tokens and logits against the matched-batch run, plus fresh = fresh again. It passes
twice; reused prompt reads 371-453 ms vs 1296-1889 ms fresh on turns 2-4.

Consequence: whether the phone kept the memory (it does not when warm or short on memory) can change a near-tie word.
Option, not done: always split prompt reading at every message start, so answers no longer depend on it.

## Next actions

1. A5: start speech sooner. Measure Pocket TTS first-chunk time against piece length, and test a shorter first piece.
2. A1: speculative endpointing. Run ASR at ~250 ms of silence and discard it if speech resumes.
3. A6/A7: speaker and barge-in tests on the device (self-trigger and stop latency).
4. Define English and Bangla WER test sets (licensed recordings) before any ASR swap.
