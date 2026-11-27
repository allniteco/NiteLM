# Native inference architecture

Compose observes the existing `NiteViewModel` state. The model repository owns app-private import, inspection, storage and removal. `IntelligenceEngine` exposes a coroutine Flow with phase, text and metrics events. `NativeEngine` adapts that interface to llama.cpp through an ARM64 JNI bridge. Each generation owns a fresh native context and sampler, while the loaded weights can be reused.

The native bridge uses the model's embedded Jinja chat template, disables thinking where the template supports it, and reserves the requested output budget before decoding. Old turns are removed from the prompt until the history fits. Saved conversations are unaffected. Prompt and response bytes cross JNI as UTF-8, and the Kotlin decoder handles token boundaries that split a Unicode character.

A mutex serializes load, generation and unload. Cancellation uses an atomic flag read by the llama.cpp load progress and CPU decode abort callbacks. Model and context lifetimes are explicit. An idle model is unloaded after five minutes. Heavy native operations run on background dispatchers.

Import streams one file through private temporary storage, computes SHA-256, validates GGUF metadata and attempts a native load before atomic rename. Installed entries use content-addressed filenames and private metadata is read from the model on startup. Stale imports are removed at next startup. File selection uses Android's Storage Access Framework.

Use SDK 37, NDK 29.0.14206865, CMake 3.31.6 and a compatible JDK 21 to reproduce this build. CMake fetches the exact llama.cpp commit. Model weights are acquired separately.

For an optional x86-64 development build, pass `-PnitelmDevX86=true`. Its CPU build disables optional AVX, FMA and related instructions. Normal Android builds target ARM64. The runtime source archive SHA-256 is `45fcd82e66d2ead60f6186d03eac4e8e09aed5d4a830201a03a05c30410331ce`.

New sampling preferences follow Qwen's documented text-mode starting values. If an earlier app version saved a temperature or top-p value, the settings reader preserves it. [Qwen model card](https://huggingface.co/Qwen/Qwen3.5-0.8B)

## Repeat native packaging checks on Windows

```powershell
$sdk = Join-Path $env:LOCALAPPDATA 'Android/Sdk'
& "$sdk/build-tools/36.0.0/zipalign.exe" -c -P 16 -v 4 app/build/outputs/apk/debug/app-debug.apk
& "$sdk/build-tools/36.0.0/zipalign.exe" -c -P 16 -v 4 app/build/outputs/apk/release/app-release-unsigned.apk
```

Extract the APK's `lib` entries to a temporary folder and inspect each with NDK `llvm-readelf.exe -lW`. Verify 16 KB alignment for all LOAD segments and that a partially aligned RELRO end shares no page with subsequent writable data. The checked APKs contained `libnitelm_native.so` and the transitive AndroidX graphics library. [Android native page-size guide](https://developer.android.com/guide/practices/page-sizes)
