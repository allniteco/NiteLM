# UI-01 physical-device performance baseline

## Device and build

OnePlus Nord CE5 (CPH2719), Android API 36, 1080 × 2392 px, density 480 dpi. The foreground home display sample reported mode 2 at **90 Hz**, approximately 11.11 ms per refresh. A separate display sample during setup reported 120 Hz. Display mode was not locked or sampled per frame. Only this handset was attached. The Galaxy A15 was not available.

The debug package `com.allniteco.nitelm.ui01baseline` was built from checkpoint `a3b6e41` using the existing suffix flag. APK SHA-256: `3b96857a2ccbcc4fb8662782dcc35f895b6860ab966e24c5e10f773f38d56c45`. The app had no model installed. Home, empty drawer and keyboard were captured in the device-inherited dark theme. The isolated test instance was then seeded with 40 synthetic conversation titles and set to light for the populated drawer, history and navigation checks.

## Frame timing

Reset the app's `dumpsys gfxinfo` counters before each scenario. Read `dumpsys gfxinfo <package> framestats` after three interaction cycles, or two seconds for the home sample. Use the modern Android jank counter. The frame count describes the whole interval. The detailed per-window buffer retains a limited tail. Screen recording was attempted separately from timing.

| Scenario | Frames | Janky | P50 / P90 / P95 / P99 |
|---|---:|---:|---|
| [Home sample](evidence/home-idle-framestats.txt) | 5 | 5 (100.00%) | 23 / 32 / 32 / 32 ms |
| [Drawer open / close by back](evidence/drawer-framestats.txt) | 211 | 10 (4.74%) | 14 / 18 / 22 / 30 ms |
| [Composer focus / keyboard dismiss](evidence/keyboard-framestats.txt) | 149 | 27 (18.12%) | 23 / 32 / 34 / 40 ms |
| [Drawer → Conversations → back](evidence/navigation-framestats.txt) | 328 | 25 (7.62%) | 12 / 28 / 46 / 89 ms |
| [History scroll](evidence/history-scroll-framestats.txt) | 248 | 10 (4.03%) | 12 / 15 / 17 / 22 ms |

The five-frame home sample is too small for an idle performance conclusion. Keyboard transitions had the highest jank percentage among the interaction samples. Navigation had the longest P99. These debug-build observations warrant controlled repetitions on a release-like test build using frame deadlines and fixed or logged display conditions. [Android rendering metrics](https://developer.android.com/topic/performance/vitals/render).

## Memory

Independent snapshots within the populated-session run. Graphics and heap columns are the app-summary PSS categories. The sequence warmed caches and could reflect retained allocations from prior steps.

| Screen | Total PSS (KiB) | Graphics (KiB) | Java heap (KiB) | Native heap (KiB) |
|---|---:|---:|---:|---:|
| Home | 127,545 | 12,312 | 10,344 | 15,624 |
| Sidebar | 191,844 | 64,092 | 12,296 | 21,856 |
| Conversations | 254,948 | 116,632 | 14,324 | 26,892 |
| Composer + keyboard | 317,013 | 154,284 | 17,484 | 48,344 |

[Memory output](evidence/memory.txt) · [Display mode output](evidence/display.txt).

## Visual evidence

[Home](evidence/home.png) · [Empty drawer](evidence/sidebar.png) · [Focused composer](evidence/keyboard.png) · [Populated drawer](evidence/sidebar-fixture.png) · [History before scroll](evidence/history.png) · [History after scroll](evidence/history-scrolled.png).

The idle composer is 960 × 168 px at x=60 and y=2176 in the clean-home accessibility tree. Its bottom coincides with the start of the 48 px system navigation region. Focusing the composer moves and enlarges it above the IME. In the captured keyboard state the home headline leaves the visible region while the lower suggestions stay above the composer. The phone-width drawer covers the full available app width. The scrolled-history capture shows underlying row content faintly through the upper chrome. No blocked interaction was observed in the retained runs. The ready-model home and messaging while inference is active were outside this no-model device sample.


[Drawer and keyboard clip](evidence/drawer-keyboard.mp4) · [Navigation and history clip](evidence/navigation-history.mp4) · [Recording sample rates](evidence/recording-method.txt).

Android screenrecord could not write to the attempted device locations and the direct encoder stream timed out. The MP4s use sequential ADB screenshots at about 1.6 frames/s with the status area covered, so they show the interaction sequence and settled states. Use the separate frame-stat evidence for timing. Original screenshots retain their system chrome.

## Checks

The isolated debug APK built successfully and passed all 40 JVM unit tests. The custom ADB journey verified that the Conversations destination became visible and the list moved after scrolling. This phase did not run the instrumentation suite or a Macrobenchmark campaign.
