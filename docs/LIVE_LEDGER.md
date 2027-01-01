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

`LiveVoiceBenchmarkTest#english` (androidTest): a question the voice itself spoke is fed in real time to the Live
screen's listening (`LiveVoice.hear`, 32 ms frames); stage 1 is speech end to the turn being heard (endpointing hold
and final decode included), then the active model until its first speakable piece, then the voice's first audio
chunk; `speechEndToFirstAudioMs` is their sum. (Until 2026-12-09 stage 1 was Whisper on the whole clip plus a fixed
500 ms.) Not included: microphone capture buffering and speaker output latency. Round 0 of each run is warm-up and excluded from percentiles. Model: smallest installed (0.8B Q4_K_M).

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

## Device benchmark protocol (from 2026-12-09)

All device numbers below that predate this protocol are **invalidated** (several were taken with the phone hot:
CPU up to 89.5 C, thermal status 2) and are being rerun; WER is not expected to move, latency and RTF may. Runner:
strictly serial queue. Before each run: (1) every model folder and test set on the phone matches the PC SHA-256
manifest (no extra .onnx); (2) thermal status 0, battery <= 37 C, CPU <= 60 C, no active cooling device, waiting up to
45 min, else the queue stops. The thermal probe (status, HAL temperatures, cooling devices, CPU frequencies) is logged
before and after each run; each result JSON records the SHA-256 of the model files the process actually loaded and of
the mapped native libraries. Runs heat the phone (CPU ~87 C during a Whisper run); the after-probe shows it.

## P2: streaming ASR (in progress, uncommitted)

**Test sets** (built by a deterministic script: every Nth utterance in sorted order; files outside the repo in
`NiteLM-assets\asr-bench\sets`): `en-clean` 100 utt / 13.3 min (LibriSpeech test-clean, CC BY 4.0); `en-other` 100 /
10.4 min (test-other); `en-noisy10` = en-clean + seeded pink noise at 10 dB SNR; `bn-fleurs` 100 / 23.0 min (FLEURS
bn_in test, CC BY 4.0). Metrics: full-set WER (lower case, punctuation removed; nothing else normalized) is the
headline; WER without digit/Latin references and CER are reported beside it, never instead of it.

**Models** (licences checked on the model cards): NeMo streaming FastConformer transducer en, 80 ms and 480 ms
look-ahead, int8 (CC BY 4.0, attribution); Vosk small streaming zipformer bn (Apache-2.0); Omnilingual ASR 300M CTC v2
int8 (Apache-2.0, offline) queued for Bangla.

`AsrBenchmarkTest` (100 ms chunks for streaming; latency = time after the last sample; thermal recorded):

Invalidated (pre-protocol, warm); kept for reference until the gated reruns land:

| Set | Engine | WER (full) | WER no-digit | CER | Latency p50 / p95 | RTF |
| --- | --- | --- | --- | --- | --- | --- |
| en-clean | NeMo 80 ms | **3.0%** | 3.0% | 1.1% | 81 / 121 ms | 0.31 |
| en-clean | NeMo 480 ms | 4.5% | 4.5% | 2.4% | 55 / 84 ms | 0.12 |
| bn-fleurs | Vosk small streaming | **27.3%** | 23.2% (n=73) | 10.0% | 40 / 118 ms | 0.12 |

Measurement error found and fixed: the first "whisper" rows (en-clean, en-noisy10) went through `LiveVoice`, which
already preferred the installed streaming model, so they were NeMo 480 ms and are discarded. Whisper is now built
directly in the test; its runs are pending.

**Integration** (`LiveVoice.hear`): VAD start (with 320 ms pre-roll) opens an OnlineStream fed frame by frame on the
ASR thread; the turn ends after 200 ms of VAD silence, +480 ms if the words so far end on a continuation word ("and",
"the", "um"...), at most 20 s; Whisper stays as the fallback when no complete streaming model is installed. An
independent code review found 2 important and 3 minor defects (half-installed model broke the fallback; no turn
length cap; release during a stuck decode; pre-mute audio in the next turn; stale partial text); all fixed. Live
end-of-speech-to-transcript latency and turn-cut rate on en-clean: running.

**Bangla blocker**: the best streaming model is at 27% WER (published 20.6% on FLEURS). No sherpa-compatible model
with a published Bangla WER near 10% was found; Omnilingual 300M is the next measurement.

## P2b: microphone reliability (2026-12-12, uncommitted)

**The 30/30 acoustic miss (`mic-mic-en-clean-480.json`, 0 turns, 0 stray) was the test rig, not NeMo.** The PC's only
active render endpoint is the FxSound virtual device (registry `MMDevices\Audio\Render` DeviceState 1); every physical
output (Realtek, HDMI, TMN-1 BT speaker, both Nord Buds) is 4 (not present) or 8 (unplugged), so `winsound` played into
nothing. Evidence: the 2026-12-09 probes at 100 ms resolution show the raw `MIC` source flat at -44 dBFS with no trace of
the 4 s clip (envelope correlation 0.17); a fresh probe on 2026-12-11 (`MIC`, clip 1089-134686-0000 played 2 s in)
stayed at -41..-43 dBFS, `VOICE_COMMUNICATION` peaked at 161/32768. A 3-clip rerun with the new gate
(`mic-rigcheck-3.json`): floor -72.5 dBFS, clips -77..-78 dBFS, all `inaudible`, no WER reported.

**Rig hardening** (`tools/mic_accuracy.py`, moved into the repo): the phone saves its raw capture
(`micTranscripts` writes `live-mic-<label>.pcm`); each clip's capture level is measured against the room floor and a miss
is classed `inaudible` (rig) or `dropped` (pipeline). With no audible clip the run is a rig failure and gets no WER.
`--replay <label> <tag>` feeds a saved capture through the same `LiveVoice.hear` path in real time. `LiveEchoTest` now
asks for the microphone itself (OnePlus refuses `pm grant`).

**Pipeline defects found with the injected set** (`inject30`: the first 30 en-clean clips at file level with 2.5 s
digital-silence gaps, fed through `hear()` in real time on CPH2719; **injected, not acoustic**):

| Run | Change | WER | Missed | Split | Stray | Final decode p50 / p95 / max |
| --- | --- | --- | --- | --- | --- | --- |
| baseline | as found | 15.4% | 0 | 11 | 0 | (not kept) |
| A | 300 ms tail flush, 800 ms pre-roll | 9.3% | 0 | 11 | 0 | |
| C | + continued turns (below) | **5.1%** | **0** | **0** | **0** | 85 / 180 / 196 ms |
| D | + re-decode the whole continued turn | 25.4% | 2 | 0 | 0 | 95 / 3910 / 8516 ms (rejected) |
| E | (= C), CPU 85 C at start | 5.2% | 0 | 0 | 0 | 99 / 284 / 793 ms |
| F | + continued turn decodes on in its still-open stream; merge race fixes | **2.7%** | **0** | **0** | **0** | 94 / 185 / 217 ms |

Baseline JSON was overwritten by run A (the replay label had no tag; fixed); its figures are from the session output.
Files: `NiteLM-assets\bench\mic-inject30-replay-{A,B,C,D,E}.json` and `.log` (B is invalid: the test let an interrupted
answer "finish", which the app never does).

1. **Final words cut** (V): the live path called `inputFinished()` with no trailing silence; the 480 ms model decodes in
   650 ms windows (`window_size` 65, `chunk_shift` 56 in the encoder metadata), so the last words never decoded. Fixed:
   700 ms of silence before `inputFinished()`. `AsrBenchmarkTest` padded only 300 ms and also cut words ("land of [oz]",
   "no land [in sight]"), so the P2 NeMo WERs above are understated as accuracy; its `TAIL` is now 700 ms (rerun pending).
2. **First words lost** (V): mostly splits, not VAD onset: "well [~500 ms pause] if I don't know..." made "well" its own
   turn, which decoded to "" and was dropped. Pre-roll 320 to 800 ms for soft onsets.
3. **Unintended splits** (V): a turn ends after 200 ms of VAD silence. Silero on the PC (same model, threshold 0.5)
   predicts splits in 12/30 clips at 200 ms, 4/30 at 500 ms, 2/30 even at 800 ms: no fixed hold fixes it at a usable
   latency. Fixed by **continued turns**: the 200 ms endpoint stays, but speech that resumes before any audio of the
   answer has played stops that answer and is delivered as one turn (`LiveVoice(onContinued)`); the Live screen sends it
   with `sendLive(replacesLast = true)`, which drops the fragment and its unheard partial answer. Speech after the answer
   has started playing is still a barge-in. The test models the app's first audio as 1.5 s after a turn (measured p50
   is 2.4 s), so continuations are under-counted, not over-counted.

**Offline WER reconciled** (`asr-bench-en-clean-nemo-480ms-tail700.json`, 2026-12-12, same 100 clips and the same
model SHA-256 as the 4.5% run, 4 threads, thermal status 0 at start, 1 at end): **2.84%** (60/2111 words), p50/p95 flush
latency 72 / 146 ms, RTF 0.12, 0 cut. The earlier 4.55% (96/2111) had the last word wrong or missing in 37/100 clips
(300 ms tail); now 6/100. The P2 NeMo rows above are superseded for accuracy; 80 ms and other sets not rerun.

**Merge-joint loss, quantified** (run E against the 700 ms-tail offline decode of the same 30 clips, word alignment):
live 5.25% vs offline 2.37%; of the live-only errors, **15 words (2.54% of 591) are deletions**, nearly all the first
word after a pause ("and", "the", "like", "august", "oh"), plus 5 other errors. Open defect: a fresh stream after the pause
misses it (re-decoding the whole turn fixed it but backed the recognizer up by seconds, run D).

