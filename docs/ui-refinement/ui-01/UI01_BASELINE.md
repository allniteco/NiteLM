# UI-01 baseline

Source checkpoint: [a3b6e41](https://github.com/allniteco/NiteLM/commit/a3b6e41f4f0db99a80409a41c2b6cca14fe53d4b). Work branch: `mehedi/ui-01-research`. The existing untracked release and worker-cache directories were outside the phase.

## Native stack

| Area | Current implementation |
|---|---|
| Activity | `MainActivity.kt` calls `enableEdgeToEdge`, sets Compose content, and observes `NiteViewModel` with lifecycle awareness. |
| Toolchain | AGP 9.3.3, Kotlin Compose plugin 2.4.21, JVM 17, min API 26, compile/target API 37. |
| UI | Compose BOM 2026.09.00, Compose UI/Foundation/Animation/Material 3, Activity Compose 1.13.0, Lifecycle 2.11.0, Haze 1.7.2. Coordinates come from the app build file. |
| Routing | `NiteApp.kt` keeps an internal destination stack with drawer state, explicit back handling, and modal sheets. There is no Navigation Compose dependency. |
| Theme | `Design.kt` defines light/dark Material 3 colors, Nite shapes, status/navigation icon appearance, text scaling and a reduced-motion composition local. `Type.kt` defines all 15 typography roles. |
| Home | New-chat empty state branches on local model availability. The header hosts navigation and new chat, with the original NiteLM title and model-aware body. |
| Sidebar | `ConversationDrawer.kt` uses Material 3 modal drawer and a keyed lazy list. Priority links precede bookmark filter and pinned/recent chats. Search and settings sit alongside New chat in the footer. |
| Composer | `NiteApp.kt` owns text state, IME-responsive inset and padding logic, chat tools, send/stop, availability gating and draft behavior. The bottom edge belongs to the composer and Android system navigation rather than an app tab bar. |
| Rendering | `ScrollEdges.kt` owns Haze effects and fallback fills/fades. `Design.kt` owns home lighting and composer glow. |

## Destinations

- Conversation: Chat, History, Branches/management, Focus and Projects.
- Models and device: Models, Details, Installed, Downloads, Recommend, Intelligence, Hardware, Configuration, Benchmarks and Import.
- Settings: Settings, Personalization, Appearance, Accessibility, Privacy, Storage and About.

See [physical-device baseline](UI01_PERFORMANCE_BASELINE.md), [candidate audit](UI01_REPOSITORY_AUDIT.md), and [implementation plan](UI01_IMPLEMENTATION_PLAN.md).
