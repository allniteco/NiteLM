# UI-02 scope audit

Base: `fc32d128c922549e4c0dccd83ba6303cfc3276e9`. Task branch: `mehedi/ui-02-design-system`.

| Path relative to the repository | Reason |
|---|---|
| `app/src/main/java/com/allniteco/nitelm/ui/Design.kt` | Semantic chrome roles, continuous elevations, focus/disabled treatment and static neutral home shade. |
| `app/src/main/java/com/allniteco/nitelm/ui/ScrollEdges.kt` | Restrained Haze radius and tint tuning. |
| `app/src/main/java/com/allniteco/nitelm/ui/Type.kt` | Heading weights and type-scale documentation. |
| `app/src/main/java/com/allniteco/nitelm/ui/NiteIcons.kt` | Shared stroke weight for original vectors. |
| `app/src/main/java/com/allniteco/nitelm/ui/NiteApp.kt` | Apply visual tokens to existing header, canvas, composer and action targets. Retain navigation, insets and composer behavior. |
| `app/src/main/java/com/allniteco/nitelm/ui/ConversationDrawer.kt` | Apply tokens to existing footer actions, vector treatments and active conversation. |
| `docs/ui-refinement/ui-01/UI01_SCREENSHOT_ANALYSIS.md`, `UI01_DESIGN_TOKENS.md` | Close and reconcile reference measurements. |
| `docs/ui-refinement/ui-02/` | Eight reports and named evidence listed in [the completion report](UI02_COMPLETION_REPORT.md). |

Device testing used the existing isolated-package suffix and synthetic history written only into the isolated instances. Candidate render profiles were disposable builds. Production identity, dependency declarations, signing, release, model/inference, persistence formats, safety, networking and privacy are protected by the file allowlist. Personal apps and other NiteLM installations were left outside the test scope. The branch remains separate from production.
