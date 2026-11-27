# Model provenance

| Field | Reference artifact |
| --- | --- |
| Original publisher | Qwen team |
| Quantization publisher | Unsloth |
| Original model | Qwen3.5-0.8B, approximately 800 million parameters |
| Source revision | `6ab461498e2023f6e3c1baea90a8f0fe38ab64d0` |
| Filename | `Qwen3.5-0.8B-Q4_K_M.gguf` |
| Exact size | 532,517,120 bytes |
| SHA-256 | `bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517` |
| Model architecture | Qwen3.5, llama.cpp architecture identifier `qwen35` |
| Quantization | GGUF Q4_K_M |
| License | Apache 2.0. Retain the license and upstream attributions for any distribution. |
| Runtime baseline | llama.cpp `8e23278c7c36f4429fb237467d50e2935a91e655`, MIT |
| NiteLM capability | Local ARM64 CPU text chat using the GGUF chat template with thinking disabled |
| Limitations | No vision projector, tool execution, audio, GPU acceleration or hosted inference |

The Hugging Face repository API reports the artifact size, immutable revision and SHA-256 in the LFS pointer. The Qwen publisher identifies the original model as Apache 2.0. A checksum confirms artifact identity and integrity. The importer separately checks the header, architecture and runtime load.

[Unsloth revision](https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/tree/6ab461498e2023f6e3c1baea90a8f0fe38ab64d0) · [Qwen model card](https://huggingface.co/Qwen/Qwen3.5-0.8B) · [Pinned llama.cpp source](https://github.com/ggml-org/llama.cpp/tree/8e23278c7c36f4429fb237467d50e2935a91e655)
