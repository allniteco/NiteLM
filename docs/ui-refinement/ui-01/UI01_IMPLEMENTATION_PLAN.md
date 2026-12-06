# UI-01 implementation plan

1. Review the two original reference files when supplied. Map useful visual principles to existing NiteLM components. Capture the ready-model home with an existing approved fixture when available. Use the physical baseline to choose representative interaction scenarios.
2. Refine theme tokens, header spacing, drawer hierarchy and composer geometry using existing Compose and Material 3. Validate model-free and ready-model states, alternate themes, accessibility scale, landscape, RTL and gesture/three-button navigation. Confirm composer gating, draft retention, keyboard and navigation behavior with existing tests.
3. Add the original Nite Robot with the sensor lifecycle and motion controls in its [architecture](UI01_NITE_ROBOT_ARCHITECTURE.md). Compare idle CPU/GPU use, frame deadlines and allocations with the static control.
4. Compare bounded Haze effects with current rendering and the existing opaque/fade fallback. Require stable readability and equal or improved measured frame distributions on like-for-like runs. Evaluate AndroidX Macrobenchmark in a separate test module and one host visual tool only if existing Compose/device tests leave a recurring coverage gap.

## Proposed file allowlist for later phases

All paths below are relative to `app/src/main/java/com/allniteco/nitelm/ui/` unless noted.

- `NiteApp.kt` for home shell/header/composer layout and robot composition.
- `ConversationDrawer.kt` for grouping, list spacing and visual treatment.
- `Design.kt`, `Type.kt`, `ContinuousRoundedShape.kt` and `NiteIcons.kt` for theme and original visual assets.
- `ScrollEdges.kt` for bounded rendering effects and fallback controls.
- New `NiteRobot.kt` and `RobotOrientation.kt` for native rendering and foreground sensor handling.
- Existing `app/src/androidTest/java/com/allniteco/nitelm/NavigationTest.kt` only for affected UI regression coverage.
- Optional later testing change: `settings.gradle.kts` plus an isolated `benchmark/` test module if the benchmark experiment is selected. Any profileable configuration must stay outside release.

Dependency recommendation: zero additions to the runtime. Keep the existing Compose BOM and Haze 1.7.2. Use platform sensors and Canvas.
