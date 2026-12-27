# Upstream notices

- llama.cpp and ggml are included from the MIT-licensed pinned llama.cpp archive. Keep the copyright and license text in `LLAMA_CPP_LICENSE.txt`.
- The upstream archive includes vendor notices for its bundled sources. The common template implementation uses nlohmann JSON. Its MIT license is retained as `NLOHMANN_JSON_LICENSE.txt`. Picture reading adds xxHash (BSD 2-Clause) and rotate-bits (MIT), in `app/src/main/assets/licenses/PICTURE_LICENSES.txt`, and the public-domain stb_image, miniaudio, SHA-1, SHA-256 and subprocess.h. Keep the other notices in the pinned source archive with any redistribution of those sources.
- Qwen3.5-0.8B and the reference GGUF are distributed under Apache 2.0. Retain `QWEN_LICENSE.txt`, the provenance record, and publisher attributions when distributing weights.
- The model store links to models under other terms, listed in [the license inventory](MODEL_LICENSE_INVENTORY.md). None is bundled.
- The ideas of files, workspaces, memories, saved prompts and small tools were inspired by AnythingLLM. No AnythingLLM code is used: its mobile app is GPL-3.0.
- The makers' marks in the model store are from [Lobe Icons](https://github.com/lobehub/lobe-icons) (MIT, copyright 2023 LobeHub; text in `app/src/main/assets/licenses/LOBE_ICONS_LICENSE.txt`). The logos remain trademarks of their owners and are used only to identify who made a model.
- This project continues to use the existing Kotlin, AndroidX and Jetpack Compose dependencies. The packaged runtime does not require a network permission or an API key.

- Debug builds only (NiteLM Live): sherpa-onnx 2.0.3 (Apache-2.0, k2-fsa) and the ONNX Runtime it bundles (MIT, Microsoft), from the official release AAR pinned by SHA-256 in `app/build.gradle.kts`. Add their license texts here before Live ships in a release build.

[Pinned llama.cpp source and licenses](https://github.com/ggml-org/llama.cpp/tree/8e23278c7c36f4429fb237467d50e2935a91e655/licenses) · [Qwen license](https://huggingface.co/Qwen/Qwen3.5-0.8B/blob/main/LICENSE)
