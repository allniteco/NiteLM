# UI-03 performance comparison

## Protocol

OnePlus Nord CE5 (CPH2719), API 36. Each keyboard round resets gfxinfo counters and runs three focus/dismiss pairs after one verified warm-up pair for the package. All profiles use the same keyboard, Light model-free fixtures, injected actions and foreground/IME guard. The A–D blocks ran sequentially. The app process was restarted between profiles and early-to-late variability is retained. The populated-chat control uses saved synthetic messages and no loaded model. The device validation uses debug APKs.

## Keyboard experiments

| Profile or interaction | Rounds | Frames | Janky frames | Deadline misses | Pooled jank | Run range | P50 / P90 / P95 / P99 ranges (ms) |
|---|---:|---:|---:|---:|---:|---:|---|
| UI-02 fresh replay | 10 | 1,416 | 360 | 360 | 25.42% | 16.03–57.0% | 13–31 / 29–65 / 34–73 / 40–93 |
| Stable inset geometry | 10 | 1,636 | 189 | 189 | 11.55% | 7.02–30.3% | 12–22 / 19–44 / 22–48 / 32–53 |
| Blur bypass | 3 | 340 | 160 | 160 | 47.06% | 33.86–63.64% | 22–32 / 46–69 / 57–81 / 77–89 |
| Shared inset progress | 10 | 1,391 | 371 | 371 | 26.67% | 17.83–61.86% | 12–34 / 29–69 / 38–81 / 44–93 |
| UI-02 thread | 4 | 429 | 212 | 212 | 49.42% | 34.43–67.05% | 23–36 / 48–77 / 57–85 / 77–117 |
| Thread blur bypass | 4 | 470 | 196 | 196 | 41.70% | 30.37–57.58% | 22–32 / 46–69 / 48–93 / 61–113 |
| UI-03 initial LTR build | 10 | 1,681 | 217 | 217 | 12.91% | 8.38–26.76% | 10–20 / 20–48 / 29–53 / 42–65 |
| UI-03 final APK | 10 | 1,682 | 214 | 214 | 12.72% | 8.47–25.69% | 10–17 / 21–46 / 30–57 / 44–61 |

## UI-03 final versus the published UI-02 baseline

The published UI-02 keyboard result was 58.28% at 69–77 ms P95. The published navigation, drawer and history results were 7.94% / 48–65 ms, 4.36% / 25–27 ms and 3.71% / 15 ms respectively. Use the fresh A block for a keyboard comparison with matching repetition. The journey protocol uses three open/back pairs or three bidirectional swipe pairs per round.

| Profile or interaction | Rounds | Frames | Janky frames | Deadline misses | Pooled jank | Run range | P50 / P90 / P95 / P99 ranges (ms) |
|---|---:|---:|---:|---:|---:|---:|---|
| Fresh UI-02 keyboard | 10 | 1,416 | 360 | 360 | 25.42% | 16.03–57.0% | 13–31 / 29–65 / 34–73 / 40–93 |
| UI-03 keyboard | 10 | 1,682 | 214 | 214 | 12.72% | 8.47–25.69% | 10–17 / 21–46 / 30–57 / 44–61 |
| Fresh UI-02 navigation | 3 | 990 | 80 | 80 | 8.08% | 7.19–9.17% | 11–13 / 21–25 / 44–57 / 81–109 |
| UI-03 navigation | 3 | 1,005 | 68 | 68 | 6.77% | 6.23–7.51% | 11 / 20–26 / 36–53 / 85–109 |
| Fresh UI-02 drawer | 3 | 630 | 27 | 27 | 4.29% | 3.3–4.78% | 11–13 / 15–21 / 17–24 / 22–32 |
| UI-03 drawer | 3 | 607 | 23 | 23 | 3.79% | 2.93–5.05% | 12 / 15–20 / 17–25 / 26–32 |
| Fresh UI-02 history | 3 | 1,538 | 35 | 35 | 2.28% | 1.54–3.2% | 10–11 / 13–14 / 14–16 / 16–24 |
| UI-03 history | 3 | 1,532 | 42 | 42 | 2.74% | 1.55–4.22% | 10–11 / 13–14 / 14–17 / 16–29 |

## Memory and idle

| Sample | UI-02 published Graphics PSS | UI-02 matched Graphics / process PSS | UI-03 Graphics / process PSS |
|---|---:|---:|---:|
| Home | 21,704 KiB | 59,596 / 189,353 KiB | 47,584 / 180,973 KiB |
| Drawer | 21,760 KiB | 52,572 / 179,804 KiB | 40,776 / 171,655 KiB |
| History | 42,224 KiB | 42,604 / 172,315 KiB | 65,460 / 198,815 KiB |
| After history scroll | 33,844 KiB | 65,248 / 195,252 KiB | 63,612 / 198,752 KiB |

Matched rerun medians include one fresh home and warmer rounds after previously recorded navigation and scrolling. The published UI-02 memory figures were sampled with a fresh app instance per round.

UI-02 recorded 0 frames in a seven-second settled home interval after journey replay. Graphics PSS was 52,848 KiB and process PSS was 180,168 KiB.

UI-03 recorded 0 frames in a seven-second settled home interval after journey replay. Graphics PSS was 53,680 KiB and process PSS was 184,719 KiB.

### Fresh history-settling checks

| Build | Round | Home | History entry | +1s | +3s | +6s | Home after back |
|---|---|---:|---:|---:|---:|---:|---:|
| A | 1 | 19,656 KiB | 35,608 KiB | 28,704 KiB | 28,704 KiB | 28,704 KiB | 40,316 KiB |
| A | 2 | 21,704 KiB | 35,112 KiB | 28,724 KiB | 28,724 KiB | 28,724 KiB | 40,332 KiB |
| final | 1 | 23,244 KiB | 34,880 KiB | 28,668 KiB | 28,668 KiB | 28,668 KiB | 40,080 KiB |
| final | 2 | 23,248 KiB | 34,616 KiB | 28,660 KiB | 28,660 KiB | 28,660 KiB | 40,080 KiB |

Observed before/after display samples · mode=2, panel=90.0Hz, render=90.0Hz. These are sampled modes, separate from per-frame scheduling.

The retained logs have per-run timings, missed-frame counters and display observations. [Raw evidence](evidence/).

## Interpretation

Keyboard jank fell from 25.42% in the fresh UI-02 replay to 12.72% on the final APK. Four final rounds were below 10%, while the pooled rate remains above the intermediate target. Navigation reached 6.77%, above its 5% target, and the drawer reached 3.79% pooled, below 4%. The history result was lower than the published UI-02 rate and 0.46 percentage points higher than the fresh matched replay, with overlapping ranges and near-equal P95. These runs do not establish a material scroll regression.

History Graphics PSS was higher in the scrolling-journey snapshots. Two order-swapped targeted checks separated that result from settled rendering. Both builds returned to roughly 28,700 KiB on settled history, and to roughly 40,000 KiB after Back in that specific short test. Fresh UI-03 home snapshots used 1,544–3,588 KiB more than their paired UI-02 snapshots. The post-journey settled home difference was 832 KiB with zero rendered frames in both samples.

The final device batch reported Android thermal status 0 before and after. No animation scale or keyboard package was changed for timing. One early launch failed the foreground guard before a timed round and was retried. The reported measurement files contain all completed rounds. The final keyboard table reflects the final APK after the text-direction correction. Other long journeys and the Perfetto capture were run on the immediately preceding LTR-equivalent build.
