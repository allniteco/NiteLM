# UI-03 navigation mapping

| Dock label | Existing destination | Behavior |
|---|---|---|
| Home | Chat’s empty conversation | Uses the existing back action from a dock root. The selected Home tab is a no-op and preserves the draft. |
| Models | Model Store | Uses the existing Models route. Model detail and utility routes remain on their existing stack. |
| More | Settings | Uses the existing settings root, including appearance, accessibility and privacy. |

The dock is present at the empty Chat and its direct Models and Settings destinations. Switching between those two root destinations replaces the dock root and keeps a single Back step to Chat. Opening a deeper screen still pushes onto the existing route stack. Existing history, projects, intelligence, search, current conversations and management remain accessible through their existing drawer and route actions. Empty conversations that have a management entry still expose it from the corresponding drawer row. Predictive Back uses the existing handler. Each labeled tab has selected semantics, a minimum 48dp interaction area, and direction-aware placement.
