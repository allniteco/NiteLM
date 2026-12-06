# UI-03 visual regression

| State | Evidence |
|---|---|
| Original-resolution UI-02 and UI-03 cold Light home | [Before](evidence/A/light-home.png) · [After](evidence/final/light-home.png) |
| Original-resolution dark home | [Before](../ui-02/evidence/final/dark-home.png) · [After](evidence/final/dark-home.png) |
| Stable composer | [Keyboard up](evidence/final/dark-ime.png) · [Multiline](evidence/final/dark-multiline.png) |
| Dock roots and return | [Models](evidence/final/dock-models.png) · [More](evidence/final/dock-more.png) · [Home](evidence/final/dock-home.png) |
| Other visual states | [Warm entry](evidence/final/warm-home.png) · [Compact drawer](evidence/final/drawer.png) · [Personalized reduced-motion home](evidence/final/personalized-reduced-motion.png) |

The composer stays above the system UI in the captured states, and its text wraps before the action columns. Send remains visibly disabled in the model-free fixture. The gesture dock returns after the keyboard is dismissed. The dark and light home use NiteLM copy and actions. No original ChatGPT imagery is shipped.

[Normalized geometry](UI03_REFERENCE_FIDELITY.md) · [Accessibility evidence](UI03_ACCESSIBILITY_VALIDATION.md).

[Interaction sequence at recorded cadence](evidence/final/interaction.mp4) · [Half-speed playback](evidence/final/interaction-half-speed.mp4) · [Capture method](evidence/final/recording.txt). The sequence shows dock and keyboard states; the device screen captures sampled at 1.65 frames/s and do not resolve true high-speed animation.
