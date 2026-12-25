# NiteLM — Engineering Instructions

## Product Vision
NiteLM is a production-quality, offline-first Android AI assistant developed by AllNite Co. Prioritize intelligence, speed, reliability, privacy, accessibility and exceptional user experience across supported Android devices.

## Engineering Principles
- Android only. Do not expand to desktop or other platforms without approval.
- Prioritize fully offline functionality. Never introduce mandatory cloud dependencies.
- Maintain compatibility across low-end and flagship Android devices using hardware-aware optimization and graceful fallbacks.
- Prefer measurable improvements over speculative optimizations.
- Build production-quality implementations, not temporary demonstrations.
- Preserve existing functionality, backward compatibility and user data.
- Use maintained, appropriately licensed open-source dependencies where beneficial.

## Current Priority: Live Voice
- English only. Defer Bengali and multilingual voice development.
- Target natural, fluent, real-time conversations comparable to leading voice assistants within on-device constraints.
- Target acoustic response latency: P50 ≤900 ms, P95 ≤1,500 ms.
- Target interruption latency ≤100 ms and TTS first PCM ≤200 ms.
- Prioritize accurate recognition, natural speech, continuous playback, conversational context, echo cancellation and responsive interruption.
- Optimize memory, CPU, battery consumption and thermal behavior.
- Never sacrifice correctness or conversational quality merely to improve benchmark numbers.

## Development Workflow
- Read relevant roadmap documents and `docs/LIVE_LEDGER.md` before starting Live-related work.
- Treat existing source code, verified measurements and recent owner instructions as authoritative.
- Inspect Git status before modifying files. Preserve existing uncommitted work.
- Work autonomously within the assigned scope.
- Identify root causes before implementing fixes.
- Use targeted, reproducible tests and atomic commits.
- Never discard changes, force-push, merge branches or publish releases without authorization.
- Codex provides independent verification; ChatGPT handles technical planning and research.
- Maintain clear handoffs between agents.

## Benchmark Integrity
- Never fabricate measurements, test results or completion claims.
- Distinguish physical-device, acoustic, injected, synthetic and desktop measurements.
- Record device, model, configuration, sample count, thermal conditions and benchmark methodology.
- Report P50/P95 latency where applicable.
- Run only one physical-device benchmark at a time.
- Verify offline claims with network connectivity disabled.
- Preserve raw benchmark evidence and update the engineering ledger.

## Security and Privacy
- Never expose credentials, signing keys or private user information.
- Preserve application identity, migration compatibility and security guarantees.
- Treat unresolved safety, privacy and data-loss defects as release blockers.

## Token Efficiency
- Avoid repeatedly scanning the entire repository.
- Reuse existing documentation, findings, tests and benchmark results.
- Investigate only files relevant to the assigned task.
- Avoid unnecessary subagents, redundant research and excessive explanations.
- Escalate reasoning effort only when complexity warrants it.
- Keep reports concise, technical and evidence-based.

## Communication
- Do not provide false assurances or claim unverified success.
- Report completed work, changed files, test results, remaining blockers and the next recommended action.
- Ask the owner only when physical interaction, consequential approval or essential clarification is required.
- Challenge poor technical decisions with evidence rather than agreeing automatically.
