# UI-02 performance comparison

## Device and protocol

OnePlus Nord CE5 (CPH2719), Android API 36, 1080 × 2392, isolated debug APKs. All timing rounds use a light model-free home and 40 synthetic conversation titles. ADB resets the target package gfxinfo counters per scenario. Each completed round has three open/dismiss cycles for keyboard and drawer, three drawer → history → back cycles, and three bidirectional scroll cycles. Screenshots and memory reads occur outside timing windows. The package must remain foreground. Panel mode and app render rate are captured before and after each run.

The matched checkpoint and UI-02 share the same scenario driver. The historical report used separate dark and light fixtures and a one-direction scroll. Device conditions and IME behavior can also vary. Interpret historical figures as context and use the matched replay to assess changes. The five-frame UI-01 idle sample is excluded.

## Modern Android jank counters

Counts are pooled within each scenario. Parentheses contain janky frames over total frames.

| Scenario | UI-01 original | UI-01 matched | UI-02 existing Haze | UI-02 restrained | UI-02 opaque | UI-02 selected |
|---|---:|---:|---:|---:|---:|---:|
| Keyboard | 18.12% | 58.31% (186/319) | 56.43% (180/319) | 55.86% (181/324) | 59.81% (189/316) | 58.28% (183/314) |
| Navigation | 7.62% | 8.82% (87/986) | 9.87% (96/973) | 9.71% (94/968) | 9.37% (92/982) | 7.94% (79/995) |
| Drawer | 4.74% | 6.02% (36/598) | 6.11% (37/606) | 6.33% (38/600) | 5.38% (33/613) | 4.36% (27/619) |
| History scroll | 4.03% | 3.31% (53/1600) | 2.99% (49/1638) | 3.77% (61/1619) | 3.19% (52/1632) | 3.71% (60/1616) |

| Profile | Scenario | Runs | Jank range by run | P95 by run (ms) |
|---|---|---:|---:|---:|
| UI-01 matched | Keyboard | 3 | 54.13–60.58% | 65–73 |
| UI-01 matched | Navigation | 3 | 8.18–9.17% | 48 |
| UI-01 matched | Drawer | 3 | 5.03–6.63% | 32–36 |
| UI-01 matched | History scroll | 3 | 2.32–4.05% | 15 |
| UI-02 existing Haze | Keyboard | 3 | 53.7–58.88% | 61–77 |
| UI-02 existing Haze | Navigation | 3 | 9.32–10.94% | 44–65 |
| UI-02 existing Haze | Drawer | 3 | 5.39–6.97% | 31–32 |
| UI-02 existing Haze | History scroll | 3 | 2.37–3.5% | 15 |
| UI-02 restrained | Keyboard | 3 | 55.56–56.07% | 65–69 |
| UI-02 restrained | Navigation | 3 | 9.45–10.12% | 53–57 |
| UI-02 restrained | Drawer | 3 | 5.94–6.93% | 29–36 |
| UI-02 restrained | History scroll | 3 | 2.74–5.08% | 15 |
| UI-02 opaque | Keyboard | 3 | 58.65–60.55% | 69–73 |
| UI-02 opaque | Navigation | 3 | 9.01–9.61% | 48–61 |
| UI-02 opaque | Drawer | 3 | 4.9–5.88% | 27–29 |
| UI-02 opaque | History scroll | 3 | 2.56–3.68% | 14–16 |
| UI-02 selected | Keyboard | 3 | 57.14–59.05% | 69–77 |
| UI-02 selected | Navigation | 3 | 7.19–8.46% | 48–65 |
| UI-02 selected | Drawer | 3 | 3.4–4.85% | 25–27 |
| UI-02 selected | History scroll | 3 | 3.3–4.5% | 15 |

## Memory snapshots

Median of available snapshots at each phase. Graphics is the app summary Graphics PSS and total is process PSS, both in KiB. Snapshots are sequential and may contain retained caches. The last snapshot follows the history scroll round.

| Profile | Graphics home / sidebar / history / after scroll | Process PSS home / sidebar / history / after scroll |
|---|---|---|
| UI-01 matched | 23,696 / 69,456 / 127,344 / 46,204 | 131,409 / 188,012 / 265,033 / 181,492 |
| UI-02 existing Haze | 21,704 / 59,240 / 92,524 / 57,352 | 129,444 / 174,088 / 228,951 / 194,138 |
| UI-02 restrained | 21,704 / 60,300 / 92,232 / 43,848 | 128,563 / 174,244 / 221,292 / 183,315 |
| UI-02 opaque | 21,704 / 21,764 / 35,792 / 34,732 | 127,817 / 132,169 / 159,308 / 163,533 |
| UI-02 selected | 21,704 / 21,760 / 42,224 / 33,844 | 129,721 / 132,408 / 168,038 / 163,337 |

Display observations: 1080x2392, mode 2, panel 90.0 Hz, render 90.0 Hz. These are sampled states, not a per-frame mode trace. A 90 Hz interval is 11.11 ms.

[Raw renderer and memory output](evidence/).

## Interpretation

The selected drawer reduced pooled jank from 6.02% to 4.36% and P95 from 32–36 ms to 25–27 ms. Median drawer Graphics PSS fell from 69,456 to 21,760 KiB, close to the selected home value of 21,704 KiB. History Graphics PSS also fell from 127,344 to 42,224 KiB, with retained memory varying after scrolling. These snapshots support removing the compact full-window backdrop and do not establish leak behavior or a GPU attribution.

Navigation jank fell from 8.82% to 7.94%, while later sampled P95 runs rose above the 48 ms checkpoint value (selected range 48–65 ms). History jank increased by 0.40 percentage points with overlapping run ranges and an unchanged 15 ms P95. Keyboard jank was effectively unchanged in the matched replay, with a selected P95 of 69–77 ms versus 65–73 ms. These mixed tail results warrant further controlled measurements. All four interactions remain above the eventual 1% jank target.
