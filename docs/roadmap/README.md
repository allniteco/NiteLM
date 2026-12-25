# NiteLM Android master roadmap

Decision baseline: 2026-12-10. Repository: 23b83f2 plus the existing Live performance working-tree changes. Numbers in these handoffs are proposed release criteria or experimental targets unless marked measured.

**Next milestone: offline document chat with verifiable citations.** Preserve NiteLM's chat, model import, report workflow, Live orb, branded shapes, themes, math, Markdown, accessibility controls and legacy NiteScan recovery. Support phones, tablets and foldables. Keep API 26 and ARM64 as the release floor, x86-64 for development, and 4 KiB and 16 KiB pages. Device support beyond the current release ABI is a separate decision.

| Phase | Handoff | Dependency and release boundary |
| --- | --- | --- |
| 00 | [Baseline, fixes and release evidence](00-baseline.md) | First. Freeze baselines and close verified privacy or lifecycle blockers. |
| 01 | [Projects, persistence and Android UX](01-foundation.md) | After 00. Ship with existing chat behavior. |
| 02 | [Local documents and cited answers](02-documents.md) | After 01. First product milestone. No embedding download required. |
| 03 | [Formats, OCR and semantic retrieval](03-retrieval.md) | After 02. Release parser and retrieval additions independently. |
| 04 | [Model management and runtime](04-runtime.md) | Start after 00. Coordinate heavy jobs with 02 and 03. |
| 05 | [Personalization, memory and portability](05-personalization.md) | After 01, with archive integration after 02. |
| 06 | [Voice, images and adaptive UI](06-modalities.md) | Finish existing Live qualification first. Vision depends on 03 and 04. |
| 07 | [Local tools and recipes](07-tools.md) | After 02 and 04. Deterministic actions precede model-selected calls. |
| 08 | [Optional connectivity](08-connectivity.md) | Demand- and security-gated after 07. Earlier phases have no dependency on it. |

Apply the [research and audit register](RESEARCH.md) and the [independent release protocol](VERIFICATION.md) to every phase. Use the [cross-phase acceptance matrix](ACCEPTANCE-MATRIX.md) to track end-to-end coverage.

## Architectural commitments

1. Retain one application module initially. Add packages behind Compose and the ViewModel. Split Gradle modules only for a measured build, isolation, or distribution need.
2. Room owns relational state, app-private immutable blobs own imported bytes, and WorkManager tracks bounded recoverable jobs. A process-wide coordinator adjudicates expensive runtime work. Intents, saved state and WorkManager Data carry IDs and small metadata.
3. Documents, memory candidates and tool output are untrusted data. A typed immutable request defines project, authorized source revisions, and capabilities before generation. The default path remains on-device.
4. Projects and Sources belong in the existing drawer and composer, with citations in place and model details behind existing controls. Keep local release switches for costly capabilities. A switch blocks new work while leaving data readable or exportable.
5. No public listener, executable plugins, public collaboration service, background microphone, cross-app screen surveillance, new analytics, or implicit remote inference in the core plan.

## Verified starting point and limitations

The 0.8B downloadable model is distinct from three enabled release-admitted Qwen3.5 artifacts. Keep intentional production digest gating. Prompt prefix reuse already exists and has a bit-identical instrumented test. LocalStore rewrites a JSON snapshot, project membership is a string and messages have no structured sources. Existing share, export, branch, continue and regeneration are preservation requirements.

ADB found a physical OnePlus CPH2719, API 36, ARM64, 4 KiB pages and about 7.3 GiB kernel-reported RAM. The available package was NiteLM instrumentation, with no production app found. This audit did not install an APK, capture app state or measure runtime performance. API 26, low-memory, 16 KiB, tablets/foldables and OEM audio behavior remain qualification obligations. Source was available for the runtime and no matching production APK was installed. REA is reserved for candidate APK/JNI or dependency discrepancies.
