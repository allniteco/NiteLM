# Phase 1 engineering handoff

## Design source and decisions

The provided NiteMind screenshots are reference concepts, several are duplicate alternatives. Chosen direction: white/light-blue surfaces, large headings, compact icon actions, rounded geometry, chat-centric navigation, no permanent tab bar. The supplied NiteLM SVG overrides all inconsistent old logos. The black/white monogram remains unmodified in the original SVG; its launcher vector uses a 0.66 scale on a black adaptive background, placing the artwork within the central mask-safe region. UI marks use the original geometry. The app uses the actual system clock rather than drawing a fake 08:18 status bar.

RapidMRT's `ContinuousRoundedShape.kt` and `Type.kt` are adapted from the user-provided archive; other UI and domain components are independent. No NFC, transit, ad, billing or legacy scanner logic is copied. Glass-like tinted surfaces use inexpensive opaque fills instead of real-time blur. Dependency versions follow the supplied reference configuration, but Android sync is not verified. The new application ID is independent of prior NiteScan installations.

## Route inventory

| Route | State in source |
|---|---|
| Chat / home / generation | Implemented against scripted debug engine |
| History | Local search and project filters |
| Branches | Local branch list, conversation actions, share/export text |
| Focus | Reduced chrome conversation |
| Models | Illustrative candidate catalog, filters |
| Details | Candidate metadata and variant selection; disabled download |
| Installed | Accurate empty state |
| Downloads | Empty state + filters and storage capacity |
| Recommend | Actual device data and suggested first test candidate (not certified) |
| Intelligence | Persisted mode, execution location status and navigation |
| Hardware | Actual accessible RAM, CPU count, storage, battery |
| Configuration | Persisted inference preferences, not yet consumed by runtime |
| Benchmarks | Not-measured state |
| Import | Android document picker; no model parsing or copying |
| Settings | Navigation |
| Appearance | Four themes, reduced optional motion |
| Accessibility | Text size, English only |
| Privacy | Local data controls, clear restrictions |
| Storage | Capacity and conversation deletion |
| About | Version, branding, dependency names |
| Projects | Local project filters and names |
| Tools | Attachment/tools sheet, future tools route |
| Knowledge | Clearly labeled future workspace |
| Voice | Clearly labeled future workspace |
| Vision | Clearly labeled future workspace |
| Research | Clearly labeled future workspace |

## Verification performed in this environment

- Standalone Kotlin compilation of `Domain.kt` and smoke runner, using installed Kotlin/JVM and coroutines: PASS.
- Smoke runner: 11 checks for unique catalog IDs, filters, title creation, branches, scripted streaming and termination, unavailable engine behavior: PASS.
- Kotlin PSI syntax parse across project `.kt` and `.kts` files: PASS, zero syntax errors (syntax only, not Android type checking).
- Android Gradle build: BLOCKED at Gradle distribution download (`UnknownHostException: services.gradle.org`). Android SDK also not installed in this environment. This is not a successful Android build.
- JUnit and Compose instrumentation test source supplied; Gradle execution, device tests, lint, UI screenshot comparison and APK installation remain pending.

## Device verification gates

Run debug build, JVM unit tests, lint and connected UI tests. On a low-memory and a higher-memory Android device: inspect all routes, check back navigation, verify process restart and theme persistence, exercise typing with keyboard, stop generation, branch, delete and share, enlarge text and enable TalkBack, verify no internet permission, measure startup/frame timing and inspect launcher icon on circle/squircle masks. Check Android 8/9 compatibility and recent Android edge-to-edge behavior. Verify release cannot generate scripted responses. No measured performance or compatibility claims are made yet.

## Phase 2 integration seams

`core/Domain.kt` defines `IntelligenceEngine`, `GenerationRequest`, `GenerationEvent`, `ModelCandidate`, `Mode` and the demo catalog. `core/NiteViewModel.kt` manages UI state and local persistence. `core/LocalStore.kt` stores conversations/preferences. `ui/` contains design tokens, shell and screens. Replace the preview implementation with a native inference adapter, extend events for model lifecycle and real tool activity, and migrate the candidate catalog to signed versioned metadata. Keep network downloads explicitly authorized and never add secrets to the app.
