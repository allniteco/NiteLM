# UI-01 screenshot reference analysis

I decoded the two source WebPs to RGB at their supplied dimensions. All boxes below are (x, y, width, height), with a top-left origin and inclusive thresholded pixels. Normalized values divide x and width by image width, and y and height by image height. Crops isolate components before thresholding. The compressed files may already be rescaled exports.

| File | Dimensions | Source SHA-256 |
|---|---|---|
| ChatGPT_Home.webp | 924 × 2048 | a65d0fcbf591a4afe7a3ed84b4f3d3d85004ad4717647c2a8284a76c63f8863c |
| ChatGPT_Sidebar.webp | 722 × 1600 | 41b89bda5eeb984cbabb27ff30486d6755dc820fa0f9bccfb73185e6018e2dd8 |

## Home

Home thresholds were max RGB >20 for surfaces and >110 for visible ink. The supplied geometry matches those remeasurements.

| Component | Source pixels | Normalized % (x, y, w, h) |
|---|---|---|
| Menu circle | (36,133,113,114) | (3.90,6.49,12.23,5.57) |
| Right circle | (775,133,114,114) | (83.87,6.49,12.34,5.57) |
| Greeting ink | (325,926,276,50) | (35.17,45.21,29.87,2.44) |
| Secondary greeting ink | (174,999,575,48) | (18.83,48.78,62.23,2.34) |
| Composer | (51,1719,823,124) | (5.52,83.94,89.07,6.05) |
| Selected navigation capsule | (99,1868,179,118) | (10.71,91.21,19.37,5.76) |
| Combined navigation ink | (164,1900,596,54) | (17.75,92.77,64.50,2.64) |

The greeting ink starts are 73 px apart, with 23 px between the two painted bounds. The composer ends at y=1843 exclusive (89.99%). The selected navigation capsule starts 25 px below it and leaves 62 px below its exclusive edge. Navigation icons individually measure 49 × 48, 54 × 54 and 47 × 48 px. The composer plus and mic measure 46 × 46 and 43 × 56 px. The prompt ink is (339,1765,246,31). The two header icons measure 47 × 26 and 45 × 46 px. The menu's horizontal center sample at x=80 is 6 px and 5 px thick at the ink threshold. Optical stroke estimates depend on antialiasing and compression.

The canvas sample at (462,500) is #000000. Both control interior (100,160) and composer interior (462,1735) are #2F2F2F, the modal neutral value. The supplied #303030 is also present. Selected fill (188,1885) is #1F1F1F. At the composer top center, y=1719 is #444444 and y=1721 is #303030. Greeting ink medians are #F8F8F8 and #AAAAAA. The header shapes appear circular and the composer and selected surface appear capsule-like. Those classifications and the apparent regular-weight hierarchy are visual estimates.

## Sidebar

Sidebar ink threshold was min RGB >120. Primary row ink spans y=228–270, 339–387 and 455–498 inclusive, confirming the supplied bounds. Icon x values are 62, 60, 63 and label x values are consistently 148 (20.50% of width). The three icon boxes are 45 × 43, 49 × 49 and 43 × 44 px. Label ink heights are 35, 34 and 35 px.

| Component | Source pixels | Normalized % (x, y, w, h) |
|---|---|---|
| Pinned section heading | (58,589,97,25) | (8.03,36.81,13.43,1.56) |
| Pinned row 1 | (57,686,210,30) | (7.89,42.88,29.09,1.88) |
| Pinned row 2 | (58,782,314,30) | (8.03,48.88,43.49,1.88) |
| Pinned row 3 | (58,878,370,31) | (8.03,54.88,51.25,1.94) |
| See all | (57,975,89,24) | (7.89,60.94,12.33,1.50) |
| Chats heading | (57,1091,83,24) | (7.89,68.19,11.50,1.50) |
| Chat row 1 | (58,1187,505,25) | (8.03,74.19,69.94,1.56) |
| Chat row 2 | (57,1283,478,31) | (7.89,80.19,66.20,1.94) |
| Chat row 3 | (58,1379,409,31) | (8.03,86.19,56.65,1.94) |
| Blue floating action | (32,1436,216,96) | (4.43,89.75,29.92,6.00) |
| Two-action capsule | (481,1435,209,97) | (66.62,89.69,28.95,6.06) |

Repeated row top pitch is 96 px (6% of frame height). Section hierarchy is priority links, pinned items, a link to additional items, chat list, then floating actions above the fading list. The action glyphs measure 36 × 36, 38 × 38 and 39 × 42 px. Independent blue selection used B>150, G>80 and B>R+50, giving median #00AFFE versus the supplied #00B0FE. The blue bounds differ by one threshold row. The right capsule used min RGB >41 in its crop and differs from the supplied estimate by one to two px.

The sidebar samples are #252525 at (72,800), #0C0C0C at (649,800) versus the supplied #0D0D0D, and #2F2F2F inside the right capsule at (601,1452). Broad luminance variation, soft background detail and fading list content are visible. True opacity, blur or refraction algorithm, corner radius in dp, touch bounds, font family, exact weight, text line-height and animation behavior cannot be recovered from these frames.

Originals are retained outside the repository. UI-02 applies the relative proportions and hierarchy to independently implemented NiteLM components. See [design tokens](UI01_DESIGN_TOKENS.md).
