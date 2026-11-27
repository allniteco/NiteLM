# Physical-device verification

The connected device is a OnePlus Nord CE5, CPH2719, running Android 16 with an ARM64 userspace and 4,096-byte pages. ADB reported 7,653,672 KiB total RAM and approximately 84 GiB free on the data partition during the audit. The Samsung SM-A155M was unavailable.

Before Phase 2, all three existing device instrumentation tests ran on the OnePlus. Phase 1 debug assembly and all eight JVM tests passed. Baseline lint reported one failure for the unqualified API 27 navigation-bar attribute. Phase 2 moves it to a version-qualified resource.

The new instrumentation harness stages the verified model outside app user data, runs model management and inference in an isolated test directory, and saves structured results. It uses a file URI to exercise the repository. A separate UI run is needed to verify the Storage Access Framework document picker.


## Phase 2 device checks

- Installed the ARM64 debug and instrumentation APKs over the existing package using ADB.
- The three existing package and Compose navigation tests passed on CPH2719.
- Ran an isolated native lifecycle test with airplane mode enabled, Wi-Fi disabled and Android reporting no active default network. The fixture validated import, duplicate rejection, activation, unloading, removal, UTF-8 output, cancellation and generation after cancellation.
- Nine genuine generations completed. Two requests cancelled. One stopped after streaming part of its response and the other stopped as prompt evaluation was starting.
- Used Android DocumentsUI to select and import the file from internal storage, activated it in Installed Models and sent a test prompt through the Compose composer. The UI rendered `OK` and showed Completed. The offline instrumentation run independently establishes network independence.
- Restored the original airplane mode and Wi-Fi settings. No other phone or 16 KB emulator was connected for a runtime check.

The later native stress fixture passed 100 additional generation cycles, 20 additional multi-turn runs, 20 additional cancellations, and 10 additional load/unload cycles on CPH2719. No cycles in those four groups failed or were skipped. This workload exercised the native engine directly. Equivalent repeated navigation, theme switching, and background or foreground stress sequences remain unverified.

The final offline run produced 16 request records in `PHASE_2_FINAL_OFFLINE_RAW.json`, including the four-thread comparison prompt, project-code retrieval, and cancellation after a delay during prompt evaluation.

The final debug build passed five device regression tests. They covered package identity, settings and mode navigation, repository rejection and cleanup, and native initialization with invalid weights. The mode-selector test now uses its accessibility label and works with existing saved mode settings. A final chat in the installed build rendered the expected `OK` response.

## 16 KB development emulator

The SDK's x86-64 Android 37.1 test image reported `getconf PAGE_SIZE = 16384`. Android killed the first instrumentation and foreground attempts under guest memory pressure. With 6 GiB configured, the native initialization test and full real-model lifecycle fixture both passed. The fixture ran in 116.307 seconds and recorded 14 completed generations and two cancellations. It returned `OK` for the one-word prompt and `MARBLE` for the context test.

The x86-64 fixture validates native execution on 16 KB pages in that emulator. ARM64 16 KB page alignment was validated statically. The connected ARM64 phone reports 4 KB pages.
