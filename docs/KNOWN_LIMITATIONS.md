# Known limitations

- Production inference is scoped to ARM64 CPU text chat. Qwen3.5 is the family AllNite Co. has qualified on a phone; other families in the store run on the same engine and are marked as not checked.
- Model Store downloads the validated 0.8B artifact directly from Hugging Face. The larger catalog candidates require device validation. Manual import copies the selected document into app-private storage.
- Long history is reduced to fit the configured context. A single prompt that exceeds the budget is rejected. KV state is recreated for each request.
- Android thermal reporting depends on the device. Severe status triggers cancellation or idle unload. Power saver caps inference to two CPU threads.
- Android can terminate the app process in the background. Interrupted import files are removed on restart. Partially streamed output is saved when cancellation completes inside a running process.
- Native processing runs in the application process. An abort in a third-party native parser can terminate NiteLM.
- The reference model is small and can make factual, arithmetic, multilingual and coding errors.

- Download availability is tied to the artifacts pinned in each app release. Android background scheduling and data-sync limits can delay work. See [Phase 03 distribution](PHASE_03_DISTRIBUTION.md).
- Files: up to 25 MB each. Scanned PDFs have no text to read, and PDFs need Android 13 or later with a recent system update. Passages are found by matching words, not meaning, and spoken questions in Live do not use files.
- Answers about files, memories and project instructions share the model's context with the conversation, so a small context holds only the best few passages.
- Models in the store other than Qwen3.5 0.8B, 2B and 4B, and everything found through the Hugging Face search, have not been qualified on a phone. Gemma 3 270M and SmolLM2 135M were only started and asked two questions on a phone.
- Alarms, timers and calendar events are recognised in plain English sentences only ("Set an alarm for 7 am"). Anything else goes to the model, which cannot set them. NiteLM fills in the Clock or Calendar app and cannot see whether the person then saved it there.
- "Add from the web" reads the text of one public HTTPS page or one English Wikipedia article. Pages that need a sign-in, or that are drawn by scripts, have little or no text to read.
- Small models can still get facts wrong when the answer is in the file they were given. The file is named under the answer so it can be checked.
- Pictures are read by Qwen3.5 0.8B, 2B and 4B only, after downloading one more file for the model (116 to 367 MB). Small text, tables, code, Bangla and unfamiliar objects are often read wrong, and
  it is not as accurate as ChatGPT or Claude. At most four pictures in one message. After several pictures only the latest message with pictures is seen. Live does not see pictures.
