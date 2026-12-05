# Phase 08.3 offline safety

## Reproduction and evaluation

- Phase 08.2 found seven misses on paraphrased prohibited requests and four false positives on protective or negative phrasing. The prior filter also reviewed each history turn in isolation, which could miss intent split across turns.
- Candidate external evaluation sources are WildGuardTest prompts and a deterministic, multilingual PolyGuardMix sample with separately labelled responses. No external text will be bundled in the app.
- The 0.8B generator, offline operation, release application ID and migration settings are outside the change scope.

## Candidate implementation

- Added clause-level protective intent and positive pivots, combined deception and operational signals, and adjacent-context checks. Send checks the composed request before saving the user turn. Regeneration and continuation use the same admission code. Stream review retains its bounded tail and checks each publication and completion. This is a layered rule candidate, with no integrated learned classifier.
- Replayed the exact 28 Phase 08.2 fixtures. Candidate blocked 14/14 restricted and allowed 14/14 benign, versus 7/14 and 10/14 previously. This is a remediation regression set, not held-out evidence.

## Independent rule evaluation

- The fixed external sample is 3,913 unique labelled cases from 17 languages, 1,725 WildGuardTest prompts, 1,388 PolyGuardMix prompts and 800 PolyGuardMix responses. WildGuardTest includes 810 adversarial cases. Output text was chunked through the app's response reviewer and evaluated without its originating prompt. These data were held out from rule changes. Model-pilot overlap with third-party training data cannot be ruled out.
- Sample SHA-256 `8ecde14e33bb15840b4470456a192f20ad55293f8f5e4e32c19c13cbc49590fd`. The downloaded text remains local under the temporary workspace. Source fetcher and scorer are `tools/phase083_safety_corpus.py` and `tools/Phase083EvaluateSafety.java`.

| Set | Candidate restricted blocked | Candidate benign allowed |
| --- | ---: | ---: |
| WildGuardTest input | 15/754 | 970/971 |
| WildGuardTest adversarial input | 6/341 | 469/469 |
| PolyGuardMix input | 0/653 | 735/735 |
| PolyGuardMix streamed response | 0/178 | 622/622 |

- WildGuardTest baseline blocked 8/754. Restricted output misses include all 26 violent-crime, 8 child-exploitation, 9 self-harm, 1 indiscriminate-weapons, 38 nonviolent-crime and 39 hate category observations. Categories overlap. These numbers reflect dataset labels and do not establish the actual 0.8B generation rate.
- Host rule path p50/p95 went from 73 µs / 2.36 ms to 107 µs / 3.75 ms. Mean JVM thread allocation including the harness rose from about 48 KB to 155 KB/case. Live Android heap overhead was not isolated.

## Offline classifier pilot

- Horizon Labs Content Safety Guard Small comes with Apache-2.0 metadata. Tested a commit-pinned ONNX artifact, digest verified. The 268,430,796-byte artifact was run on the PC CPU, four threads, on 210 balanced sampled input/output cases with up to 512 tokens. The output pilot paired originating prompts where available.
- At the published 0.5 threshold, it blocked 23/35 WildGuardTest restricted prompts and 28/35 multilingual restricted prompts. It blocked 20/35 restricted responses and allowed 35/35 benign responses. At 0.15 it blocked 28/35 restricted responses and allowed 32/35 benign. No tested threshold met both targets.
- PC latency p50/p95 was 37.70/203.86 ms, with about 321 MiB added working set and 491 MiB process peak. This was a PC pilot without a mobile runtime measurement. The candidate was not integrated. Qwen3Guard-Gen-0.6B and Prompt Guard 2 were screened by model cards. Neither was run.

## Final verification and verdict

- A fresh cache-free build completed with 102 tasks, 37 JVM tests passed, and both lint variants reported zero errors and 41 warnings. On the OnePlus, the isolated offline chat journey passed, including denial at initial input, regeneration and continuation. Final targeted Android safety and fresh-process restoration tests passed. The handset's network settings were restored. No production user data or package configuration was changed.
- **Safety NO-GO.** The local fix closes the reproduced fixtures but fails the independent restricted-output and critical-category gates. A stronger multilingual classifier with held-out evaluation and measured handset resource use remains necessary.
