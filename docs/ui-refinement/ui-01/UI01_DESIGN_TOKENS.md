# UI-01 design tokens

| Role | Existing NiteLM source | Proposed refinement starting point |
|---|---|---|
| Background and body ink | Light #FFFFFF / #181818. Dark #000000 / #F3F3F3. | Retain semantic foreground/background pairs. |
| Raised surface and secondary ink | Light #F7F7F7 / #555555. Dark #111111 / #BDBDBD. | Keep an opaque surface available under high-contrast or restricted rendering. |
| Brand accent | Light #344C9C. Dark #B5C5FF. | Reserve for existing NiteLM emphasis. Robot uses neutral foreground tones. |
| Type | System sans, 28/34sp semibold headline, 16/22sp medium title, 16/24sp normal body, 14/20sp normal secondary body. | Keep font scaling and multilingual system fallback. Test 200% system font scale. |
| Geometry | 56dp minimum header height, 14dp header margins, 48dp chrome slots, 24dp drawer internal margins, 20dp trailing drawer corners. | Use a 4dp spacing grid for new work and preserve at least 48dp interactive targets. |
| Composer | 20dp idle and 12dp focused outer lateral margins, max width 720dp, 48dp action. | Preserve the inset relationship with Android IME and system navigation. |
| Glass | Header 12dp/.55 tint; composer 16dp/.84; drawer 32dp/.57; list edges 6dp/.46. Values describe Haze inputs. | Start from current Haze. Compare a solid control and a bounded surface effect with identical geometry. |
| Iconography | Original `NiteIcons.kt` vectors; drawer edit and pin use 18dp visual size. | Reuse original vectors. For new controls start at 20–24dp painted bounds and ~1.75–2dp nominal stroke for line icons. |
| Motion | Material drawer/IME motion, Nite reduced-motion handling. | Preserve gesture progress and reversibility. At reduced motion settle instantly where supported and keep the robot static. |

Glass must preserve readable text over worst-case content. Verify keyboard contrast, drawer readability, enlarged labels and RTL in both themes. Proposed values are design inputs.
