# UI-02 typography and icons

NiteLM uses system sans serif, with font padding disabled and existing multilingual fallback and scaling. Display/headline roles use medium weight. Existing 28/34sp headline, 20/26sp large title and 16/24sp body metrics preserve hierarchy. Supporting text uses the corresponding semantic foreground. The composer prompt uses the same body role as entered text.

The shared original 24 × 24 vector viewport now uses a 1.8-unit nominal rounded stroke. Header and priority drawer glyphs use a 22dp viewport and header actions retain 48dp targets. Existing RTL mirroring flags and accessibility descriptions are unchanged. A vector viewport is distinct from its painted glyph bounds. Reference ink and optical estimates are recorded in the [UI-01 closure](../ui-01/UI01_SCREENSHOT_ANALYSIS.md).

Opaque chrome token contrast is 12.07:1 for primary and 7.13:1 for supporting text in dark mode, and 16.57:1 and 6.96:1 in light mode. These ratios use nominal sRGB foreground and surface colors. The composited glass, disabled icons and live backdrops are separate cases.
