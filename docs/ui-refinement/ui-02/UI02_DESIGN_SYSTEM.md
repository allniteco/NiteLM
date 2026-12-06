# UI-02 native design system

| Role | Implementation |
|---|---|
| Canvas | AMOLED #000000 and light #FFFFFF. A cached neutral fade at the bottom 14% of the empty home replaces the two animated color washes. |
| Chrome | Dark #2F2F2F and light #F7F7F7. Dark optical edge #444444. The composer uses a one-dp neutral outline and the existing Nite accent at 72% alpha when focused. |
| Geometry | 48dp action hit area, 22dp header glyph viewport, 56dp minimum header row, 14dp outer header gutter. Header actions and title use capsules. The composer uses a convex continuous 25dp nominal corner with size clamping. |
| Responsive composer | Idle/focused side margins 20/12dp, max width 720dp. Layout preserves the existing system insets and IME interpolation. |
| Drawer | Current route and search callbacks, focus behavior and scrolling are retained. The active conversation receives a neutral container highlight. New chat and the separate search/settings targets share a compact footer rhythm. |
| States | Native Material 3 indications for press, existing disabled semantics with a .38 content alpha for chrome, and a focused outline for the text field. |
| Motion | Existing reduced-motion preference, back behavior and animation timing. The new home shade is static after the existing launch gate. |
| Dependencies | Existing Compose BOM, Material 3, Haze 1.7.2 and platform support. Zero additions. |

The [reference analysis](../ui-01/UI01_SCREENSHOT_ANALYSIS.md) explains proportion and color choices. NiteLM retains its own model-aware empty state, title, actions and navigation structure.
