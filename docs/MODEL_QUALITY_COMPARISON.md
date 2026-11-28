# Model quality comparison

The [current Android fixture](PHASE_2_1_ANDROID_RAW.json) and [reference results](PHASE_2_1_REFERENCE_RAW.json) use the same pinned Qwen3.5-0.8B GGUF, original prompts, prior assistant text for recall, 2,048-token context, 64-token output cap, two CPU threads, greedy sampling and thinking disabled. The baseline was the pinned llama.cpp server built for Windows x64 and bound to loopback. Android uses an ARM64 JNI adapter. No private conversation data was used.

| Objective criterion | Android ARM64 | llama.cpp Windows x64 |
| --- | --- | --- |
| Recall indigo | Failed. The model answered about itself. | Passed. The first word was Indigo. |
| Correct Bengali explanation of the blue sky | Failed and truncated | Failed and truncated |
| Prompt token counts | 66 for recall, 33 for Bengali | 66 for recall, 33 for Bengali |

Matching token counts are consistent with matched context lengths and no truncation on these prompts. They do not prove token-for-token identity or identical logits. Template rendering, special-token boundaries, CPU kernels, and server versus in-app sampler execution remain plausible differences. Android also recalled MARBLE in a separate control and did not recall it in a fresh session. That control argues against a general history loss or cross-chat KV leak.

Both engines emitted Bengali Unicode. Both factually incorrect responses reached the preset output limit. The evidence rules out an Android-only Bengali rendering explanation, but does not establish the quality of longer responses or other models.

Run the same host comparison with the pinned llama-server build:

~~~powershell
.\tools\Compare-ReferenceInference.ps1 -Server $server -Model $model -AndroidRaw docs/PHASE_2_1_ANDROID_RAW.json -Output $result
~~~
