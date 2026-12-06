# UI-01 screenshot reference analysis

The Phase UI-01 attachment contained the text brief. Neither ChatGPT Android screenshot was available as an image in this chat. Original resolutions and source pixel measurements are pending.

| Reference field | Observation status | Measurement once both originals are available |
|---|---|---|
| Component layout and spacing | Unobserved | Record native pixel rectangles and coordinates normalized by screen dimensions. Separate app content from system insets. |
| Typography | Unobserved | Measure glyph bounds and visible baseline distances. Label font family, weight, sp and single-line line-height guesses as estimates. |
| Surface and opacity | Unobserved | Sample flat pixels and report composite RGB. Treat source alpha as an estimate unless multiple known backdrops support the calculation. |
| Corner geometry | Unobserved | Measure edge intercepts and compare circular and continuous profiles. |
| Icons | Unobserved | Record painted bounds and estimate effective stroke from the antialiased edge. Keep touch targets separate. |
| Composer and bottom system region | Unobserved | Record width, height, offsets to safe area and system navigation. |
| Sidebar and floating actions | Unobserved | Record content ordering, row widths and gaps, grouping, panel and action bounds. |
| Glass | Unobserved | Compare the same features through exposed and covered regions where possible. Static frames support appearance estimates only. |

Use the references for general readability, spacing, hierarchy and restrained translucent chrome. NiteLM should retain its own type scale, original mark, monochrome robot, drawer structure and offline model entry points. The values in [design tokens](UI01_DESIGN_TOKENS.md) come from NiteLM source or are proposals.
