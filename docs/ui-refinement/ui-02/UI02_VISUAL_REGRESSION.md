# UI-02 visual regression

## Matched portrait captures

Both columns show model-free NiteLM on the OnePlus, using the same synthetic history and light theme. The APKs use isolated package names. Reference-app screenshots are outside this evidence directory.

| Surface | UI-01 checkpoint | UI-02 selected |
|---|---|---|
| Empty chat | [Home](evidence/ui01/light-home.png) | [Home](evidence/final/light-home.png) |
| Populated navigation drawer | [Drawer](evidence/ui01/light-drawer.png) | [Drawer](evidence/final/light-drawer.png) |
| Focused composer | [IME shown](evidence/ui01/light-ime.png) | [IME shown](evidence/final/light-ime.png) |
| Scrolled conversations | [History](evidence/ui01/light-history.png) | [History](evidence/final/light-history.png) |

## Inspection

The visual comparison checks that header actions remain in their original order, the composer stays inside the bottom safe area and expands above the IME, history rows remain readable while passing under the header, and the original drawer destinations stay available. The darker or lighter active treatment is due to semantic surfaces. See [glass evaluation](UI02_GLASS_EVALUATION.md) for profile parameters.


## Glass and state captures

- [Dark empty home](evidence/final/dark-home.png), [drawer](evidence/final/dark-drawer.png) and [active conversation row](evidence/final/dark-selected-conversation.png). The active conversation remains legible inside the neutral highlight. The other row actions remain present.
- [Dark populated chat](evidence/final/dark-thread.png) and [scroll position](evidence/final/dark-thread-scroll.png). There is soft content behind the header and above the composer. The title, action glyphs and composer remain readable. The handset has no model, so the fixture shows saved synthetic messages and the disabled Send state.
- [140% app text with reduced motion](evidence/final/large-reduced-motion.png) and [drawer](evidence/final/large-reduced-motion-drawer.png). The heading wraps in the existing available space and the composer remains reachable. The reduced-motion screenshots verify layout in that state. They do not quantify animation timing.

The light scrolled-history screenshot still shows faint underlying labels in the progressive header region. Header controls and visible list entries remained readable. The opaque compact drawer removed the visible backdrop variation while keeping the footer controls and grouping consistent.

## Accessibility and landscape

- At [200% system font](evidence/final/font200-home.png), the heading wraps and the composer stays visible. In the [drawer](evidence/final/font200-drawer.png), longer labels wrap and conversation titles use their existing single-line ellipsis. The All conversations entry remained reachable.
- With an Arabic app-locale override, the menu moved to x=966 on the 1080px [home](evidence/final/rtl-home.png). The [drawer](evidence/final/rtl-drawer.png) opens from the leading edge, mirrored to the right in RTL. Existing English copy remains visible in this directional test.
- The [landscape home](evidence/final/landscape-home.png) and [drawer](evidence/final/landscape-drawer.png) were captured at 2392 × 1080. The shorter viewport starts at the suggestions, consistent with the existing reverse-scroll home. The drawer uses a narrower sheet that leaves part of the app visible.
- The [device check log](evidence/final/accessibility.txt) records the transient accessibility settings and restored font and rotation values. The isolated app locale was reset to its original empty override.
