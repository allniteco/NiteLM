# UI-03 composer implementation

The empty home uses the existing convex continuous outline, a neutral surface, a focused border, a 20dp side margin and 48dp action targets. The editor has stable horizontal insets. It grows with wrapped content up to the existing field limit and preserves the existing draft, focus, send, stop and tool callbacks. On a model-free device, Send remains disabled and prompt starters still populate the draft.

The home composer uses the larger of the keyboard-safe bottom inset and the system navigation inset plus its dock clearance. The dock can disappear as the keyboard enters without surrendering that resting clearance. Once the keyboard reaches the composer, the system inset lifts it. The home body avoids remeasuring against every intermediate IME inset. Populated and Focus chat retain their existing IME-driven composer arrangement and Haze behavior.

The home’s stable-width behavior replaces UI-02’s focused expansion test assertion. The regression suite now checks a stable empty-field width and height while lifting, an absent dock when the IME is visible, and actual growth after multiline input.
