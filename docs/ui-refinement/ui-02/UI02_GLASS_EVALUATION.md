# UI-02 optical glass evaluation

All comparison APKs use the same UI-02 component geometry and original NiteLM vectors. Only the backdrop treatment is varied. The ordinary footer and list contents are identical across these builds. The OnePlus drew synthetic fixtures with no model loaded.

| Surface | Existing Haze profile | Restrained Haze candidate | Opaque control | Selected foundation |
|---|---|---|---|---|
| History header | 12dp radius, .55 tint, half-resolution source, progressive mask | 8dp and .72 tint, same downsample and mask | Existing neutral top fade without backdrop capture | Restrained |
| Populated-chat composer | 16dp, .84 tint, automatic input scale | 12dp and .92 tint, same automatic scaling | Neutral filled composer | Restrained when supported. The model-free empty home composer is solid. |
| Sidebar | 32dp and .57 tint, half-resolution source | 18dp and .84 tint, same downsample | Solid neutral sheet | Solid on compact screens. Restrained Haze when the window is wider than the 420dp sheet. |
| Floating footer | Solid neutral capsule on an existing short content fade | Same | Same | Same. No second backdrop layer. |
| Scroll edge | Existing header mask over scrolling history | Same mask with smaller radius and stronger tint | Neutral fade | Retained mask and restrained tuning. The separate unused FrostedViewport helper is outside the exercised route. |

Alphas and radii above describe NiteLM configuration. The ZIP's static sidebar image only establishes a soft background gradient and fading content.

The foreground drawer in portrait covers the compact window. A solid sheet removes a full-window capture for that state. Dark and light themes share the fallback on lower-memory or pre-API-31 hardware. Header and populated-chat composer continue using the current Haze dependency. See [frame and memory comparison](UI02_PERFORMANCE_COMPARISON.md) for the storage and performance evidence.


## Controlled captures

| Setting | Existing Haze | Restrained Haze | Opaque control |
|---|---|---|---|
| Dark drawer and footer | [Capture](evidence/existing/dark-drawer.png) | [Capture](evidence/restrained/dark-drawer.png) | [Capture](evidence/opaque/dark-drawer.png) |
| Dark scrolled chat and composer | [Capture](evidence/existing/dark-thread-scroll.png) | [Capture](evidence/restrained/dark-thread-scroll.png) | [Capture](evidence/opaque/dark-thread-scroll.png) |
| Light scroll edge | [Capture](evidence/existing/light-history.png) | [Capture](evidence/restrained/light-history.png) | [Capture](evidence/opaque/light-history.png) |

Drawer backdrop variation visibly decreases from existing to restrained to opaque. The independent opaque footer capsule stays legible in every backdrop capture. These variants compare the footer in context and do not isolate a second blur layer on its controls.
