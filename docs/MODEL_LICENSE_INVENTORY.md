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

## Popular models in the store (2026-12-26)

33 models besides Qwen3.5. On 2026-12-26 each link was requested and answered with the pinned size and a GGUF header, without an
account. **Two have been run in NiteLM**, on the CPH2719 on 2026-12-26: Gemma 3 270M and SmolLM2 135M each downloaded, passed the
checksum, loaded in about 4 s and answered two short questions (Gemma correctly; SmolLM2 got a follow-up wrong). That is a start-up
check, not a quality check, and the other 31 have not been run on a phone.

On 2026-12-26 the owner decided that the public build lists all of them, and the Hugging Face search, with clear labels: the
store says "Not tested yet" and shows the licence and a warning before downloading. `PRODUCTION_MODEL_GATE` was removed for this.
NiteLM links to the files; it does not redistribute them.

`ModelFamilyTest` on an Android 15 emulator (x86_64 build, 4 threads, greedy, 2026-12-26) took these through import, header check,
load and two turns of chat, with no chat marks in the answers: SmolLM2 135M (llama), Gemma 3 270M (gemma3), LFM2.5 350M (lfm2),
Granite 4.0 350M (granite) and ERNIE 4.5 0.3B (ernie4_5). All five named Paris; three of five got the follow-up about Japan right.
That shows the families run, not how fast they are on a phone. Every other family in `ModelRepository.architectures` is untested.

These terms are not open-source licences. By listing the models the owner accepts them: Gemma Terms of Use,
the Llama Community Licences (they ask for a visible "Built with Llama") and the LFM Open License (commercial use is free only
under US$10M annual revenue).

