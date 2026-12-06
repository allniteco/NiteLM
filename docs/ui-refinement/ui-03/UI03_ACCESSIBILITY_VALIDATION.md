# UI-03 accessibility validation

The isolated OnePlus debug package uses the existing 48dp action sizes. Dock targets have text labels, tab roles, and explicit selected state. Header and composer controls keep their existing accessible names. The navigation suite verifies the empty home’s stable composer geometry, draft survival and tab routing.

- [200% font home](evidence/final/font200-home.png) and [drawer](evidence/final/font200-drawer.png). The greeting wraps, the dock remains readable and the existing drawer remains reachable.
- [RTL home](evidence/final/rtl-home.png) and [drawer](evidence/final/rtl-drawer.png). The Arabic per-app locale mirrors the menu and navigation order. The English resource fallback keeps its intrinsic text direction.
- [Landscape home](evidence/final/landscape-home.png) and [drawer](evidence/final/landscape-drawer.png). The dock and composer remain within the available inset region, and the drawer can still open.
- [Personalized reduced-motion home](evidence/final/personalized-reduced-motion.png). A synthetic local name was used. The home draws no continuous animation, and existing reduced-motion handling remains in routing.
- Gesture navigation was used for the timed runs. Android’s three-button mode reported interaction mode 0 and was also verified on the [home](evidence/final/three-button-home.png) and [open keyboard](evidence/final/three-button-ime.png). Gesture navigation was restored.
- [Device configuration log](evidence/final/accessibility.txt). Temporary font, app-locale, rotation and navigation test adjustments were applied after timing passes.

The device suite exercised system Back, drawer reversal, mode selection, prompts, ordinary destination access, IME dismissal and draft retention. Predictive Back still follows the existing handler. A full TalkBack speech-output session was outside this run.
