# NiteLM UI transformation

## Recovery checkpoint

The pre-change working tree and Git metadata are archived in the sibling directory `NiteLM-UI-baseline-53c41847f`. The archive contains 1,431 hash-verified source and Git entries and the captured Git status. Its SHA-256 is `df83eab4aa29bc034a81457d4c72390eaebbfdaec3b63776cfed8a6f6f63d47c`. Restore the archive to a separate directory and compare its recorded status before editing.

The UI direction uses NiteLM’s own slate and indigo palette, tonal panels, rounded-square chrome, and a separate visual identity. Baseline evidence and published versions are outside the UI edits.

## Coverage and next checkpoint

| Area | Current scope | Validation remaining |
| --- | --- | --- |
| Launch, onboarding, empty chat | Shared palette and panels. Home lighting remains in place. | Splash to first frame, onboarding, empty and ready states on device. |
| Chat, Focus, composer, Markdown, code, actions | Updated shared palette, top title and composer surface. Existing reviewed-output path. | Long messages, code, IME transitions, low storage, and retry/continuation on device. |
| Drawer, History, Projects, Branches | Themed drawer, shared panels, low-memory edge fade. | Slow, fast, reversed and cancelled swipes, search, bookmarks, TalkBack and narrow layouts. |
| Model Store, Details, Installed, Downloads, Recommendations, Import | Shared theme and top chrome. | Download progress, paused, error, empty, corruption and offline states on device. |
| Intelligence, Hardware, Configuration, Benchmarks | Shared theme and top chrome. | Interaction and layout review with large text and reduced motion. |
| Settings, Personalization, Appearance, Accessibility, Storage, About | Shared theme and panel hierarchy. | Light/dark appearance, font scaling, TalkBack, navigation and saved preferences. |
| Privacy, reporting, licenses, legacy document and vault recovery | Shared theme. Existing dialogs and integration code. | Live report confirmation and synthetic signed recovery in an approved test environment. |
| Gestures, sheets, navigation, notifications | Existing gesture and notification infrastructure. Fixed the reduced-motion cancellation path and added a gradient fallback for older and Android low-RAM devices. | Full device interaction audit, before/after capture and matched performance traces. |

The ARM64 phone is visible to ADB. No device UI run or screenshot capture occurred in this checkpoint. Neither frame latency, startup, memory nor gesture responsiveness has been measured for these changes.

## Build and accessibility checks

- Offline Gradle run passed 38 JVM tests, debug and release lint, and release bundle generation. Bundletool validated the unsigned ARM64 AAB as `com.allniteco.nitescan`, version 1.0.0, versionCode 3, which was the existing project value. The debug ID and namespace were preserved.
- Calculated contrast for ten solid foreground/background token pairs across light and dark themes. The range was 6.56:1 to 16.32:1. This check does not cover composited transparency, accessibility focus order, or rendered-device contrast.
- Installing a changed APK requires a signature. The request also prohibits signing, so the device validation checkpoint remains open.

## UI-04 reference parity pass (2026-12-07)

Direction change requested by the owner: the installed ChatGPT Android app (1.2026.328) is now the visual and interaction reference. NiteLM keeps its name, logo, copy, safety disclosures and all behaviour. No third-party assets, fonts or icons were copied; icons stay in the in-house `NiteIcons` line set.

Measured on the CPH2719 (1080x2392, 480 dpi) with `uiautomator` dumps and pixel sampling, then applied:

| Token | Dark | Light |
| --- | --- | --- |
| Background | #000000 | #F9F9F9 |
| Chrome, panels, user bubble | #303030, border #4F4F4F | #FFFFFF (bubble #F4F4F4), border #E5E5E5 |
| Selected dock pill / drawer row | #1F1F1F | #EDEDED |
| Secondary text | #AFAFAF | #6B6B6B (reference #8F8F8F fails 4.5:1) |
| Primary | white (monochrome) | #0D0D0D |

- Type: body 17/26, row titles 17, headers 17 SemiBold, greeting 20/28, drawer destinations 26.
- Header: 44 dp chrome circles in 48 dp targets, 68 dp header, grouped right-hand capsule (new + manage), no chat title.
- Composer: centred hint while the keyboard is down, send button only when there is text or a generation to stop.
- Messages: right-aligned 24 dp user bubble (long press for actions), full-width replies with copy/share/regenerate/more row; the "NiteLM · AI-generated" label stays on every reply.
- Drawer: 16 dp margins, rows without overflow icons (long press manages), section headers 17 SemiBold, 48 dp New chat pill.
- Settings: 28 dp bordered panels, 54 dp rows, small grey chevrons, filled pill text fields, plain section labels.
- Home dock: icon-only tabs with 70x46 dp selected pill; `NavigationTest` now finds tabs by content description.

