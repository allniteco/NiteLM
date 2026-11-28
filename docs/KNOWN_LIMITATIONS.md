# Known limitations

- Production inference is scoped to ARM64 CPU text chat with the Qwen3.5 architecture. Model Store entries outside the reference artifact remain catalog candidates.
- Model downloads use a separate acquisition step. The app imports a local document and stores its own copy.
- Long history is reduced to fit the configured context. A single prompt that exceeds the budget is rejected. KV state is recreated for each request.
- Android thermal reporting depends on the device. Severe status triggers cancellation or idle unload. Power saver caps inference to two CPU threads.
- Android can terminate the app process in the background. Interrupted import files are removed on restart. Partially streamed output is saved when cancellation completes inside a running process.
- Native processing runs in the application process. An abort in a third-party native parser can terminate NiteLM.
- The reference model is small and can make factual, arithmetic, multilingual and coding errors.

- The Phase 3A publishing tool is local. Signed catalog retrieval, network transfer recovery, and enforced registry revocation have no Android implementation yet. See [Phase 3B readiness](PHASE_3B_READINESS.md).
