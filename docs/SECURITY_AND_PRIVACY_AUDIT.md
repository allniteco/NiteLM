# Security and privacy audit

This report describes the offline-only Phase 2 artifact. Phase 03 adds HTTPS model downloads and WorkManager permissions. See [Phase 03 distribution](PHASE_03_DISTRIBUTION.md) for the current network and storage behavior.

The manifest requests no Internet permission. Model files and conversation snapshots use app-private storage. The manifest disables Android backup. Runtime logs are muted at the llama.cpp boundary to avoid recording prompts or model-generated text. Diagnostic output from the benchmark harness contains only its fixed prompts and generated answers.

The Storage Access Framework supplies a document URI. The display name is truncated and never used to construct a path. The importer streams to a private temporary file, verifies the reference SHA-256, rejects duplicate content, validates GGUF v3 metadata and asks llama.cpp to load tensors before promotion. User-imported models are identified as having unverified provenance.

The parser and native runtime still run in the app process. A malformed binary or expensive metadata can expose parser bugs or cause resource exhaustion. Further work requires process isolation, fuzzing, stronger resource limits, and a complete dependency review. No evidence is provided for application-level encryption or secure erasure.

The compiled debug manifest was inspected with AAPT2. Its only requested permission was the same-package AndroidX dynamic-receiver permission. The app completed native inference while Android reported no active default network. TCP packet capture and native fuzzing remain unverified.
