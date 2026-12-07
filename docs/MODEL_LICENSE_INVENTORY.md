# Model license inventory

The approved acquisition allowlist lives in [candidates.json](../tools/model-pipeline/candidates.json). It records immutable Unsloth revisions, exact sizes and publisher SHA-256 values. Acquisition permission is distinct from redistribution approval. The 0.8B was independently hashed on both host and Android. Metadata for the other sizes comes from the Hugging Face repositories and must not be reported as independently verified until acquisition completes.

| Tier | Apache-2.0 model card | Current classification |
| --- | --- | --- |
| Lite | [0.8B](https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF) | Verified reference artifact |
| Balanced | [2B](https://huggingface.co/unsloth/Qwen3.5-2B-GGUF) | Acquisition candidate |
| Advanced | [4B](https://huggingface.co/unsloth/Qwen3.5-4B-GGUF) | Acquisition candidate. No phone validation |
| Advanced+ | [9B](https://huggingface.co/unsloth/Qwen3.5-9B-GGUF) | Metadata only. Phone admission not demonstrated |

Retain upstream notices and the [Qwen license](QWEN_LICENSE.txt) for a future approved distribution. License tags and SHA-256 hashes do not prove compatibility or grant operator approval.

The Hugging Face revision API checks succeeded for the 2B, 4B and 9B entries. The 2B and 4B downloads were started and left as partial acquisitions during this work. No larger model was installed or evaluated on the phone.

## Phase 05 and 06 follow-up

Phase 05 completed and independently hashed the pinned 2B binary, then ran an isolated OnePlus inference benchmark. Wider and sustained qualification is still open. 4B and 9B remain partial. Only the 0.8B public download is enabled.

Phase 06 queried each exact Unsloth revision and confirmed all four are public, ungated and tagged Apache-2.0. All four original Qwen model repositories also report Apache-2.0 and list a LICENSE file. The app includes Qwen attribution and Apache-2.0 terms, and uses the original pinned quantized bytes. No model weights ship in the APK or AAB.

## NiteLM Live voice models (experimental, debug builds)

Checked December 8, 2026. None of these ship in the APK, the release build, or the model store. They are side-loaded into `files/voice/` for testing. "Published digest" means GitHub's SHA-256 for the release asset; assets uploaded before GitHub kept digests have only the hash recorded on first download.

| Role | Artifact (k2-fsa/sherpa-onnx release) | License (source) | Bangla | Status |
| --- | --- | --- | --- | --- |
| VAD | `silero_vad_v5.onnx`, sha256 `6b99cbfd…4396` (first download) | MIT (Silero) | n/a | Usable |
| English ASR | `sherpa-onnx-whisper-base.en`, sha256 `475bc705…1542` (first download) | MIT (OpenAI Whisper) | No | Usable |
| Bangla ASR | `sherpa-onnx-whisper-small` | MIT (OpenAI Whisper) | Yes, weak in small sizes | Usable; quality not measured |
| English TTS | `sherpa-onnx-pocket-tts-int8-2026-01-26`, sha256 `f4da7c7b…7293` (published digest) | Weights CC-BY-4.0 (Kyutai Pocket TTS); ONNX export code Apache-2.0 | No | Usable; attribution required |
| English voice prompt | `test_wavs/bria.wav` from that package (Kyutai delayed-streams-modeling audio) | Not yet checked | n/a | **Experimental until its licence is confirmed** |
| (not used) | `kokoro-int8-en-v0_19` | Apache-2.0 (Kokoro-82M) | No | Silent in sherpa-onnx 2.x: no espeak-ng and no lexicon in this package |
| Bangla TTS | `vits-coqui-bn-custom_female` | Coqui registry says "Apache 2.0", source repo is MIT; training data (IITM) has no stated license | Yes | **Experimental. Not for release until IITM dataset terms are confirmed** |
| Speech-to-speech | LiquidAI/LFM3-Audio-2B GGUF | LFM Open License v1.0, free commercial use only under US$10M annual revenue | No (voice chat English only) | Not integrated; experimental |

Excluded: Meta MMS Bengali TTS (CC-BY-NC-4.0, non-commercial); LFM2.5-Audio-1.5B (deprecated by Liquid; needs an unmerged llama.cpp PR). Not yet checked against their own model cards: Parakeet, Canary, Piper, Matcha, KittenTTS, Pocket TTS, MiniCPM-o 4.5, DeepFilterNet3, RNNoise.