Verification: `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug` passed (40 unit tests, no new lint findings). `NavigationTest` passed 12/12 on the phone (`-PnitelmDeviceTestSuffix=ui04parity`). Side-by-side captures matched header, composer, dock, drawer and settings geometry to within a few pixels in dark and light. Cold start (debug, 3 runs, clean install): 1.28–1.31 s vs 1.35–1.41 s for `ui03home`. Chat scroll plus drawer open/close on the debug build: 268 frames, 4.5% janky, p90 15 ms, p95 21 ms (no matched baseline).

Open: the `uicheck` install keeps the splash for about 10 s because `MainActivity` waits for `state.ready` (pre-existing, not UI code). Not checked: TalkBack pass, font scale 200%, tablets, release build performance, full `connectedDebugAndroidTest`.

### UI-04b drawer blur, transitions and edges (2026-12-07)

Recorded the reference at 10x animator scale (screenrecord is blocked on ColorOS, so burst screencaps): its drawer is not a sliding sheet. A tap or a ~24 dp drag opens it; the whole app behind blurs heavily in place under a horizontal wash, then the drawer content fades in from a soft blur while settling 40 dp sideways. It has no frosted bars: the top only fades the status bar, and the bottom composer is opaque, with messages fading out over 40 dp from its top edge. In the page transitions only the top page moves: it slides in an eighth of the width going forward, and slides back out on back, while both pages cross-fade.

- `ModalNavigationDrawer` was replaced by an overlay driven by one progress value: 350 ms to open and 220 ms to close, snapping under reduced motion. The background reaches full blur (`BlurEffect`, 32 dp) at 60% progress. The wash is white 15→8→5% in dark and black 10→4→0% in light, mirrored in RTL. The drawer content runs alpha, 16 dp→0 blur and 40 dp→0 offset. Below API 31 or on low-RAM devices, a 94% background scrim replaces the blur.
- The "NiteLM" title and the close button were removed from the drawer top; back, the system dismiss action and a tap outside the drawer all close it. The background is hidden from accessibility while it is open.
- The drag is threshold-based and direction-aware, so a reversed drag restores the starting state; the `NavigationTest` drawer asserts now use `assertDoesNotExist`.
- The Haze frosted header, composer and drawer were removed along with the now unused `dev.chrisbanes.haze` dependency.

Verification: the fast check passed (40 unit tests). `NavigationTest` passed 12/12 on the phone. Open/close bursts of NiteLM in light theme show the same order as the reference: the background blurs first, then the drawer content sharpens in. Static open frames line up within about 3 dp.

Not checked: the dark-theme drawer on the device (wash values were measured, not compared), TalkBack, frame timing of the blur on the debug build. Filter state ("Bookmarked") now resets when the drawer closes, because the drawer leaves composition.

### UI-04c finger-tracked drawer, one page transition, settings bars (2026-12-07)

Correction to UI-04b: a slow drag held with `input motionevent` shows the reference drawer does follow the finger. The earlier burst sampled too coarsely to see it. Measured from that drag:
- The backdrop is fully blurred after ~30 dp.
- The content trails the finger by ~15% over a ~170 dp travel, fading in from about a quarter of the way.
- Dragging back fades the content first and then unblurs; releasing settles to the nearer state, or follows a fling.

The reference also uses one shared-axis transition for every page, with the header included. Forward, the old page fades out over 90 ms drifting 20 dp; the new page fades in from 40 dp over 300 ms. Back mirrors this. On Settings, the search is a floating 48 dp pill at the bottom with the list fading behind it, there is no dock, and the top fade runs from the screen top to just below the header.

Changes:
- The drawer is driven by an `Animatable` progress (0–1) that tracks the drag 1:1 over 170 dp. On release it settles to the nearer state or follows a fling (>400 dp/s); a tap uses 350/220 ms. The backdrop blur is reached at 20% progress; the content runs alpha, 6 dp→0 blur and an offset of 145 dp→0.
- A single `pageTransition` is shared by the page and the header (title and buttons). The composer and dock fade with the same timing. Reduced motion disables all of it.
- Settings search moved from the top of the list to a floating bottom pill (`OutlinedTextFieldDefaults.DecorationBox`, capsule, 40 dp fade behind it). The home dock now shows on Settings and Models only when they were opened from the dock.
- The top fade is now a linear background→transparent gradient over status bar + header + 24 dp.
- "All conversations" uses a new in-house `NiteIcons.Chats` (two speech bubbles).

Verification: the fast check passed (40 unit tests, 0 failures; lint total unchanged at 59, the only one in the touched files pre-existing). `NavigationTest` passed 12/12 on the phone. Held-drag, Settings→Appearance and back bursts at 10x match the reference sequences. Settings search pill bottom: 2224 px vs the reference's 2218 px.

Not checked: the drawer in light theme after this change, TalkBack, frame timing.
