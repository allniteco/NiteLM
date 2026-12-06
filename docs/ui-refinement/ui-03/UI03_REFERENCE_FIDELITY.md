# UI-03 reference fidelity

The stored source WebPs were recovered from the local Downloads extraction and matched the recorded hashes. The [UI-01 analysis](../ui-01/UI01_SCREENSHOT_ANALYSIS.md) contains the original pixel measurements and method. The comparison below uses thresholded pixels in isolated regions of the OnePlus dark capture at 1080 × 2392. Values are normalized percentages in (x, y, width, height) order.

| Visible region | Reference | NiteLM UI-03 |
|---|---|---|
| Menu surface | (3.90, 6.49, 12.23, 5.57) | (3.89, 5.52, 13.33, 6.02) |
| Right action | (83.87, 6.49, 12.34, 5.57) | (82.78, 5.52, 13.33, 6.02) |
| Primary greeting ink | (35.17, 45.21, 29.87, 2.44) | (21.48, 40.18, 56.85, 2.30) |
| Secondary ink | (18.83, 48.78, 62.23, 2.34) | (12.22, 44.15, 75.56, 2.38) |
| Composer | (5.52, 83.94, 89.07, 6.05) | (5.56, 82.69, 88.89, 6.27) |
| Selected home capsule | (10.71, 91.21, 19.37, 5.76) | (8.89, 90.22, 20.00, 6.77) |

NiteLM samples #000000 on the exposed canvas, #2F2F2F inside the header and composer, and #1A1A1A in the selected tab. The centered greeting group sits above the midpoint to leave room for the real mode/model actions. Different text and larger interaction targets explain the horizontal ink and action size differences. Dock labels make the three existing routes discoverable. The system reserves the actual bottom navigation area on each device.

Coordinates describe visible paint and can vary with antialiasing, device insets, and font settings. The original source images were excluded from the app and the commit. [NiteLM dark capture](evidence/final/dark-home.png) · [Pixel samples](evidence/final/normalized-geometry.txt).
