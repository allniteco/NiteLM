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
