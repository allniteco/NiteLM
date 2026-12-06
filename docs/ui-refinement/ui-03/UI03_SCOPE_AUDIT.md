# UI-03 scope audit

Started from `439eede8dbc5b2c20fa46fa64762bcc1c7216936` on `mehedi/ui-03-home-screen`. Production changes are confined to the Android presentation layer and UI strings.

| Path | Reason |
|---|---|
| `app/src/main/java/com/allniteco/nitelm/ui/NiteApp.kt` | Integrates the empty-home scaffold, stable composer, dock routing and existing prompt actions. |
| `app/src/main/java/com/allniteco/nitelm/ui/HomeScreen.kt` | Holds the greeting, responsive composition and semantic dock controls. |
| `app/src/main/java/com/allniteco/nitelm/ui/Design.kt` | Removes the obsolete empty-home shade. |
| `app/src/main/java/com/allniteco/nitelm/ui/NiteIcons.kt` | Adds two original line icons for the dock. |
| `app/src/main/res/values/strings.xml` | Adds localized resource keys for the greeting, dock labels, and prompt-starter heading. |
| `app/src/androidTest/java/com/allniteco/nitelm/NavigationTest.kt` | Updates IME geometry assertions and checks the preserved draft through the new dock. |
| `docs/ui-refinement/ui-03/` | Reports, screenshots and timing evidence from isolated app instances. |

The Compose BOM, Material 3, Haze 1.7.2, Android toolchain and runtime dependency declarations are unchanged. The compact opaque drawer is retained. App identity, release settings, models, distribution, inference, persistence formats, safety, privacy and networking were outside the staged diff. Device fixtures used the existing isolated suffix. Reference files remain outside Git and Android resources.
