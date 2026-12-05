# NiteLM local settings coverage

| Reference capability | NiteLM behavior or local alternative |
| --- | --- |
| Profile and custom instructions | The display name is stored in app-private storage and supplies drawer initials. Custom instructions are added to the latest local user prompt without changing its saved text. |
| Memory | Use earlier messages controls context from the current conversation. Cross-chat memory and cloud personalization are unavailable. A future local memory store would need explicit controls for reviewing and deleting its contents. |
| Privacy and conversation management | Local history, pinning, bookmarks, projects, individual Markdown sharing, and local deletion are available. Cloud data export, training controls, and synchronized archive are tied to a hosted account. |
| Accounts, subscriptions and security | There is no service login, workspace switching, subscription, server session, or account recovery. Android’s lock screen and app sandbox protect the local installation. |
| Voice, language and notifications | System keyboard dictation remains available when supported by the keyboard. NiteLM has no bundled local speech model, translated UI, push notification service, or scheduled background tasks. System appearance, font scaling, and app reduced motion are available. |
| Apps, connectors, and shared workspaces | These require external services or another authenticated runtime. NiteLM retains offline models, inference configuration, and hardware controls. |

NiteLM uses Compose and Android scrolling and transitions. Proprietary reference timings and physics were not measured frame by frame. The navigation footer uses a single gradient over the scrolling list instead of applying a blur to every frame.