**Merge-joint loss fixed (run F, 2026-12-12, thermal status 0, CPU 54 C before / 65 C after):** cause: every continued
turn opened a fresh recognizer stream (the fragment's was closed with `inputFinished()`), and the cache-aware encoder
starting from an empty cache drops short words in its first chunk; the pre-roll audio was there, the left context was
not. Now a turn ends by flushing with the 700 ms of silence but without `inputFinished()`, and the stream stays open while
the turn may still continue; a continued turn decodes on in it, and its text (greedy transducer output only grows) is the
whole turn: no re-decoding, no text joining. Any other turn starts a fresh stream as before. Same 30 clips:
live-only deletions **15 -> 2 words (2.54% -> 0.34%)**, live WER 2.71% vs 2.37% offline, 0 duplicated n-grams in E and F,
30 turns each; final decode p50/p95 94/185 ms vs 99/284 ms (E). The 2 left: "oh" said alone before a ~600 ms pause (NeMo
emits nothing for it; that fragment is dropped as empty) and "a" mid-stream. Files: `joint-E.txt`, `joint-F.txt`,
`joint.py` in `NiteLM-assets\bench`. Rejected alternatives: re-decoding the whole turn (run D: seconds of backlog);
overlapping previous audio into a fresh stream (needs text de-duplication at the seam, a duplicate risk).

**Merge audit** (2026-12-12): KV state cannot go stale: `reuse_memory` keeps only the token prefix the new prompt shares
(`shared_prefix`), so the merged prompt re-reads from the fragment on (exactness: `PromptReuseTest`). The interrupted
partial answer is persisted in `runGeneration`'s `finally` before `generating = false`, and the Live screen only sends
after that. Two defects found and fixed: (1) the replace dropped the last user message unconditionally, so a fragment
whose send had failed would have deleted an earlier genuine turn; now `Conversation.continueTurn` replaces only the
message the merged text starts with, a turn still waiting for the model is updated in place, and a failed merged send
restores the fragment (`DomainTest.continuedTurnReplacesOnlyItsFragment`: no duplicate, earlier turn kept, noise re-ask
stays one message); (2) the continue decision on the recognizer thread was not atomic with the answer's first audio, so
~20 ms of it could play before being stopped; both now take `lock`. Run E predates these two fixes (they change no
transcript); not re-measured on the device.

**Acoustic status: not run.** 2026-12-12: the newly connected output is the OnePlus Nord Buds 2r (earbuds); a raw `MIC`
probe during a 10 s clip read -39..-46 dBFS (room level), and an owner `smoke5` attempt at 00:37 captured 99 s with nothing
audible (mostly digital zero, one -36 dBFS spike) and 0 turns (`mic-smoke5-owner.pcm`). Needs a loudspeaker as the
Windows output.

**Owner-spoken acoustic runs on `9408f85` (2026-12-12; no loudspeaker, so a person reads known prompts to the phone,
`mic_accuracy.py --spoken`; NOT loudspeaker playback, not comparable to the injected runs).** CPH2719, uicheck build, airplane
mode + Wi-Fi off verified ("no active network") and restored after each run (this phone keeps Wi-Fi up in airplane mode;
the first offline attempt aborted on that and the switch now covers Wi-Fi). Thermal status 0 before every run (die 43-60 C).

| Run | Prompts | Captured | Missed (inaudible/dropped) | Split | Stray | WER | Verdict |
|---|---|---|---|---|---|---|---|
| spoken-smoke5 | p01-05 | speech at -43..-58 dBFS, Silero <=0.64 s per sentence | 5 (2/3) | 0 | 0 | 100% | capture fail: speech far too quiet |
| capture A/B | 1 sentence x 4 sources | all loud (voice -12, comm -10, recognition -16, mic -15 dBFS peak) | - | - | - | - | **void**: the clips decode to other speech, not the sentence (`asr-bench-owner-nemo-480.json`, ab-*), so they say nothing about the owner's voice |
| spoken-smoke5b | p01-05 | continuous loud speech 78 of 105 s, no WAIT gaps | - | - | - | unscored | invalid: background speech; phone dropped off USB before transcripts were pulled |
| **spoken-smoke5c** | p01-05 | 5/5 audible (-20..-24 dBFS) | **0** | **0** | 2 | **8.3%** (3/36) | **pass**: "said a timer", "can he explain how rainbow"; the 2 strays were real sound 30 s after the last prompt (-11 dBFS), not silence |
| **spoken30b** | same 30 | 30/30 audible | **2** (0/2, VAD) | **0** | 0 | **18.0%** | **fail**: 2 one-word misses, first-word errors in 8 turns |
| spoken30 | 30 mixed (8 with a mid-sentence pause, 7 one/two-word, 5 long) | 20 audible | 15 (10/5) | 3 | 1 | 111% | **invalid run** (owner confirmed after listening to the clips: other voices, not the prompts); speech in the windows (37 s by Silero) produced unrelated transcripts. Not a pass and not a recognition result; to be repeated |

spoken30 stays in the record as an invalid run: the owner reviewed `spoken30-p03.wav`, `-p09.wav`, `-p25.wav` and they
hold other voices, not the prompts.

**spoken30b (2026-12-12 17:11-17:17, quiet room, owner reading; offline verified and restored; thermal status 0, die 43 C
before / 63 C after; battery 13%):** 30/30 audible (-17..-32 dBFS), **missed 2** ("Wait", "Sure": captured at -29/-27 dBFS
but Silero scores them speech for only 32/64 ms, under the 64 ms onset, so no turn started: a VAD miss on short
one-syllable words, not capture), **split 0, stray 0, duplicates 0**, 9 continued turns (8 prompts with a mid-sentence pause
+ 1), **joint deletions 0** across the 8 pauses (word after the pause: 6 right, "octopuses"->"octopus", "fourteen"->"fort"),
**WER 18.0%** (44/245 words, misses included). Final decode p50/p95/max **66/138/224 ms** (n=37). Errors concentrate at turn
starts: 8 of 28 recognised turns have a wrong first word ("our core is the moon", "and he explained", "vastly good
morning", "otty stup times"); turn middles and long sentences are near-clean (p29 26/26, p25 1 error in 21). Not a pass:
2 misses and the onset errors are open defects.

**Diagnosis (same day):** the spoken30b prompt windows (1 s lead, 0.5 s tail) decoded offline on the phone in one stream
(`AsrBenchmarkTest`, set `owner`, `NiteLM-assets\bench\set-owner`) give **42 errors vs 44 live** on the same 245 words, with
the same first-word errors ("our call is the moon", "ottier did", "fast good morning"). So the turn-start errors are in the
audio and the model (accent or capture processing, not separated yet), not in Live's turn handling; no pipeline fix is
claimed for them. "Sure" decodes right and "Wait" as "point" offline: those two misses are the VAD's. Silero on this
recording: both one-word prompts start a turn at threshold .2-.3, none at .4-.5; nothing outside the prompts exceeded .19.

**Short-word onset, attempt (uncommitted, 2026-12-12):** a second Silero at .3 may start a turn while nothing is answered
(interruption keeps .5). Replay G had a bug (a turn it started ended a frame later on the .5 VAD's silence: 29 empty
turns, first words lost, decode p95 1.2 s). Replay H, fixed (spoken30b replayed through `hear()`, same build otherwise):
missed 2 -> **1** ("Sure" now heard, "Wait" still not), errors 44 -> **40**, but **1 new false turn**: "cannot" from a
non-speech knock (-19 dBFS, Silero .10 on the PC) 7 s after p29. Trade-off not accepted yet; H latency not recorded (log
rolled over). Evidence: `mic-spoken30b-replay-{G,H}.json`, `-G.log`. Rejected (owner: the sound after p29 is not a voice;
a pitch check could not separate it, it was more periodic than "wait").

**Short-word onset, adopted (2026-12-13):** keep Silero at .5 but, while nothing is answered, let a single 32 ms frame of
speech start a turn (a second VAD with `minSpeechDuration` under one frame); interruption keeps two frames. On the PC this
catches "wait" (1 frame over .5) and "sure" (2) and leaves the non-speech sound (max .10) alone. Phone replays, run at once
on the owner's instruction (no cool-down; CPU 60-70 C; the phone was also busy: systemui ~100% CPU, 290 MB RAM free,
3.2 GB swap, ChatGPT running):

| Replay | Missed | Split | Stray | WER | Joint deletions | Continued | Final decode p50/p95/max |
|---|---|---|---|---|---|---|---|
| spoken30b I (owner audio; live run on `9408f85`: 2 missed, 44 errors) | **0** | 0 | 0 | 18.4% (45/245) | - | 2 (was 9) | 120 / 652 / 1112 ms |
| inject30 J (vs F) | 0 | 0 | 0 | **2.71%** (= F) | **0** (F: 2) | 14 | 122 / 781 / 1790 ms (F: 94/185/217) |

Mid-sentence pauses now mostly stay inside one turn (fewer continued turns, same text, 0 splits). Latency is **not
attributed**: the slow decodes come in bursts while the phone was loaded and hot, and the change itself adds one Silero call
per frame on the microphone thread, not on the recognizer's. Needs a like-for-like A/B on an idle phone before any latency
claim; acoustic validation (owner-spoken 30 on this build) still owed. Evidence: `mic-spoken30b-replay-I.{json,log}`,
`mic-inject30-replay-J.{json,log}`.

**Latency A/B (2026-12-13, inject30, alternating builds on the same loaded phone: 78-86 C, thermal status 0-1, load
average 22-31, launcher on screen):** `9408f85` vs `a5719f1`, two runs each, all four WER 2.71%, 0 missed/split/stray.
Pooled final decode p50/p95/max: **old 126/392/4740 ms (n=104), fix 123/361/647 ms (n=86)**; per run old 132/424/4740 and
122/339/853, fix 94/256/361 and 141/404/647. The fix adds no measurable latency; run J's slow bursts and the gap to F
(94/185/217, cooler and less loaded) are the phone's load and heat. Evidence: `mic-inject30-replay-AB{1,2}-{base,fix}.{json,log}`,
`apk-9408f85.apk`, `apk-a5719f1.apk`.

**Acoustic validation on `a5719f1` (spoken30c, 2026-12-13 01:08, owner reading the 30 prompts in a quiet room; airplane
mode + Wi-Fi off verified and restored; thermal status 0, CPU 83 C before / 53 C after, phone loaded, load average ~16):**
30/30 audible (-22..-33 dBFS), **missed 0, split 0, stray 0, merge duplicates 0**, 6 continued turns, **joint deletions 0**
across the 8 pauses, **WER 14.3%** (35/245; spoken30b on `9408f85`: 18.0% with 2 missed). Final decode p50/p95/max
**64/149/169 ms** (n=36). Turn-taking passes. Recognition does not reach ChatGPT-class: first-word errors remain ("sir
diamond for ten minutes", "ottier did"), one repeated word inside a single turn ("how far is is the moon"; not a merge,
the turn was one stream; speaker or recognizer not separated), and the final consonant of two one-word turns is lost
("sto", "wa"; spoken30b had "stop" right). Evidence: `mic-spoken30c{.json,-raw.json,.pcm,.log}`.

**ASR diagnosis and model comparison (2026-12-13; owner audio decoded per clip on the phone with `AsrBenchmarkTest`;
no TTS work).**

*Capture.* Live's capture (`VOICE_COMMUNICATION` + `AcousticEchoCanceler` + the `NoiseSuppressor` Live enables itself)
gates quiet sound to exact digital zero: in spoken30c, 13-46% of samples inside speech spans are exactly 0; onsets jump
from 0 to full level ("What year": 0, 5, 3, 3486 per 10 ms peak), final releases fade into zeros ("Stop" -> "sto").
Dual capture (`micProbe -e dual unprocessed`, two recorders at once, 12 diagnostic sentences, `diag-*.wav`): processed
81% exact zeros vs unprocessed 2%. The first dual attempt captured no speech and is kept aside (`void-diag1`).

*Models* (sherpa-onnx 2.0.3, all int8; licences: NeMo FastConformer CC-BY-4.0, Moonshine code and English weights MIT,
LICENSE file read). WER on owner audio:

| Set (words) | NeMo 480 ms (Live) | NeMo 80 ms | Whisper base.en | Moonshine base v2 |
|---|---|---|---|---|
| spoken30b clips, 1 s lead (245) | 17.1% | 15.5% | **14.3%** | 71.0% |
| spoken30c clips, 1 s lead (245) | **13.5%** | 14.7% | 28.6% | 55.1% |
| spoken30b, speech-trimmed | 20.4% | 15.5% | **13.5%** | 24.9% |
| spoken30c, speech-trimmed | 16.3% | 22.4% | **14.7%** | 18.4% |
| diag processed, cut at shared silences (51) | 17.6% | 23.5% | **11.8%** | 64.7% |
| diag unprocessed, same cuts (51) | 19.6% | 13.7% | **9.8%** | 90.2% |
| decode latency p50 (per clip) | 53-103 ms | 159-249 ms | 451-533 ms | 118-187 ms |

Moonshine returns nothing when a clip has long silence around the speech (padded "Yes" and "Tell me a fun fact about
octopuses" -> empty; trimmed -> both exact); in Live it would get VAD-trimmed turns. My energy trimming is crude and also
cut speech (NeMo got worse trimmed), so the trimmed rows understate every model. **No candidate is near 5% on this
speaker**; Whisper base.en is the most consistent (9.8-14.7%) but ~0.5 s per turn and not streaming. Unprocessed capture
helped NeMo 80 and Whisper on the same speech and not NeMo 480: suggestive, 51 words, not conclusive. Next: a larger
held-out owner set captured dual, and stronger models (Parakeet TDT 0.6B, Whisper small.en, Moonshine streaming medium),
each needing a download. Evidence: `asr-bench-{owner,owner30c,towner,towner30c,diag*,tdiag*}-*.json`, `set-*`,
`capture_dual.py`.

**dev40 (2026-12-13): 40 new conversational sentences (257 words), owner reading, processed + unprocessed captured at
the same moment (`dev40-*.wav`, `capture_dual.py`), cut at the same 40 Silero segments (+-300 ms) and decoded per segment
on the phone; scored as one joined transcript with spelling-only normalization identical for every engine
(`dev40_score.py`). Development set: model and capture are chosen on it; validation needs a fresh held-out set.**

| Engine (licence) | Processed (Live) | Unprocessed | Decode p50 / p95 | Peak PSS |
|---|---|---|---|---|
| NeMo FastConformer 480 ms streaming (CC-BY-4.0, Live) | 22.2% | 23.0% | 72 / 161 ms | - |
| NeMo 80 ms streaming | 21.0% | 21.4% | 207 / 297 ms | - |
| Whisper base.en (MIT) | 17.9% | 16.0% | 364 / 546 ms | - |
| Moonshine base v2 (MIT) | 23.7% | 20.2% | 116 / 172 ms | - |
| **Parakeet TDT 0.6B v2 int8, offline (CC-BY-4.0)** | **8.2%** | **8.2%** | 286 / 501 ms (227 / 427) | ~880 MB |
| Parakeet unified 0.6B int8 "560ms" (NVIDIA Open Model License) | 8.2% | 7.4% | 1315 / 3134 ms | ~920 MB |
| Whisper small.en int8 (MIT) | not measured: the phone disconnected mid-run | | | ~925 MB |

Parakeet TDT 0.6B cuts the error on the owner's speech to about a third of Live's current model; the remaining errors are
mostly real ("ephemeral" -> "a female", "draining" -> "training", "No" -> "Know") plus spelling ("summarise"). It is
offline (decodes the turn after it ends; ~230-290 ms on this phone, under the 900 ms response budget's ASR share but
3-4x the streaming model's flush) and needs ~650 MB of model files and ~880 MB PSS while decoding: storage, RAM and
low-end fallback must be decided before adoption. The unified "560ms" package is buffered, not cache-aware, and sherpa-onnx
documents its ONNX build as non-streaming; at 1.3-1.7 s per turn it is rejected. Capture: processed vs unprocessed is
within noise for Parakeet (8.2 / 8.2), so the noise suppressor's gating matters less to the strong model. ASR paused here
on the owner's instruction (UI milestone first); next: Whisper small.en on dev40, RAM of the current Live pipeline for
comparison, then a Parakeet integration (VAD turn -> offline decode, streaming NeMo kept for partials or as the low-end
fallback) and held-out acoustic validation. Evidence: `asr-bench-dev40-*-*.json`, `rss-*.txt`.

**Parakeet whole-turn decoding in Live (2026-12-13, emulator, x86_64 Android emulator, 4 GB; not a phone figure).**
Whisper small.en on dev40 (emulator): 11.3% processed / 9.7% unprocessed at decode p50 ~730 ms; Parakeet TDT on the same
clips 7.8% / 8.6% (phone: 8.2 / 8.2), p50 ~150 ms. Whisper small.en is rejected (less accurate, ~5x slower).
`LiveVoice` now loads an optional whole-turn model from `voice/asr-en-final` (Parakeet TDT 0.6B v2 int8, `nemo_transducer`)
when the streaming model is in place and over 1.5 GB is available: the streaming NeMo model still runs on every frame and
decides the end of the turn (turn-taking unchanged); at the end, the turn's audio (pre-roll included; a continued turn's
audio since its stream opened) is transcribed by Parakeet instead of reading the stream. Not installed by the app: no
model delivery or manifest change. Replay of the whole dev40 processed capture (324 s, real time, `micTranscripts -e
replay dev40`), streaming only vs with Parakeet:

| | Turns | Missed | Split | Stray | Joint WER | ASR after end of turn p50 / p95 |
|---|---|---|---|---|---|---|
| NeMo 480 ms only (current Live) | 39 | 1 | 0 | 0 | 21.0% (54/257) | ~30 / 65 ms |
| + Parakeet whole turn | 39 | 1 | 0 | 0 | **6.2% (16/257)** | 224 / 315 ms |

Turn assignment was checked by hand: all 39 turns are one sentence each in order (sentence 11 "Hmm let me think about it"
came as a turn and its continuation, joined by Live). The missed turn is sentence 5, "Okay": it is in the capture
(~-39 dBFS, about 10 dB under the rest; both Parakeet and Whisper small.en read the 1.8 s slice as "Okay.") but Silero
gives it at most 0.17 (threshold .5), and lifting the gain 6-18 dB before Silero does not change that (0.05-0.18). An
open endpointing defect of Silero on a soft short word, not of recognition; not fixed. Remaining Parakeet errors:
"could you" -> "could we", "No" -> "Know", "draining" -> "training", "a joke about computers" -> "a joke about
Competer", "a flat tire" -> "the flat of tire", "reminder for my dentist appointment" -> "reminder from a dentist
apartment", "how do you" -> "how do we", "What's a good" -> "What's good", a stutter ("my n neighbour"), an added "after".
Emulator latency is x86, not the phone's: Parakeet adds ~200 ms to the end of each turn here (phone per-clip decode was
230-290 ms p50); the phone figure, RAM and the response-time budget need measuring there. The 6.2% is a development-set
figure (the set the model was chosen on). Held-out set for the acoustic validation: `tools/mic_heldout_en.tsv` (40 new
sentences, 238 words, none from dev40 or mic_prompts_en), run with `mic_accuracy.py --spoken tools/mic_heldout_en.tsv
<label> 40 --offline` after copying Parakeet to `files/voice/asr-en-final`. `mic_accuracy.py` now normalizes spelling only
(digits, contractions, British spellings), identically for reference and recognizer. Evidence: `bench/emu/`,
`replay_score.py`, `dev40-segments.json`, `set-okay/`. Evidence: `mic-spoken30b{.json,-raw.json,.pcm,.log}`. No joint-deletion, duplicate or latency figures are claimed from owner-spoken
runs yet. Raw evidence: `mic-spoken-smoke5*.{json,pcm}`, `mic-spoken30*.{json,pcm}`, `capture-ab-*.wav`, `capture_ab.py`.

**Thermal note:** the 85 C reading at the start of run E was the HAL `CPU` sensor (type 0; GPU/NPU/TPU/SOC report the
same die value), raised by background media scanning and Spotify, not by the test; thermal status stayed 0 and no cooling
device was active. Run E's latency may be inflated; its accuracy is not assumed unaffected. Before the tail700 run the die
had cooled to 42 C.

**Limitations (open):** merge-joint deletions (above); once first audio gets faster (target 900 ms), pauses longer than
that become barge-ins again. Not yet measured: acoustic 5/5 and 30/30, real-voice accuracy through `VOICE_COMMUNICATION`
(its processing outputs exact digital zeros below a gate: 81% of the 12-09 probe), offline with the network off.

## P3: voice first audio (in progress)

Pocket TTS int8, 2 threads, median of 5 (`TtsBenchmarkTest`); invalidated (pre-protocol), rerun queued:

| Piece | First audio | RTF | Note |
| --- | --- | --- | --- |
| 5 chars | 453 ms | 0.78 | |
| 29 chars | 1001 ms | 0.63 | |
| 68 chars | 2096 ms | 0.62 | |
| 119 chars | 3044 ms | 0.61 | |

Cause (sherpa-onnx 2.0.3 source, `offline-tts-pocket-impl.h`): every latent frame of a piece is generated before any
audio is decoded, so first audio = the whole piece. Flow steps 5 to 1 change it by ~10% only. Supertonic 3 int8
(model OpenRAIL-M): slower (1.1 s for 5 chars, 6.7 s for 119; not streaming); rejected for now.

Patch (`tools/sherpa-onnx/pocket-stream.patch`, build `tools/sherpa-onnx/build-patched.ps1`): decode audio every few
frames while generating (first chunk 2 frames, then 15). Verified so far: builds against ONNX Runtime 1.28.2 that is
byte-identical to the AAR's; 139/139 JNI exports and the same 6 dependencies as stock; all LOAD segments 16 KB aligned.
Reproducibility: the build folder path was embedded (fixed with `-ffile-prefix-map`); then two builds differed only in the GNU build ID, because ThinLTO names promoted local symbols `.llvm.<hash of source path>` in `.symtab` and the build ID hashes the whole unstripped file. The code was identical (same SHA-256 with the build ID removed). Fixed by stripping at link (`-Wl,-s`). **Verified**: two clean builds in different folders give the same library
(arm64 `106438E2...FAADD`) and AAR (`b5396e6f...7ced`); still 139/139 JNI exports, same 6 dependencies, 16 KB LOAD
alignment. Native builds run at most 4 jobs, one at a time (`-Jobs`; 8 jobs ran the PC out of memory). Not yet
accepted: needs seeded sample-level comparison with stock, chunk-boundary continuity, stop latency, memory loop, and a
blind human listening test (`make_listening_test`), and no regression in any of them.

## Phase 1A: session lifecycle and microphone privacy (2026-12-24/25, uncommitted, awaiting Codex review)

Evidence, APKs, scripts and hashes: `C:\Users\User\NiteLM-assets\phase1a\` (start with `README.md`). Device: OnePlus
CPH2719, Android 16, isolated package `com.allniteco.nitelm.phase1a`, Qwen3.5 0.8B Q4_K_M. The recorder and speaker are
real; the questions are injected over the microphone's frames, so no timing here is microphone-to-speaker.

Rules the code now keeps (`LiveVoice.kt`, `LivePlatform.kt`): each thread releases what only it uses, as its last task,
with no time limit; one session's models at a time in the process (`SessionGate`), so **every `LiveVoice` must be
stopped** or the next one waits; `Ended` is final and only a new session listens again; no callback after `stop()`.

| Check | Old code (40b433b) | Phase 1A |
| --- | --- | --- |
| Lifecycle tests on the PC (real threads, fake models) | first 17 all fail, voice freed while speaking | 20/20, 500 random schedules; all 91 unit tests pass |
| Another app takes the audio (phone) | still recording 5 s later | 6/6, recorder off in 112-141 ms, never back by itself |
| Android silences the microphone (phone, privacy switch) | not run | session ends, recorder stopped 119 ms after Android marked it silenced (n = 1) |
| Leaving the app (phone) | off in 1.0 s | off in 0.9-1.1 s |
| Live opened and left 120 times in 10 ways (phone) | not run | 120/120, recorder off <= 156 ms, all released <= 1.9 s, main thread held <= 1.7 ms |
| Live screen, 30 trips in 6 ways (phone) | not run | 30/30 |
| 30 min conversation (phone) | not run | 157 turns, 52 talked over, 0 errors, no steady memory growth (see below) |

The phone results are from the final build (`silenced-app.apk`, 2026-12-25). "Leaving the app" is from the build before the
silenced-microphone fix; the screen test, which includes leaving, passed again on the final one.

The 30 min session in numbers (thermal status 0, battery 31.6 to 34.1 C, on USB): speech heard to first token P50 2,029 /
P95 2,702 ms; first audio P50 3,835 / P95 5,252 ms; barge-in P50 206 / P95 307 ms; 106 playback underruns; about 2.5 cores
busy. **All far from the targets**; underruns were not compared with the old code over a long run. The build before the fix:
137 turns, first audio P50 4,564 / P95 7,007 ms, at 33.5 to 35.4 C (thermal status 0 to 1), so not a like-for-like speedup.

- Network: blocked at the start (checked from inside the app) and again from 15:06:09 to the end. A USB drop at 15:05 made the
  script lift the block for up to a minute, so this run is not offline throughout; the 30 min run on the earlier build was.
- Memory: native in use 2,550 MB, then 1,979 MB once the app freed its own idle chat model, then 2,550 MB again after the app
  left the screen for 28 s and reloaded it on return (15:17:48). The test holds a second copy; the app alone has one.
- A first attempt ended after 83 turns when another app took the audio; it does not count.

Disproved: the old code does release the microphone when the app goes to the background.
**Defect (P1), found by hand, fixed:** Live opened during an internet call was granted the audio and stayed open for 24 s,
until closed, with a recorder Android marked `silenced` throughout (`device/manual.log`, `manual.audio.txt`). Nothing was
heard, but Live did not say so. Now the session ends with `MIC_SILENCED` when Android reports the recorder silenced
(`isClientSilenced`, Android 10 and newer). The new lifecycle test failed before the fix; on the phone it passes with the
microphone switched off by the privacy switch (`device/fix-silenced.*`). Repeated by hand during a real
internet call (`device/fix-call.*`): Live was opened twice and ended itself both times, the recorder stopped 27 and 39 ms after
Android marked it silenced. What the screen said was not recorded.

Not verified on the phone: Live started during a carrier phone call (audio refused from the start), access withdrawn while
listening (OnePlus refuses `appops`/`pm grant` to ADB; the owner skipped the check by hand; PC tests cover the session ending, not Android reporting it), and anything acoustic. Fails before and after alike:
`NavigationTest` `floatingDestinationsRetainTheDraftAndHomeBackStack`, `setupOpensModelStore`,
`opensSettingsAndAppearance`, `opensModeSelector`.

## Live screen redesign (2026-12-25)

Voice companions and the language switch are gone; Live is English only. The stage is one bank of smoke that follows the
voice's level and pitch, in the colour chosen in Settings. On the CPH2719: GPU 6 ms per frame (P99 7 ms), frame P50 13 ms
at a 60 fps cap, 228 frames, microphone muted. `screenLifecycle` 6/6, now with pause and resume in place of the language
switch, and a check that the chat behind Live cannot be reached. Pitch response was checked with injected levels only.
Not checked: large text, animations turned off, phones older than Android 13 (their version was only drawn on this phone).

Smoke movement, same day: modelled on frames captured from ChatGPT voice on the CPH2719 (the bank heaves and tilts at random,
no net drift, brightness 0.77 at rest and 0.78 speaking). Ours now sloshes the same way and follows pitch through a loose
spring. Mean screen brightness, injected levels: listening 105.7, loud speech 108.7 of 765 (first attempt failed the check at
97.8 and 134.2). GPU P50 7 / P99 8 ms, frame P50 17 / P99 23 ms, before the brightness fix. `screenLifecycle` 6/6.

## Glass orb and edge light (2026-12-26)

The smoke now lives inside a ball of glass, and light runs round the edge of the screen from the bottom when Live opens, then
stays as a soft rim that follows the voice. On the CPH2719 (Android 16, 31 °C, charging, microphone muted): GPU P50 4 / P99 6 ms,
frame P50 11 / P99 16 ms, 0 janky of 1,089 frames. Mean screen brightness, injected levels: listening 95.0, loud speech 114.3 of 765
(limit 1.3 times). `screenLifecycle` passed. `NavigationTest` 8 of 12: the four failures are the ones listed above.
`RunSmoke` uses the infinite-animation clock, so a page showing the colour preview counts as idle in tests.
Large text was checked on an emulator only, on the screen without voice models. Not checked: a real spoken conversation with the
new look, animations turned off, phones older than Android 13 (their version was only drawn on this phone).

## Matte orb and monochrome faces (2026-12-26)

The owner rejected the glass. The orb is now a matte pebble: one hue, a soft edge, no highlight or reflection, an outline that
moves by slow harmonics and follows level and pitch. The bot's faces are black and white only. Checked on an Android 15 emulator
with injected levels: `LiveStageShots` 3/3, mean brightness 71.3 listening and 87.5 speaking of 765 (limit 1.3 times).
Not checked: any phone (it was unplugged), frame times, a spoken conversation, animations turned off, real phones older than Android 13.

`NavigationTest` 12/12 on the emulator, one of them skipped because a model was installed. Three of the four old failures expected
screens that earlier commits had replaced on purpose (System theme, the model picker, no dock in Settings) and now test today's
screens; the fourth needs a phone without a model and says so.

Answers from files (Qwen3.5-0.8B, one Wikipedia article, three questions, three seeds each, read by eye): Qwen's own sampling
(temperature 1, presence penalty 2) gave invented or garbled facts in about half of 9 answers; temperature 0.3 without the penalty
gave none in 9. The calmer values are now used when a chat has files, thinking is off and the person has not chosen their own.

In-app download, start to finish (emulator, SmolLM2 135M from Hugging Face): paused, force-closed, resumed, finished in the
background; 105,454,144 bytes, SHA-256 equal to the pinned `ed5fa30c…`. With the network off it loaded and answered one question
in 5.9 s. The emulator process itself quit once (exit 5, no app crash logged) during the first try; one repeat was fine, cause
unknown. The answer it cut off was kept and marked incomplete.

## 1.1.0 on a phone (2026-12-26)

CPH2719, Android 16, the debug copy `com.allniteco.nitelm.phase1a` 1.1.0 (5), APK SHA-256 `e8875361…`, on USB power, battery 28.9 to
30.4 °C, thermal status 0. Raw results: `NiteLM-assets/release-1.1.0/phone-check/`.

Live by hand: listening within 5 s of the tap; Mute and End work; Android reports the microphone in use while Live is open and off
after End. Nobody spoke to it: the PC has no loudspeaker.

`LiveSessionDeviceTest#sustainedConversation -e minutes 1 -e model bd258782` (Qwen3.5-0.8B; questions **injected**, not acoustic):
passed, 6 turns, all understood (one word differed, "were" heard as "are"). First audio after the end of speech P50 3,390 ms, slowest
6,209 ms; talked over twice, stopped in 203 and 216 ms; 4 underruns. The first 6 turns of `fix-sustained` (2026-12-25): P50 3,985 ms,
4 underruns. Six turns are too few for a P95. `-e model` is new: without it the test takes the smallest model, now SmolLM2 135M.

Chat (Qwen3.5-0.8B, default sampling): "What is the capital of Japan?" was right in 2.6 s, loading included. The follow-up "Name one
famous food from that country and describe it in two sentences." was answered five times. All five knew the country was Japan.
One began with a false line made from NiteLM's own instructions ("… run by Mehedi Hasan and AllNite Co. founder of
Qwen3.5-0.8B …"), and four stated wrong or invented facts. Both are dealt with in the next section.

Model Store: a live Hugging Face search and one model's page with its versions and sizes. No download was tried on the phone.
Afterwards: no crash, the 26 older chats untouched, models and voice files unchanged.

## NiteLM's own details and invented facts in answers (2026-12-26)

Two causes, shown separately by changing one at a time. The system message told the model about the founder, the company and
the model in every chat, and small models repeat what it says. The sampling Qwen advises (temperature 1, presence penalty 2)
pushes hard towards new words, and small models then make things up.

Changed: the system message only names the assistant; the facts come along with a question about NiteLM (`identityFacts`); Qwen3.5
answers at temperature .3 with presence penalty 1 unless Think is on or the person chose other values; "I am Qwen, a model by
Alibaba" is shown as "I am NiteLM, running on Qwen, …" and no longer as "I am NiteLM, a model by Alibaba" (`asNiteLM`).

The emulator found what the PC questions had missed: to "Hi", "What can you do?" or "What should I call you?" the model, told only its
name, sometimes said "I am NiteLM, a large language model developed by Alibaba Cloud" (3 of 72 greetings). Naming the company in the
system message stopped that but brought it back into 5 of 24 answers about today's news and weather, and only 15 of 24 then admitted
not knowing. So the system message stays as it is and the same display rule covers it: "I am NiteLM, running on a large language model …".
Words are only put in where Live cannot have spoken yet; before, a late correction could make it repeat words.

Measured on the **PC, not on a phone** (Ryzen 7 7700, llama.cpp as pinned, the app's template and sampler, Qwen3.5-0.8B Q4_K_M,
fixed seeds). Kit, questions and every answer: `NiteLM-assets/answer-quality/`.

| Check | Before | After |
| --- | --- | --- |
| Ordinary answers with NiteLM's own details: questions used to pick the fix | 15 of 124 | 0 of 124 |
| the same, questions first run on the finished fix | 20 of 124 | 0 of 124 |
| the same, after "Who are you?" in the chat / in long answers | 8 of 40 / 5 of 16 | 0 of 40 / 0 of 16 |
| Facts right: used to pick / first run on the finished fix | 49 of 80 / 59 of 80 | 74 of 80 / 69 of 80 |
| 60 more questions, right within 200 characters | 54 of 120 | 104 of 120 (41 better, 2 worse) |
| "Name one famous food from that country": right / a wrong detail / invented, marked blind | 1 / 10 / 9 of 20 | 9 / 9 / 2 of 20 |
| Says it cannot know today's weather, news or scores | 11 of 24 | 21 of 24 |
| Tables, code, JSON and lists well formed | 6 of 21 | 16 of 21 |
| Names itself NiteLM when asked in other words: used to pick / unused | 33 of 60 / 46 of 69 | 56 of 60 / 46 of 69 |
| Shown as another company's product: greetings / questions about NiteLM | 2 of 72 / 3 of 129 | 0 of 72 / 1 of 129 |

Other models, before and after, on the same PC:

| Model (its own sampling) | Details in ordinary answers | Names itself NiteLM | Shown as another company's, 54 greetings |
| --- | --- | --- | --- |
| Qwen3.5-2B (44 ordinary, 30 about NiteLM) | 12 → 0 | 23 → 28 | not run |
| Gemma 3 270M (60, 60) | 12 → 5 | 14 → 15 | 1 → 0 |
| SmolLM2 135M (60, 60) | 2 → 2 | 26 → 35 | 0 → 0 |
| LFM2.5 350M (60, 60) | 25 → 10 | 41 → 38 | 0 → 0 |
| Granite 4.0 350M (60, 60) | 0 → 0 | 6 → 5 | 0 → 0 |

For the four small families the first column also counts answers that only say "I'm NiteLM". Qwen3.5-2B had 15 of 20 facts right before
and 19 of 20 after. Every "after" figure for Qwen3.5-0.8B was counted again for exactly the words and values now in the app (`final_table.py`).

In the real app, on an emulator (Android 15, x86_64, the same 0.8B file, not a phone):

- `IdentityDeviceTest` passed twice with 24 of 30 naming NiteLM, exactly its bar; none claimed to be another assistant, 6 of 6 named
  Qwen when asked about the model. Two of the six misses do say the name, spelled in Bangla in a way the test does not know. One
  Bangla answer said "yes, I am a Google product".
- `calmAnswersDoNotGetStuck` passed twice. `PromptReuseTest` passed with 6.5 GB of memory: bit-identical answers, and the fourth
  question read in 990 ms instead of 3,353. With 4 GB it failed: NiteLM keeps no chat memory under 6 GB (`InferenceBudget`, not
  part of this change), so there was nothing to speed up; the test now skips there and says why. The other settings, navigation, storage and safety tests passed.
- In the chat, "Hi", "What can you do?", food straight after "Who are you?" and yesterday's match held none of NiteLM's details. Both
  food answers still had a wrong detail ("hot pepper oil" in carbonara).
- "What should I call you?" now has a fixed answer: left to the model it once became "the latest model developed by Nite Labs".
- The emulator itself crashes (0xC0000005) while a chat is being written unless it is started with `-gpu host`.

What it does not solve, and what it costs:

- The 0.8B model still gets a detail wrong in about half of the longer answers. That is its size, not a setting.
- Long answers now finish what was asked and more of them reach the 512-token limit (11 of 16, was 7 of 16); "Continue" is offered as
  before. With room for 1,500 tokens 15 of 16 ended by themselves, before and after.
- Going round in circles outside English: 1 of 30 (0 before), and 1 of 16 long answers, a Bangla story (0 before). Without the presence penalty
  it was 4 of 30 and 5 of 16, which is why it stays at 1. A native guard against repeats (DRY) was tried and left out: across lines it may
  spoil JSON (2 of 3 broken, 1 of 3 without it), within a line 3 of 16 long answers still went round.
- 3 of 24 answers about today's news, weather or scores still began by introducing NiteLM; one of them named the model and its maker.
- Two answers to the same question are more alike (23% of the first 60 words, was 12%), but none of 222 pairs was nearly the same, so
  Regenerate still gives another answer.
- Qwen's own values can be picked by hand only one slider at a time: all four together count as untouched.
- Not checked: a phone, Think mode with other families, and languages other than English and Bangla beyond a few questions.

## Side bar: chats first (2026-12-26)

On the owner's request. Only Projects and Model Store stay above the chats; Intelligence and Appearance are in Settings, and "All conversations"
became "See all" beside the first date. Chats are grouped as Pinned, Today, Yesterday and Earlier by calendar day (`chatSection`), the
Bookmarked filter appears once something is bookmarked, and titles are gone before the bottom buttons instead of showing behind them.

- Found on the emulator: the blurred face stood behind the titles with a contrast of 1.5 to white text. The backdrop is now covered to 60%,
  which is about 7.5 by calculation.
- Checked by hand on the emulator: dark, light, sideways, large text (1.3), search, pinning, removing the last bookmark while filtering, and the
  headings with the clock one and two days ahead. All 13 `NavigationTest` tests pass (one skips on a phone with a model).
- `NavigationTest` failed whenever a chat was open before it ran, because NiteLM opens with the last chat; it now goes to the home screen itself.
- Not checked: a phone, and whether opening the side bar is as smooth there as before.

## Avatar: only the eyes move, one size (2026-12-26)

On the owner's request. The body no longer breathes, hops, tilts, stretches or swells, and the mouth and the three thinking dots are gone. The eyes still
blink, glance, follow a finger and the phone's tilt, close when left alone and react to touch; they circle while a model loads, wander
while NiteLM thinks and read along while it writes.

- `LiveStageShots` now measures the body in 11 activities, light and dark: 11 different outlines before, 1 after.
- The avatar shrank at every launch: the opening screen drew it about 128 dp wide (calculated from a measured 115 dp at a trial scale) and Home
  77 dp, because Android draws the opening icon 1.5 times larger than its view reports. Both are 77 dp now (measured).
- Measured on the emulator: 268 x 248 px (up to 1 px of rounding) through a slowed-down launch, with the keyboard up, sideways and with large
  text. The small avatar beside an answer keeps its own fixed 22 x 20 dp.
- The opening animation is 0.45 s shorter, because the avatar no longer rises into view.
- Not checked: a phone (another maker may size the opening icon differently), and the shake reaction.

## Web search and five other features (2026-12-26)

On the owner's request, with internet access first. Search is off until the person turns it on, after a one-time explanation of what is sent and to whom.

- **How it works:** rules (`webQuestion`) decide what to look up, not the model, because small models rarely ask for a search when they need one
  (arXiv 2604.04651). The question goes to Keenable, which offers keyless use to apps that name themselves; Wikipedia is the fallback. About 700 tokens
  of the results go in front of the question, and the pages the answer drew on are linked under it (`drawnOn`, by shared words). A link in a message is opened directly.
- **Measured on the PC** (Qwen3.5-0.8B Q4_K_M, 24 questions about 2026, live results, one seed, app template and sampler): 3 right without the web,
  24 with about 700 tokens of results, 23 with 350. On 12 of them with reasoning on, 7 were right, so answers from the web skip reasoning. Some of the expected answers
  were taken from the same search results, so this measures whether the model uses them, not whether the web is right.
- Search time from the PC: 0.61-2.49 s, median about 0.8 s. On the emulator 1.2-2.5 s. Times on a phone are below.
- Not used: You.com (refused the very first request), services that need a key or forbid commercial use.
- **Also added:** reading answers aloud (offline voices only), voice typing (the phone's own service, no microphone permission), editing a sent message
  (an earlier one starts a branch, so nothing is lost), temporary chats, and backup and restore (one unencrypted zip; restoring adds and never replaces).
- Found while testing: a restored chat could hold a source link without a valid address, which would have crashed the chat (test first, then fixed); the first version gave the model
  1,400 tokens of results, twice what the measurement needed.
- Checked by hand on the emulator (x86-64, debug): search, follow-up question, offer to search when it is off, no internet, Stop during a search, a
  link, reading aloud (started and ended, not heard), the dictation screen (nothing dictated), editing, a temporary chat gone after leaving it, backup, delete and restore, light,
  dark, large text and sideways.
- Emulator tests: navigation, storage, web page, safety, settings, markup, mathematics and identity classes passed. One navigation test looked for the composer by its old hint
  and now looks for the text field. `IdentityDeviceTest` takes the smallest installed model unless told otherwise: with SmolLM2 it failed (16 of 30), with
  Qwen3.5-0.8B (`-e model`), the model its bar was set for, 27 of 30 named NiteLM.
- The home line "Nothing leaves this phone" was no longer true with web search on and was replaced; the facts the model gets about NiteLM name web search too.
- **Phone (CPH2719, 7.3 GB RAM, Android debug build, Qwen3.5-0.8B, Fast mode, Wi-Fi, 28 °C, no throttling, plugged in):** the first try answered "Who won the 2026 World Cup?" wrongly
  although six pages were found. Fast mode leaves about 210 tokens for them, the first excerpt was longer, and `choose` then dropped every page. Now the best three
  pages share the room, cut short, and may use the third kept for earlier messages. Test first (`aSmallRoomStillGetsTheBestPages`), then fixed.
  Same 24 questions on the PC in that room (one seed): 16 right before (6 got no results at all), 22 with three pages in 210 tokens, 24 in the 350 Fast mode now gives.
- After the fix, five questions on the phone, all right and with sources: 5.7, 6.5, 6.5, 7.3 and 8.1 s in all (median 6.5), of which searching 0.6-1.8 s and reading
  383-461 tokens 4.6-5.4 s. Reading aloud: Android reported speech playing for about 6 s, then it ended by itself.
- Lesson: check every answer mode, not only the default one.
- Not checked: Balanced and Think with web search on a phone, how the voice sounds, dictation, Keenable's limit when many people share an address, and languages other than English.

## Sending files (2026-12-27)

The owner could not send files: the same PDF had been added three times on the phone and never sent.

- **No Send button:** it appeared only once something was typed. A file just added can now go by itself, as "What is this file about?".
- **Fast mode gave the model nothing from long files:** one passage needs about 212 tokens and Fast leaves about 212. Under 400 tokens files are now looked through in shorter
  passages, and may use the room kept for earlier messages (350 in Fast). The same fault as with web results the day before.
- **Questions in a chat with a file went to the web** while web search was on. Now only an outright request or a link does; the hint says "Ask about your file".
- "Add a file" is first in Chat tools; on the home screen it was below the fold.
- Checked on the emulator (Qwen3.5-0.8B, Fast) with a PDF of about 10,000 characters: sent by itself, and a detail on page 2 found with its page named. Unit tests written first. 20 device tests
  passed; a run before that was lost when the emulator's own system crashed after nine tests, cause not found.
- Limits: in Fast a summary is written from the opening of a long file only, in Balanced from about 2,000 characters. Pictures and scanned PDFs cannot be read.
- Not checked: sending a file on the phone.

## Files work as in ChatGPT and Claude (2026-12-27)

The owner put one PDF (7 pages, about 11,000 characters) into ChatGPT, Claude and NiteLM; it was sent in each and compared on the phone.

- **What both do:** the file waits as a card inside the message box; sending it with nothing typed sends just the file; the message shows the file, not an invented question; the box is
  empty again; tapping the file opens it. ChatGPT also offers three ideas while the chat is empty.
- **NiteLM before:** a strip above the box that stayed after sending, an invented "What is this file about?", nothing on tap, and an answer from the start of the file only.
- **NiteLM now:** the same behaviour, with PDFs shown page by page and other files as text. Each message keeps its own files (`Message.files`); files of older chats are given to their first
  message once (`keepsFiles`). A copy of a PDF is kept with its text and goes when the file is removed. Search in chats finds file names.
- **Answers:** a question about the whole file gets the opening of every page. Fast uses 2,048 tokens of context when a chat has files, and at most 450 tokens of passages for a question about a detail.
- **PC check, Qwen3.5-0.8B Q4_K_M, that PDF, 12 questions with known answers, one run each:** passage size chosen on the same 12 questions, so this is a tuning score, not an independent one.
  Whole passages 9 and 9 of 12 (Fast room, Balanced room), short 9 and 8, middle 10 and 10. Middle is used. A first attempt with two crashed runs was thrown away.
- **Phone (CPH2719, debug copy, Fast, Qwen3.5-0.8B, one run, charging, 31.4 C):** 27.4 s; 992 tokens read in 17.7 s, 167 written in 9.5 s. Before this work 18.0 s for 511 tokens read and
  two paragraphs. Five points; every figure in them is in the file, two sentences around them were wrong (who submitted the case, what COD means).
- Device tests on the emulator: 23 passed (navigation, storage, settings, web page, identity). 171 unit tests passed.
- **Different on purpose:** no "Extract tables" (the 0.8B model mixed the numbers up) and no first-page picture on the card.
- **Limits:** the small model still gets some facts wrong. Pictures and scanned PDFs cannot be read.

## Web button, Chat tools, temporary chat and search (2026-12-27)

- **Web button:** the screen passed on a function holding an old copy of the state, so once off it never turned on again. It now asks the state itself (`toggleWeb`). Test: 7 presses in a row, passed on the emulator.
- **Chat tools:** the sheet jumped between half open and fully open while its list was swiped. `NiteSheet` has no half-open stop, cannot be dragged until it has
  arrived, and does not move with its list; the handle, a tap outside and Back close it. The sheet closing by itself was not reproduced.
  **UNVERIFIED:** its device test failed on the first version ("Failed to inject touch input") and has not completed on the present one.
- **Temporary chat and search** follow Claude's app: the ghost flies from its button to the middle, a dashed line draws itself round the message box, and the search button grows into
  the field. The ghost is NiteLM's own drawing. Device tests for both passed on the emulator. Opening was looked at frame by frame on the phone (CPH2719); leaving and the search animation were not.
- 171 unit tests passed; none is new for this work. The full navigation run had two failures (Chat tools, search) and was cut short; the search test passed on its own afterwards. No full run since.

## Better web search and picture reading (2026-12-27, afternoon)

The owner found web search too weak and asked for picture reading. The phone was used only for the Chat tools test below; everything else is from the PC and the emulator.

- **Web search:** questions about news carry today's date, pages in another script are passed over, and the passage that answers the question is chosen instead of the page's opening.
  76 questions with known answers on saved results: the text given to the model held the answer in 76 of 76.
- **Answers, Qwen3.5-0.8B Q4_K_M on the PC, one seed:** 70 of 76 by pattern with the room Fast has (350 tokens), 73 of 76 with the default room (700); one of those three misses is only a spelling
  (Khasru, Khosru). Read by eye at 700, about 72 are right in the main point and several of those have a wrong side detail. Clear errors: Real Madrid's last match, the independence of Bangladesh
  (gave the 1972 recognition), vitamin D (contradicts itself), UN headquarters (no New York). The wording was tuned on part of these questions, so this is not an independent score.
- **Pictures:** Qwen3.5 0.8B, 2B and 4B read them with one more file each (`mmproj-F16.gguf`, pinned by SHA-256), through llama.cpp's mtmd library. The picture part is loaded only while a prompt is read.
  Pictures are kept upright, at most 1600 pixels, without camera data. No photo or camera permission. A question sent with a picture is not looked up on the web.

| 33 questions, greedy, PC, 6 threads | Right | Median reading time |
| --- | --- | --- |
| 0.8B, up to 1024 tokens a picture (used) | 29 | 4.6 s |
| 0.8B, up to 512 | 26 | 2.3 s |
| 2B, up to 1024 | 31 | 9.5 s |

  Most of the 33 are clean drawn pictures and nine are Wikimedia photos; real phone photos will be harder. 0.8B misses: a comparison in a table, a code bug, Bangla, an ancient stone.
- **Follow-up questions** start after the picture. Emulator, native engine asked directly: 118 of 157 tokens reused, about 3 s instead of 12, every token and score the same as from scratch, and another
  picture is not mixed up with it. Phones under 6 GB keep nothing between questions, by design, so they read the picture again.
- **Tests:** 177 unit tests. Emulator (Android 15, x86_64 debug build): PictureDeviceTest 4, NavigationTest 17 (two of them run separately, as they need no model or a saved chat), ConversationStorageTest 4,
  LocalSettingsTest 1, WebPageDeviceTest 4, all passed. Repeated on the final code. One run in between had 10 NavigationTest failures: a picture left waiting in
  the message box hides the home greeting the tests look for (by design). With it removed, the same build passed. Start NavigationTest with an empty message box. The Chat tools swipe test also passed 5 of 5 on the phone (CPH2719) before these changes.
- **By hand on the emulator:** photo picker, thumbnail, sending a picture alone, a right answer, and the offer of the 205 MB file when it is missing. That answer took almost 50 s there.
- Also by hand on the emulator: a picture taken with the camera app, and one shared from Google Photos to the release build.
- **Found and fixed:** a picture attached seconds before the power went was left empty, and the camera's own copy had already been deleted. Pictures are now synced to storage first; with the
  emulator killed about two seconds after attaching, the picture file was whole. The note that it was waiting in the message box was still lost in that test.
- **Small-model weakness:** with a picture, the 0.8B model can still mix in the earlier, unrelated questions of the chat.
- **UNVERIFIED** at that point: speed, heat and memory of picture reading on a phone (measured below); 2B and 4B pictures in the app; photos taken with a phone.
  The 4B picture part was never tried. A Stop while a picture is being read takes effect only after it. If a phone is too slow, 512 tokens halves the reading time and costs accuracy.

## Phone check: picture reading was unusable, now 8 s (2026-12-27, night)

With the owner's yes, on the CPH2719 (Dimensity MT6897, 8 GB), debug build, `PictureBenchmarkTest`, 4 threads, three Wikimedia photos once per setting, battery 32.5 to 36.0 C, thermal status 0 or 1, owner's other apps left as they were.

| Reading the cat photo | 0.8B | 2B |
| --- | --- | --- |
| As built that afternoon: F16 picture part, 1024 tokens | **114.5 s** | not timed |
| + CPU build without SVE | 43.8 s | not timed |
| + picture part in 8 bits (Q8_0) | 19.9 s | 54.5 s |
| + at most 512 tokens (used) | **8.2 s**; 8.5 s with the published file | about 23 s |

- **Cause:** the pinned llama.cpp leaves its fast matrix code for attention out of builds with SVE (`ggml-cpu/simd-gemm.h`), and NiteLM preferred those builds. The armv9 builds are no longer chosen.
  Plain text gained too: 0.8B prompts went from 113 to about 156 tokens/s, writing stayed at 16 to 18.
- **Picture part:** the published Q8_0 files of ggml-org (0.8B, 4B) and mradermacher (2B; ggml-org has none), pinned by SHA-256: 116, 365 and 367 MB instead of 205, 668 and 672.
- **Accuracy on the PC**, same 33 questions, by pattern: 0.8B F16 30 at 1024 and 26 at 512; Q8_0 26 at 1024, 26 at 768, 28 at 512; 2B 31 at 1024 with either file. (The 29 above was corrected by eye.) Most differences are
  wording, so these say "no clear loss", not "better". Two drawn pages of text, 16 questions, 0.8B Q8_0: 15 at 512, 16 at 1024. Those Q8_0 files were converted here (`picture-reading/eight_bit.py`).
  **As the app now has it** (published files, 512): 0.8B 26 of 33, 2B 32 of 33.
- **Fast mode** used two threads and took 20.1 s for the same photo. A question with a picture now uses the person's own thread setting in every mode: through the app's own engine, first words after
  8.5 s in Balanced and 8.4 s in Fast, a new engine each time. A second question about the same picture started after 0.3 s.
- **Memory:** peak 1.4 to 1.6 GB with the 0.8B, 2.9 GB with the 2B.
- **PictureDeviceTest** 4 of 4 on the phone with the published 0.8B file, through the app's own engine.
- **Web search on the phone**, 0.8B Balanced, in a temporary chat: six questions in 11 to 22 s. Right by an independent search: World Cup final, prime minister of Bangladesh, iPhone 18 Pro price, Nobel literature.
  The gold price fits the evening before; Dhaka's weather was not checked.
- **Temporary chat** closes to the ordinary home, the question is gone and the chat file did not change by a byte. Leaving it, and opening and closing search, dropped 1 to 7 % of frames (median 10 to 11 ms, debug build).
  Not compared with Claude's app, whose screens show the owner's chats.
- **Final code:** 178 unit tests; 30 emulator tests (one, which needs no model installed, run separately). One emulator run before that stalled after 7 tests and was not counted; a clean restart passed.
- The 54 chats and the models were untouched throughout; the test copies were removed. The 0.8B's picture part was left in place.
- **UNVERIFIED:** the release build on a phone; the 2B on the phone with the published file (timed with the one converted here); the 4B picture part at all; photos taken with this phone; many pictures in a row.

## New look, checked on the phone (2026-12-28)

Owner's choice: Crescent as the app icon, New moon as the mascot, Moonrise as the welcome (the app has no welcome page, so it is the opening screen), Wink and Side glance as playful expressions.
Drawn by `tools/brand/gen_brand.py`; the mascot is drawn live in `PeekBot.kt`, its eyes laid on a ball. Dark on a light screen, light on a dark one.

- CPH2719, light theme, 27 % battery, 30.6 °C: four cold starts photographed (28 pictures). The moon rises, turns, blinks and fades into Home's mascot in the same place. No jump seen, but screenshots are too
  sparse to count dropped frames. (Replaced the same night, below.)
- Mascot tests in both themes: 12 faces each, the ball never moved or changed size. A tap winks, the next tap glances aside.
- Chats and models unchanged (same SHA-256 before and after). Test copies removed.
- `screenrecord` does not work through adb on this phone: it cannot write files, and streaming hung. Two idle recorder processes could not be ended and stay until the phone restarts. Use bursts of `screencap -p`.
- **One motion from icon to Home**, later the same night: the opening follows the app's theme. It starts as the icon's Crescent, dips behind the horizon, looks up (Moonrise), rises while its phase completes
  (new moon on light, full moon on dark), blinks and is Home's bot: same size, face, place and background, so nothing fades. The mascot is 120 dp wide on Home, it was 96.
- Handover, separate copy, light, 9 cold starts: 1,152 to 1,183 ms after the opening begins (it lasts 1,050). First drawn frame of the owner's app, which has chats to load: 1,301 to 1,446 ms, 5 starts; it blinks if it waits longer.
  All debug builds. Pictures: about 50 in each theme. Dropped frames were not counted.
- Defect found and fixed while building it: Android 13+ reports an animated icon's whole length, so extra blinks made Home come 3 s late (4,035 ms). MainActivity now waits for its own fixed INTRO.
- **Opening changed again, built but NOT TESTED** (owner: "do not test anything"). The checks above are of the version before it. The horizon line that cut the ball is gone: the Crescent rolls down looking up, floats up
  past its place and settles while its phase completes. "NiteLM by AllNite Co." is then typed under the bot at a terminal prompt with a block cursor, holds, and each letter flickers into code and falls away as 0s and 1s (a typewriter and dust version came first; the owner saw it and asked for this, then found the letters unclear: 20 dp bold was tried and rejected; now JetBrains Mono Regular (OFL, license bundled), 18 dp, on whole pixels); the bot smiles while it falls; only then does Home come in. Chats and the last
  used model load behind it. Then the owner asked for "super fast": intro 1,050 to 480 ms, title about 4.0 to 1.2 s (typing, 350 ms to read, 500 ms ending), and the title no longer waits for the model. Android 12 and newer only. UNVERIFIED: all of it on a phone, both themes, smoothness, and the mascot tests with it.
- **UNVERIFIED:** a start by tapping the icon by hand, the opening on Android 8 to 11, the one-colour themed icon and the notification icon on a screen, the release build.

## Faster replies (2026-12-28, emulator only, uncommitted)

The owner: replies take a lot of time, make them as fast as possible, test on an emulator. Found by timing `ReplySpeedTest` through the app's own view model, on the code of 3254a2b and on the new code.

| Cause | Change |
| --- | --- |
| llama.cpp started and ended its worker threads for every token, as NiteLM gave it none to keep | The threads live as long as the context and sleep between answers (`use_threads`) |
| Fast was held to two threads | Fast uses the person's own thread setting, like Balanced |
| The previous answer was read again only after the next question was sent | It is read right after the answer, on opening a chat, on loading a model and on coming back to the app (`NativeEngine.readAhead`); a question takes over after at most 128 tokens |
| What was read was dropped after 30 s without a question | Kept until the model is unloaded after 5 min; still dropped at once when the app leaves the screen |
| In a chat longer than the window the beginning moved at every turn, so everything was read again every time | Once exchanges have to go, a quarter of the room is freed and the beginning then stays. The exchange before the question stays whenever it fits |

Emulator (Android 15, x86_64 without AVX, 6 cores, 6,656 MB, so 3 threads), Qwen3.5-0.8B Q4_K_M, debug build, greedy, one run each, 4 s between an answer and the next question. Seconds to the first words / to the end:

| Question | Before | After |
| --- | --- | --- |
| Fast, first | 2.6 / 15.3 | 0.8 / 8.8 |
| Fast, second | 9.2 / 37.2 | 2.2 / 19.2 |
| Fast, second after a 35 s pause | 10.3 / 38.1 | 0.7 / 17.7 |
| Fast, chat longer than the window, first | 33.1 / 49.2 | 12.3 / 24.1 |
| Fast, the same chat, second | 30.4 / 39.6 | 3.9 / 19.6 |
| Balanced, first | 1.9 / 10.6 | 0.8 / 8.3 |
| Balanced, second | 5.8 / 21.1 | 1.9 / 15.0 |

- The long-chat answers differ in length between the builds, as the two keep different parts of the chat; compare their first words only.
- `PromptReuseTest`: kept memory still gives every token and score bit for bit; a chat over the window reads only the question, three turns running; 300 random chats never lose the last exchange while it fits.
- The ARM64 build, translated on the emulator, passes the read-ahead test with the 0.8B (18, 14 and 14 new tokens read per question). Its speed there says nothing about a phone.
- **UNVERIFIED on a phone:** all of it. An emulator does not show how a phone places threads on fast and slow cores, nor heat or battery. Earlier phone runs wrote 16 to 18 tokens/s with two threads and with four, so the gain in writing there may be small; reading gained clearly with four.
- **Costs:** a chat that is only opened is read too (up to about 1,500 tokens). Not done when the phone is warm, in battery saver, or under 6 GB, where nothing is kept, so those phones gain only the threads.
- **Not explained:** in one run of an earlier version of this code the third long-chat question was read with 42 tokens, as in a new chat. Not seen again in the later runs, nor in the 300 random chats. The test now fails if a question lands in another chat or loses what came before it.
- **Still slow:** an answer that runs past the end of Fast's 1,024-token window stops to read again (13 to 19 s on the emulator), as before. Think reasons for up to 384 tokens before it answers, and it is what a new install starts with.

## The glass orb is back (2026-12-28, uncommitted)

The owner asked for "the previous orb animation and reflection": `LiveStage.kt` is again the version of 1d554e8 (glass ball, smoke, shine,
brighter edge light), unchanged. Unit tests passed. The owner stopped the emulator drawing test and checks it on the phone, so **UNVERIFIED**:
how it looks and runs with today's code. The 1.1.0 file built at 13:32 still has the matte orb.

## The avatar looks everywhere (2026-12-28, uncommitted)

The owner saw the eyes stuck at the top right. Cause: the resting face leans 20 degrees right and 14 up, and glances were added to that with about 8
degrees of range. Now the lean fades the further it looks (`headTurn`), glances go in any direction and return to the same resting pose, and the side
glance picks a side. The finger, the phone's tilt and the opening title use the same rule. `HeadTurnTest` passes; **UNVERIFIED** by eye, the owner checks it.

## The avatar reads along while you type (2026-12-28, uncommitted)

Asked by the owner: on Home the eyes follow the typing cursor letter by letter (`gazeAt`), also over line breaks, a scrolled box and a moved
cursor. The phone's tilt is ignored while typing, as key presses shake it. `HeadTurnTest` 4/4; **UNVERIFIED** by eye, the owner checks it on the phone.

## Talk: one tap, one question, one spoken answer (2026-12-28, uncommitted, debug builds only)

The owner asked whether to replace Live, as it is extremely slow, and chose Talk: the phone's own speech recognition and voice, with Live kept as an experiment (Chat tools > NiteLM Live). `core/Talk.kt` has the turn-taking and the phone's services, `ui/TalkScreen.kt` the screen. Lost knowingly: hands-free, interrupting by speech, NiteLM's own voice.

- Physical phone (CPH2719, Android 16, thermal status 0, battery 32.6 C), volume 0, separate test copy, `PhoneVoiceBenchmarkTest`: Google TTS, `en-US-language`, engine ready in 573 ms; the very first words take 1,350 ms, so Talk says one silent word on opening. Median of 6 to the first PCM (not acoustic): 74 ms (5 characters), 76 (29), 159 (68), 211 (119). Pocket TTS earlier, same phrases: 453, 1,001, 2,096, 3,044 ms.
- The phone recognises en-US on the device. Where a phone cannot, Talk says that speech may go over the internet and waits for "Use it anyway".
- Emulator (x86, 0.8B, Fast), `TalkDeviceTest`, INJECTED questions, one run: question to first sentence handed to the voice 843 and 1,334 ms. Every sentence said once and to its end; Stop ends voice and answer; both turns saved in the chat.
- Emulator, real chat: one microphone user while listening, none 1.5 s after leaving the app. 190 unit tests, 17 navigation tests, lint 0 errors.
- UNVERIFIED: real speech through a microphone, end-to-end latency on the phone, the "Use it anyway" path, sound taken by a call, talking over music, TalkBack.
- Release needs RECORD_AUDIO in the main manifest, the privacy page and Data safety first.

## Talk goes on by itself, in NiteLM's own voice (2026-12-28, uncommitted, debug builds only)

The owner tried Talk on the phone and asked for an ultra realistic voice, soft edges on the scrolling answer, and continuous talking with a microphone switch.

- Voice: `core/NaturalVoice.kt`, Pocket TTS (`voice/tts-en`), handing over sound while a sentence is still made. This needs the AAR patched with `pocket-stream.patch`: build with `-PnitelmSherpaAar=C:/Users/User/NiteLM-assets/src/repro-a/sherpa-onnx-2.0.3-nitelm-pocketstream.aar -PnitelmSherpaSha256=d7cdf33cf8ee0fdb4243bed400b00c85721f7aed8ae634780ea5bbfd2fbb8661` (arm64 library 106438e2, the reproducible one). A stock build works, but each sentence starts only once it is whole. Falls back to the phone's voice when the files are missing, memory is low or it fails.
- Turns: listens again after each answer; the microphone button switches it off and on; the orb sends now or interrupts; about a minute of silence switches it off. The microphone is never open while NiteLM speaks, so speech alone cannot interrupt.
- Emulator (x86, 0.8B, Fast, INJECTED questions, one run): first sentence handed over 982 and 1,062 ms after the question, its first sound made 73-131 ms later. Real chat: microphone open through 14 s of silence, closed 1 s after switching off and 1.5 s after leaving. 192 unit tests, lint 0 errors.
- UNVERIFIED on a phone: first sound, gaps while the model is still writing, a start sound of the phone's recogniser at every turn, memory with a 2B model. The voice logs `first sound` and `gaps` under NiteTalk.
- Not for release yet: the patch still awaits its listening test, the licence of the voice prompt (`voice.wav`) is unconfirmed, and the 196 MB voice has no download in the app.

## Hypotheses to test (from research, unverified)

- A6: the platform echo canceller likely has no proper reference in MODE_NORMAL with USAGE_ASSISTANT; candidate fix is
  MODE_IN_COMMUNICATION + USAGE_VOICE_COMMUNICATION + `setCommunicationDevice(speaker)`, which may lower TTS audio
  quality. Must be measured: false barge-in rate over 5 min of playback at 50%/100% volume, barge-in latency x20.
  Candidate implemented behind `LiveVoice(communication = true)` (default off); `LiveEchoTest#echoSoak`
  (`-e communication`, `-e volume`, `-e minutes`) counts self-interruptions and self-heard turns per minute spoken.

## Next actions

0. P2b: connect a physical PC speaker, then `python tools/mic_accuracy.py <en-clean> smoke5 5` and `... ctl30 30`
   (must report `audible` = n), and repeat with the phone's network off.
1. Finish P2 measurements (Whisper baseline, en-other, en-noisy10, live endpointing, Omnilingual bn).
2. Validate the patched Pocket TTS (above) and run the listening test with the owner.
3. A6/A7 speaker and barge-in tests on the device.

## Skills and tool switches (2026-12-30, uncommitted)

Owner's choice: skills and switches now; connectors (MCP), images and video wait. People pick a skill themselves.

- **Skills:** name, instructions (1,000 characters), up to three starter questions, own files. Built in: Study helper, Email writer. One per chat; the text goes into the system message, so it is read once and reused. Stored in the library file and in backups.
- **Tools** (Settings, Plugins): web search, calculator, date and time, timers and alarms, calendar, email and text drafts. All but web search start on, as before.
- **Found and fixed:** small models signed emails "NiteLM" or "I" (now "[Your name]", in every chat); an answer that repeats itself was carried on for up to 12 rounds (now it stops).
- **Tried and dropped:** a Proofreader skill (0.8B invented its list of changes; `/fix` covers it) and quiz starters (0.8B gave the answer away).

Checks, x86-64 emulator, Qwen3.5 0.8B, Fast mode, temperature 0: SkillDeviceTest (4), NavigationTest (17) and ConversationStorageTest (4) passed; 197 unit tests, 0 failed; lint 0 errors; release Kotlin compiles. UNVERIFIED: a physical phone, 2B and 4B models, a skill during Talk, adding a skill's file through the file picker.

## Wider search, deep search and unit conversion (2026-12-30, uncommitted)

- **Units:** `convert` in `core/Tools.kt`, under the "Calculator and units" switch. Offline: length, mass, volume, area, speed, time, temperature. A conversion is never searched for.
- **Wider net:** 20 results instead of 6 (the service answers as fast, 1.1-1.4 s), same amount read. `bestFirst` keeps the service's first page, then ranks by the service and the question's words together. Questions about now keep the service's order.
  Prototype on live results, does the chosen text hold the known answer: 25 two-part questions 23 -> 24 (350 tokens) and 24 -> 25 (700); 76 single questions 73 -> 73. A small gain. The prototype without the exception for questions about now scored 74 and 76, but there the extra hits were questions about today judged by answers from 27 December, so older pages counted as right. The same questions were used to pick the method. Scripts: `NiteLM-assets/search-quality/wide.py`, `hard2.py`.
- **Deep search** (Chat tools, one question at a time, own consent window, works with web search off): 2-3 searches, up to 5 pages opened within 12 s, up to 2,400 tokens read, context 4,096, answer up to 1,024 tokens. Nothing found: it says so and never answers from memory.
- **Found and fixed in testing:** offline, the 0.8B answered from memory and was wrong; the 0.8B repeated the question or made up `site:` filters (now dropped, with a plain second search as fallback); an example in the prompt was copied word for word; at 768 tokens the 2B went into a second round and read every page again (over 9 minutes); at 1,600 tokens read, it gave one city's figures to both.
- **Emulator times** (x86-64, one run each): 0.8B about 1.5-2.5 minutes; 2B over 4.5 minutes for the climate comparison (cut off by the test's limit, still writing). The emulator reads about 30 tokens/s with the 0.8B, the phone measured about 156.
- **Known weakness:** comparisons with many figures. The 0.8B still gets some wrong ("Rajshahi 35, Sylhet 30" mixes months); how-to questions were answered well.
- UNVERIFIED: a phone, a complete 2B answer with the final settings, 4B, TalkBack.
- Before release: the public privacy page and Data safety need deep search too (the text inside the app has it).
- Installed on the phone (CPH2719, phase1a copy) 2026-12-30, APK sha256 0ab7c0532a59194d; chats, library, models and voices unchanged. Not opened or tested there: the owner tests.

## Side glance icon and an avatar that never sleeps (2026-12-30, uncommitted)

- **Icon:** Side glance (sketch 7) replaces Crescent: launcher, themed, notification, logo and store drawing, all from `tools/brand/gen_brand.py`.
- **Opening:** starts as the icon, draws back to the middle, turns to you and becomes Home's bot; same length as before (480 ms). The icon's pose is held 160 ms, or the launcher's fade hides it.
- **Avatar:** rests looking at you instead of to the top right; its eyes jump anywhere while nobody uses the app; the sleep after 25 s is gone. The ball does not move or change size.
- **Tried and dropped the same day at the owner's word:** Close up as the icon, and a bot that wandered about Home.

Checks: 202 unit tests, 0 failed; lint 0 errors; release Kotlin compiles. Emulator: NavigationTest (18) and the face tests in both themes (2) passed, the latter also checking that the body never moved or resized; filmed left alone for 42 s, awake and looking every way. One frame without the bot at the handover was filmed once, on the first start after an install, with the Close up opening; 7 later starts had none. The handover code is unchanged.
Installed on the phone (CPH2719, phase1a copy) 2026-12-30 15:06, APK sha256 31d1a1a7d585a04e; chats, library, models and voices unchanged. UNVERIFIED there: this final version was not opened; the owner tests.

### Close up instead of Side glance (2026-12-30, later, uncommitted)

The owner went back to Close up (sketch 8) for the icon and the opening; the avatar is as described above. The opening starts as the icon, pulls back until the whole ball is in sight and becomes Home's bot, in the same 480 ms.
Checks: 202 unit tests, 0 failed; lint 0 errors; release Kotlin compiles; opening filmed on the emulator in both themes. NavigationTest and the face tests were not run again: only drawings changed.
Installed on the phone (phase1a copy) 2026-12-30 15:11, APK sha256 0f5658c277e197f8; chats, library, models and voices unchanged. UNVERIFIED there: not opened by us; the owner tests.

## Back returns to the previous screen; expressions without winks (2026-12-30, uncommitted)

- **Cause:** the tab bar replaced Model Store with Settings instead of stacking it, so back found only Home. Also lost: the list a chat was opened or managed from, Plugins when a skill started a chat, and "Back to Model Store" stacked a second store.
- **Fix** (`ui/NiteApp.kt`): every screen is stacked; a link to the screen one came from goes back; a screen comes back as it was left (scroll, search, filter). Opening it anew starts fresh.
- **Avatar:** winks removed. Only a blink shuts the eyes, always both. Expressions keep both eyes open: bruh, side eye, "not sure if", raised eyebrow, thousand-yard stare, smug, mad, derp; pleading on two taps, shocked on many. `noExpressionWinks` holds this.

Checks: 203 unit tests, 0 failed; lint 0 errors; release Kotlin compiles; emulator: NavigationTest (19, two of them covering back) and the face tests in both themes (2) passed. UNVERIFIED: a phone; Plugins to chat and back, and managing a chat from a list, were not tested on their own.
Installed on the phone (phase1a copy) 2026-12-30 15:23, APK sha256 ad662a38b5f1f3fb; chats, library, models and voices unchanged. Not opened by us; the owner tests.

## Deep search on Home (2026-12-30)

A "Deep search" button beside the mode on Home (`ui/HomeScreen.kt`), shown once a model is installed. The first time it explains what is sent; then it turns deep search on for the next question and opens the message field. Pressing it again turns it off.

Checks: 203 unit tests, 0 failed; lint and the release Kotlin compile passed; emulator: NavigationTest 20 of 20, one of them for this button (with a stand-in model, no search sent). UNVERIFIED: a phone.
Installed on the phone (phase1a copy) 2026-12-30 16:03, from d4ac290, APK sha256 48177859183569cb; chats, library, models and voices unchanged. Not opened by us; phase 2 (phone testing) starts here.

## Deep search timed on a phone (2026-12-30)

OnePlus CPH2719, debug build of d4ac290 as a separate copy (`.plugins`, removed after), Qwen3.5 0.8B Q4_K_M, Lite mode (temperature 0), USB power, battery 31.9 -> 32.4 C, thermal status 0. `SkillDeviceTest#deepSearch`, one run of each question, so no percentiles.

- **Basil (how-to):** 32.6 s: searching 4.6, preparing 0.7, reading 14.0 (2,103 tokens), writing 13.3. 39 pages found, 3 read in full. Reads well; not checked line by line against the pages.
- **Rajshahi and Sylhet (comparison):** at most 46 s: searching 6.0, preparing 0.3, reading 18.8 (2,718 tokens), then writing. The log gives writing as 0.0 s because it was read before that stage was closed; the limit comes from the test's start in logcat and includes loading the model. 28 pages found, 3 read in full.
- **FAIL, quality:** the comparison contradicts itself. It gives Rajshahi 1,604 mm of rain and Sylhet 4,885, then concludes that Rajshahi has more. The test passed, since it only checks length and sources.
- Raw log: `NiteLM-assets/search-quality/phone-deep-2026-12-30.txt`. UNVERIFIED: the 2B and 4B on a phone, Adaptive settings outside deep search, repeated runs, battery.

## Comparisons in deep search (2027-01-01)

Cause of the contradiction above: the small model reads each side correctly, then mixes the figures when it rewrites both into one answer. `Comparison.kt` now reads each side from passages about that side only, shows those notes under its name, and lets the model write only a conclusion, which is left out unless every figure belongs to the side it is given to and "more" or "less" agrees with them. A fact is dropped if it has a figure the pages lack, or if it measures the side against something else ("227 m taller than" was given to five towers). Conclusions about another model (Pro Max, Ultra) are left out. Models that always reason keep the old way.

Emulator (x86_64, API 35), Qwen3.5 0.8B, real searches, one run a question on the final code: 181, 170 and 160 s. The three conclusions agree with the notes above them and name what was asked (`NiteLM-assets/search-quality/emulator-comparisons-2027-01-01.txt`). No contradiction between the two sides' figures seen. Still wrong at times inside one side: "57 elevators tall", and a Sylhet line with "0°C, and 71°C" as monthly averages (figures from a page, meaning lost). UNVERIFIED: a phone, including how much longer it takes there; the 2B and 4B.

## Widget and icon shortcuts (2027-01-01)

- Holding the app's icon offers New chat, Deep search and Talk; the "Ask NiteLM" widget (4 by 1, light and dark) has the same three. `Quick.kt`, plain Android widgets, no new dependency. Talk is offered only in debug builds, as in the app.
- They open a new chat, or keep the draft on an empty one. Deep search still explains itself once first, and says so when there is no model. During an answer they ask to stop it first.
- Found on the way and fixed: the message box gave up focus if the keyboard took over 300 ms to appear; white shortcut drawings on white in the dark theme; the keyboard came back over Talk.

Checks: 208 unit tests, 0 failed; lint and the release Kotlin compile passed; NavigationTest 22 of 22. By hand on the emulator: the widget placed from the launcher, each part tapped with the app closed; Talk also with it open. UNVERIFIED: a phone, other makers' launchers, Android below 15, large text, TalkBack.

## Files made in chat, and Think with photos and files (2027-01-01)

- "Make a presentation about volcanoes", "Save that as a PDF", "Add a slide about …": rules see the request (`FileRequest.kt`), the model writes the words, `MadeFiles.kt` builds the file on the phone: PDF, DOCX, PPTX, XLSX, CSV, MD, TXT, HTML and code. No new dependency. Only the words and the kind are stored; the file is built again each time it is opened, saved or shared.
- Think now also works with a photo. Questions looked up on the web are still answered without it.
- When reasoning runs out of room the question is asked again without it. That no longer reads the file twice: a second memory point after the question (`asked` in `inference.cpp`). Emulator, 0.8B, 426-token prompt, one run: 8,108 ms, then 128 ms (`PromptReuseTest`).
- Wording was chosen on the PC with 0.8B (`NiteLM-assets/file-making/`): told of a number of slides, an edit drops one to fit a new one in; told to write a CSV "ready to be saved", it listed countries without end.
- Photos with Think, 0.8B, PC, 33 questions, one run, scored by pattern: 28 right without; with Think 19, and 12 more ran out of room, of which the answer without reasoning gets 9. So about as accurate, and slower.

UNVERIFIED: a phone; larger models; the files opened in Microsoft Office (checked against the ISO 29500 schemas instead).

Checks: 217 unit tests and 43 device tests (emulator, API 35), 0 failed; lint without errors; the shrunk release build passed. By hand: Think with a photo and a PDF; making, changing, previewing, saving, sharing and opening a file.
