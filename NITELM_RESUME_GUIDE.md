# NiteLM resume guide

**Status: commercial development suspended.** Use an isolated research checkout. The archive is a local backup of source, Git history and research evidence. It does not contain signing keys, account sessions, installed user data or a self-contained Android SDK and Gradle package cache.

## Verify and restore

1. In the archive directory, compute `Get-FileHash .\NiteLM-research.zip -Algorithm SHA256` and compare it with `NiteLM-research.zip.sha256`. Verify member hashes with `python .\archive_verify.py .\NiteLM-research.zip`.
2. Extract to a new, empty directory using a ZIP64-capable tool. The checkout is under `project/`. It includes the working tree and Git objects, refs, index, and reflogs. Local Git configuration, hooks and credentials were left out. Initialize local configuration only if Git requires it. Retain the original archive unchanged.
3. Open PowerShell in the restored `project/` and run `git fsck --full`, `git log --all --oneline`, and `git status --short`. Compare the baseline status and HEAD with the archive's `verification/` records. A portable Git bundle is also available under `verification/`. The bundle carries committed history; use the restored project for uncommitted, deleted and untracked work.
4. Use `MANIFEST.json` to locate evidence, native source, app packages, model artifacts and the prior snapshots. The model archive includes experimental and partial files. Import only the verified reference 0.8B, whose SHA-256 is `bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517`. Never use a file marked partial or corrupt for inference.

## Reproduce the development build

1. Install JDK 21, Android SDK Platform 37, Android NDK 29.0.14206865, and CMake 3.31.6 with Ninja. Point Android Studio at your SDK. Create a fresh machine-local `local.properties` if Android Studio does not generate it. If CMake is installed externally, set `cmake.dir` to that installation. Keep Gradle and account credentials out of the project.
2. Use the checked-in Gradle wrapper. The archive's native source file is `build-inputs/runtime.tar.gz`. Its SHA-256 must be `45fcd82e66d2ead60f6186d03eac4e8e09aed5d4a830201a03a05c30410331ce`. The following command uses the local archive with the restored toolchain. Add `--offline` once the Gradle wrapper and dependency cache are populated.

```powershell
$native = (Resolve-Path ..\build-inputs\runtime.tar.gz).Path
.\gradlew.bat "-PnitelmLlamaArchive=$native" :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:lintRelease
```

3. With no migration flags, the package is `com.allniteco.nitelm`. Add `-PnitelmDeviceTestSuffix=restoreqa` to isolate driver installs. For emulator ABI work add `-PnitelmDevX86=true`. Benchmarks that explicitly protect their QA package need the suffix documented in the relevant phase report. Do not install a release candidate over a production app for research.
4. The optional NiteScan release uses `-PniteScanVersionCode=<laboratory-code>` for an unsigned lab AAB. Code 43 is historical lab evidence. Do not treat it as an approved release version. Follow [the manual release handoff](docs/PHASE_08_RELEASE.md) only after reopening commercial qualification.

## Restart criteria

Read the [final research report](NITELM_FINAL_RESEARCH_REPORT.md) and the final phase checkpoints. New work should begin from an explicit scope, qualified fixtures and documented success criteria. An unsigned build or archive integrity check does not constitute release approval.