| Model | Files | Made by | License |
| --- | --- | --- | --- |
| Qwen3 0.6B | [unsloth/Qwen3-0.6B-GGUF](https://huggingface.co/unsloth/Qwen3-0.6B-GGUF/tree/50968a4468ef4233ed78cd7c3de230dd1d61a56b) | Qwen | Apache-2.0 |
| Qwen3 1.7B | [unsloth/Qwen3-1.7B-GGUF](https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/tree/d7f544eead698dbd1f15126ef60b45a1e1933222) | Qwen | Apache-2.0 |
| Qwen3 4B 2507 | [unsloth/Qwen3-4B-Instruct-2507-GGUF](https://huggingface.co/unsloth/Qwen3-4B-Instruct-2507-GGUF/tree/a06e946bb6b655725eafa393f4a9745d460374c9) | Qwen | Apache-2.0 |
| Qwen3 8B | [unsloth/Qwen3-8B-GGUF](https://huggingface.co/unsloth/Qwen3-8B-GGUF/tree/a6adef130ffb23ddaf1a62fec9dced968c9bc482) | Qwen | Apache-2.0 |
| Qwen2.5 0.5B | [Qwen/Qwen2.5-0.5B-Instruct-GGUF](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/tree/9217f5db79a29953eb74d5343926648285ec7e67) | Qwen | Apache-2.0 |
| Qwen2.5 1.5B | [Qwen/Qwen2.5-1.5B-Instruct-GGUF](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/tree/91cad51170dc346986eccefdc2dd33a9da36ead9) | Qwen | Apache-2.0 |
| Qwen2.5 Coder 1.5B | [bartowski/Qwen2.5-Coder-1.5B-Instruct-GGUF](https://huggingface.co/bartowski/Qwen2.5-Coder-1.5B-Instruct-GGUF/tree/1af47f78b1f9b0c242fabe43f7a365d5a67f3207) | Qwen | Apache-2.0 |
| Llama 3.2 1B | [unsloth/Llama-3.2-1B-Instruct-GGUF](https://huggingface.co/unsloth/Llama-3.2-1B-Instruct-GGUF/tree/b69aef112e9f895e6f98d7ae0949f72ff09aa401) | Meta | Llama 3.2 Community License |
| Llama 3.2 3B | [unsloth/Llama-3.2-3B-Instruct-GGUF](https://huggingface.co/unsloth/Llama-3.2-3B-Instruct-GGUF/tree/e7d0997e49c9cb00d88b4c1a6a16aa894b0bbc31) | Meta | Llama 3.2 Community License |
| Llama 3.1 8B | [bartowski/Meta-Llama-3.1-8B-Instruct-GGUF](https://huggingface.co/bartowski/Meta-Llama-3.1-8B-Instruct-GGUF/tree/bf5b95e96dac0462e2a09145ec66cae9a3f12067) | Meta | Llama 3.1 Community License |
| Gemma 4 E2B | [unsloth/gemma-4-E2B-it-GGUF](https://huggingface.co/unsloth/gemma-4-E2B-it-GGUF/tree/0314792d7f1f7e229411f620751375812bb9faf2) | Google | Apache-2.0 |
| Gemma 4 E4B | [unsloth/gemma-4-E4B-it-GGUF](https://huggingface.co/unsloth/gemma-4-E4B-it-GGUF/tree/bfc15c382204943c3a8fff0c750b94ae2364d7a3) | Google | Apache-2.0 |
| Gemma 3 270M | [unsloth/gemma-3-270m-it-GGUF](https://huggingface.co/unsloth/gemma-3-270m-it-GGUF/tree/c90975dbd40c0c7b275fefaae758c3415c906238) | Google | Gemma Terms of Use |
| Gemma 3 1B | [unsloth/gemma-3-1b-it-GGUF](https://huggingface.co/unsloth/gemma-3-1b-it-GGUF/tree/f0b45be0aac41bd6a100a4b5734cad5f67255bfb) | Google | Gemma Terms of Use |
| Gemma 3 4B | [unsloth/gemma-3-4b-it-GGUF](https://huggingface.co/unsloth/gemma-3-4b-it-GGUF/tree/5a3566e716d80f709ed7b79817eaf7733d2a1fce) | Google | Gemma Terms of Use |
| Phi-4 mini | [unsloth/Phi-4-mini-instruct-GGUF](https://huggingface.co/unsloth/Phi-4-mini-instruct-GGUF/tree/78eb92a46fc37e6b524df991ed9aca9bc6aa7b80) | Microsoft | MIT |
| Ministral 3 3B | [unsloth/Ministral-3-3B-Instruct-2512-GGUF](https://huggingface.co/unsloth/Ministral-3-3B-Instruct-2512-GGUF/tree/7564922f37fa5bbb62b87f09a55c12f1f91d7a6a) | Mistral AI | Apache-2.0 |
| Ministral 3 8B | [unsloth/Ministral-3-8B-Instruct-2512-GGUF](https://huggingface.co/unsloth/Ministral-3-8B-Instruct-2512-GGUF/tree/3731507ec3e867db16d620f73e14d689125758f4) | Mistral AI | Apache-2.0 |
| Mistral 7B v0.3 | [bartowski/Mistral-7B-Instruct-v0.3-GGUF](https://huggingface.co/bartowski/Mistral-7B-Instruct-v0.3-GGUF/tree/61fd4167fff3ab01ee1cfe0da183fa27a944db48) | Mistral AI | Apache-2.0 |
| DeepSeek R1 1.5B | [unsloth/DeepSeek-R1-Distill-Qwen-1.5B-GGUF](https://huggingface.co/unsloth/DeepSeek-R1-Distill-Qwen-1.5B-GGUF/tree/3cb4d15544a2a5e07439592b9a0965b6445fbd34) | DeepSeek | MIT |
| DeepSeek R1 8B | [unsloth/DeepSeek-R1-0528-Qwen3-8B-GGUF](https://huggingface.co/unsloth/DeepSeek-R1-0528-Qwen3-8B-GGUF/tree/eb48357c179d34dbf515983f798dfb8752a0f261) | DeepSeek | MIT |
| SmolLM2 135M | [unsloth/SmolLM2-135M-Instruct-GGUF](https://huggingface.co/unsloth/SmolLM2-135M-Instruct-GGUF/tree/9e6855bc4be717fca1ef21360a1db4b29d5c559a) | Hugging Face | Apache-2.0 |
| SmolLM2 360M | [bartowski/SmolLM2-360M-Instruct-GGUF](https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/tree/7be6f65f1db715fe5dc5a4634c0d459b4eed42ec) | Hugging Face | Apache-2.0 |
| SmolLM2 1.7B | [bartowski/SmolLM2-1.7B-Instruct-GGUF](https://huggingface.co/bartowski/SmolLM2-1.7B-Instruct-GGUF/tree/1f03464768bfcc0319fc50da8ff5fb20b6417ba2) | Hugging Face | Apache-2.0 |
| SmolLM3 3B | [unsloth/SmolLM3-3B-GGUF](https://huggingface.co/unsloth/SmolLM3-3B-GGUF/tree/a7bc17204c8a326d6bd6e466e076959eddae2025) | Hugging Face | Apache-2.0 |
| Granite 4.0 1B | [ibm-granite/granite-4.0-1b-GGUF](https://huggingface.co/ibm-granite/granite-4.0-1b-GGUF/tree/638f3dd95f5183fadecdc7b57064b5f7eb6f8b87) | IBM | Apache-2.0 |
| Granite 4.2 3B | [ibm-granite/granite-4.2-3b-GGUF](https://huggingface.co/ibm-granite/granite-4.2-3b-GGUF/tree/c40945d71cd90f249a56985e8155551a9188dc30) | IBM | Apache-2.0 |
| Granite 4.2 8B | [ibm-granite/granite-4.2-8b-GGUF](https://huggingface.co/ibm-granite/granite-4.2-8b-GGUF/tree/40810e10af3567962da08f06a982d795f4238bd5) | IBM | Apache-2.0 |
| LFM2.5 350M | [LiquidAI/LFM2.5-350M-GGUF](https://huggingface.co/LiquidAI/LFM2.5-350M-GGUF/tree/657e078c94084481950a2d555a941481f715536b) | Liquid AI | LFM Open License v1.0 |
| LFM2.5 1.2B | [LiquidAI/LFM2.5-1.2B-Instruct-GGUF](https://huggingface.co/LiquidAI/LFM2.5-1.2B-Instruct-GGUF/tree/8ed288026e23958ad9dfa92d53ed773a8eee7125) | Liquid AI | LFM Open License v1.0 |
| LFM3 1.7B | [LiquidAI/LFM3-1.7B-GGUF](https://huggingface.co/LiquidAI/LFM3-1.7B-GGUF/tree/cd0c74c575b5c416f3011b5b4c298077f26ca8c2) | Liquid AI | LFM Open License v1.0 |
| Ornith 1.5 9B | [ornith-ai/Ornith-1.5-9B-GGUF](https://huggingface.co/ornith-ai/Ornith-1.5-9B-GGUF/tree/abdd624b12ebf020b767fff532ff44fe552b28c3) | Ornith AI | MIT |
| TinyLlama 1.1B | [TheBloke/TinyLlama-1.1B-Chat-v1.0-GGUF](https://huggingface.co/TheBloke/TinyLlama-1.1B-Chat-v1.0-GGUF/tree/52e7645ba7c309695bec7ac98f4f005b139cf465) | TinyLlama | Apache-2.0 |

Left out: Qwen2.5 3B and Qwen2.5 Coder 3B (research licence, no commercial use).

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
