# UI-03 keyboard root-cause analysis

UI-02 measured IME progress from current, animation-source and animation-target insets. The outer composer changed its horizontal margin and the editor changed its side and bottom padding throughout the same animation. The empty body was also measured inside the shrinking IME-safe viewport. This coupled keyboard movement to width, height, editor placement, and the viewport. These layout paths were visible in the source. Exact Compose recomposition counts and allocations were outside the tracing available here.

| Experiment | Isolated change | Result |
|---|---|---|
| A | UI-02 checkpoint, ten rounds | 25.42% pooled. The per-round series fell from 57.00% to 16.03% as the session warmed. |
| B | Fixed outer margin and editor padding in the UI-02 layout, ten rounds | 11.55% pooled. P95 improved from A's 34–73 ms to 22–48 ms. B provided the strongest evidence for stable geometry. |
| C | Bypass Haze while the IME is present | Empty Chat already had no Haze. The first three rounds looked similar to A's first three. In four populated-chat rounds, bypassing Haze yielded 41.70% versus 49.42% for A, with overlapping and variable P95. This is a candidate for separately profiled populated-chat work. |
| D | Share the inset progress calculation within each padding object, preserving the per-frame resizing, ten rounds | 26.67% pooled, similar to A. Reducing repeated inset calculations alone did not materially help. |

UI-03 uses stable home dimensions and platform-driven bottom placement. It preserves the established populated-chat behavior and omits the C and D experimental changes. The first UI-03 LTR build had 12.91% pooled jank. After a text-direction-only correction, the final APK measured 12.72% pooled jank. Four of its ten rounds were below 10%.

## Perfetto attribution

Four focus/dismiss pairs were sampled after four warm-up pairs per package, with FrameTimeline plus Android view, graphics, window-manager and scheduling traces. Process IDs were mapped from the app and input-window layers in each trace. The keyboard animation leash is accounted separately from the keyboard app. The 9-second traces and gfxinfo have different timing windows, units and classifiers.

| Trace measure | UI-02 sample | UI-03 sample |
|---|---:|---:|
| NiteLM app main-thread doFrame median | 12.334 ms | 7.316 ms |
| NiteLM doFrame P95 | 30.753 ms | 25.530 ms |
| NiteLM actual timeline slices tagged App Deadline Missed, including combined tags | 72 / 157 | 38 / 190 |
| Keyboard window slices tagged App Deadline Missed | 7 / 7 | 6 / 7 |
| Keyboard animation-leash slices tagged App Deadline Missed | 48 / 138 | 22 / 172 |
| SurfaceFlinger CPU deadline miss | 1 / 236 | 1 / 269 |

NiteLM's main-thread timings and A/B results link substantial work to the previous geometry changes. Buffer stuffing remained common and increased in absolute slices, from 124 to 156 app slices when combined tags are included. The IME window also missed deadlines in this capture, and its small sample cannot isolate the relative cost of keyboard rendering and window animation. Generic platform measure/layout spans were present, but they do not attribute individual Compose passes or allocations. Each test covered one handset and debug builds. No causal conclusion is drawn about the remaining system or GPU contribution. [Perfetto FrameTimeline documentation](https://perfetto.dev/docs/data-sources/frametimeline).

[UI-02 scoped trace summary](evidence/A/perfetto-summary.json) · [UI-03 scoped trace summary](evidence/final/perfetto-summary.json) · [Full benchmark comparison](UI03_PERFORMANCE_COMPARISON.md).
