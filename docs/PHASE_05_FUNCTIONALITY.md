# Phase 05 production functionality

| Surface | Behavior |
| --- | --- |
| Chat and Focus | First-time users can open Model Store from the composer area. Drafts can be edited while no model is active. Generation starts after manual model activation. The latest user message can be retried after a failure. |
| Streaming | The app marks capped, cancelled and interrupted answers as incomplete. Continue asks the active model to extend that assistant turn. Regenerate retains the previous answer until a replacement completes. |
| Context | Each request retains the latest user turn and any assistant prefix needed for continuation. Earlier turns are reduced before tokenization using a conservative character budget. Native token accounting trims complete turns and reduces the output ceiling if the remaining prompt needs the space. A prompt that itself fills the context is rejected with an explanation. |
| History and projects | Search matches titles and message text. Project filters use saved project names. Conversation management supports renaming, project assignment, pinning, bookmarking, duplication, branching and deletion. A message can start a branch at its position in the conversation. |
| Sharing | Short conversations can use Android's text share chooser. Export Markdown writes the full conversation to a user-selected file, including incomplete-answer labels. Large histories use the file export path to avoid Android intent size limits. |
| Model management | The Model Store lists the Qwen text artifacts. The validated 0.8B artifact remains downloadable. Manual GGUF import, hash verification, activation, unload and confirmed removal are available. |
| Intelligence | Adaptive uses requested settings subject to hardware limits. Lite caps context at 1,024 tokens, output at 256 tokens and CPU threads at two. The older inactive mode names fall back to Adaptive when loading saved preferences. |
| Inference settings | CPU threads, context and output are ceilings. Temperature zero uses greedy decoding and hides inactive controls. At positive temperatures, top-k, top-p, presence penalty and seed affect sampling. |
| Personalization | The display name and custom instructions are included in local prompts. The history toggle controls prior turns while retaining the assistant prefix for an explicit continuation. |
| Appearance and accessibility | Theme, text size and reduced motion still control the existing design. English is the available interface language. |
| Privacy, storage and About | Storage displays unreadable-state and failed-write recovery actions. About reads the installed version. Chat data remains private and model downloads use Hugging Face. |

The unfinished attachment preview, document analysis, vision, voice, web research and tool workspaces are absent from production navigation. Unsupported model families, decorative quantization controls and inactive intelligence modes were removed. The Markdown renderer supports paragraphs, headings, quotes, lists, fenced code and common inline styling. Link destinations remain readable text and no remote media is fetched.

The v1 snapshot still reads existing conversations and settings. New optional fields store the selected conversation and incomplete-answer state. New and continued responses checkpoint their first text and approximately every two seconds after that. Abrupt process death can lose text received after the latest committed checkpoint. An unreadable original snapshot is preserved until it can be read again. Failed writes leave the previous snapshot recoverable and can be retried.

The ARM64 release stays opt-in under `com.allniteco.nitescan`; the source namespace remains `com.allniteco.nitelm`. No Play version, signing, entitlement or legacy-data migration gate was closed.

## Verification

The OnePlus ran the isolated `com.allniteco.nitelm.phase05` build. The 15-test regression suite included onboarding/navigation, native-model lifecycle, and an injected write failure on a 600-message conversation. The offline journey copied and activated the verified reference GGUF through the existing importer, generated a capped reply, continued it with prior turns disabled, regenerated it, branched at a message and cancelled streaming. A fresh process restored the selection, branch, personalization and incomplete response. Online sharing recipients and an external file provider's write behavior were outside the device run.

For the nine matched greedy fixtures on the OnePlus, Phase 04 and Phase 05 generated identical output hashes. Short-prompt median first-token latency moved from 505 to 494 ms, short-prompt decode from 18.26 to 17.07 tokens/s, and the 497-token prompt from 52.56 to 53.26 tokens/s. Peak sampled PSS moved from 751,484 to 757,920 KiB. Device thermal status differed between runs. UI streaming frames and energy per request were not measured for this comparison.

The host also killed the isolated app process while it was generating, after the test had observed the first incomplete response committed to disk. A separate instrumentation process read the same response checkpoint after the kill.

Repeated Hugging Face resume attempts advanced the 2B and 4B host files, but connections timed out before full artifacts could be hashed. Both downloads remain disabled. The available handset has no qualified 9B runtime configuration, and 9B remains disabled.

Recovery verification passed 16 handset regression tests in a fresh sandbox. The local Android DocumentsUI export passed an exact SHA-256 comparison for a 78,067-byte Markdown fixture. Short sharing opened the Android text chooser and long sharing offered the file export path. See the [persistent checkpoint](../PHASE_05_PROGRESS.md) for resumption details and acquisition status.

The subsequent 2B download completed and matched its pinned SHA-256. The PC CPU benchmark measured 226.19 prompt tokens/s and 23.94 generation tokens/s. The OnePlus passed three native prompt fixtures with 694 ms model load, 1.03–1.11 seconds to first token on the short prompts and 1,499,225 KiB peak sampled PSS. The handset result covers a short 4 KB ARM64 run. The public 2B download stays disabled pending wider and sustained qualification.
