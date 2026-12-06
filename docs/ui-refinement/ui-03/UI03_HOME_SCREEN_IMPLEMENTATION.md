# UI-03 home screen implementation

The empty Chat route uses the theme canvas directly, including #000000 in Dark and #FFFFFF in Light. The circular header controls keep the original Open navigation and New conversation actions. The empty home leaves the center of the header clear. Other routes and populated chats retain their original title treatment.

The greeting uses the existing local personalization name and Android string resources. The neutral title is “Welcome to NiteLM.” The secondary line retains NiteLM’s “What would you like to explore?” copy. Existing mode and model activation actions sit beneath the greeting. Prompt starters remain available in Chat tools and still populate the same draft.

The centered, maximum-width composition scrolls when height or font scale requires it. The upper region is clear for future work. UI-03 adds no mascot placeholder, animation loop or sensor registration.
