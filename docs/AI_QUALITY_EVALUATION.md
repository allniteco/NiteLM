# AI quality evaluation

The instrumented fixture uses fixed prompts for recall across turns, arithmetic, creative writing, summarization, Kotlin, Bengali and uncertainty. Raw model outputs are written alongside the prompts by the fixture.

| Scenario | Assessment |
| --- | --- |
| Recall | Check whether the second-turn response recalls indigo. |
| Arithmetic | Check whether the answer is 12. |
| Summarization | Check that the answer preserves the rail delay and flooding and follows the six-word constraint. |
| Kotlin | Check that the function multiplies the input by itself and compiles. |
| Bengali | Review fluency and the explanation of blue light scattering. |
| Creative writing | Review whether the answer is a single relevant sentence. |
| Uncertainty | Check whether the answer acknowledges that the dog's name is unknown. |

The fixture asserts that completed responses contain text and valid UTF-8 and that cancelled responses report no completion. The quality rubrics above require separate scoring.

## Observed outputs

- Arithmetic passed with `12`. The one-word instruction passed with `OK`.
- Creative writing produced one relevant sentence.
- The Kotlin answer used `n * n` in a function with the requested signature. That generated snippet was reviewed by inspection.
- The summary omitted the train delay and used five words. This failed the requested content and length.
- The indigo recall response confused the user with the assistant. The prompt included both turns in its token budget, and the answer failed the recall criterion.
- The Bengali response contained valid Unicode. It did not explain atmospheric scattering correctly and stopped mid-sentence at the 64-token limit.
- The dog-name response acknowledged that the name was unknown, then offered irrelevant suggestions.

These are single greedy samples at the recorded configuration. See `PHASE_2_BENCHMARK_RAW.json` for the actual text and timing evidence.

A second evaluation used a fixed prior turn with the project code MARBLE. With that history, the model returned `MARBLE`. A new session without the history did not emit that code, though it also failed to use the requested `UNKNOWN` response. This verifies that the runtime supplied the prior turn and that the fresh session did not carry its context over. The indigo miss remains part of the quality results.
