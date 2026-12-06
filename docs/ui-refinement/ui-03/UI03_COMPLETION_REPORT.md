# UI-03 completion report

UI-03 reconstructs NiteLM’s empty home on the existing native foundation. It adds a personalized greeting, original Home/Models/More dock, compact header actions and a stable floating composer. Existing prompt starters move to Chat tools. The tested geometry keeps the home calm at rest and clear of the keyboard without hiding existing capabilities.

## Checks

- Build command: `gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest -PnitelmDeviceTestSuffix=ui03home`.
- Final isolated APK SHA-256: `6f97550cf69d9174c20e3869937103ef9f5f8b5bff6977d58a8cc0528471c462`.
- Isolated app and instrumentation APKs installed on the OnePlus Nord CE5 (CPH2719), Android API 36.
- All 40 JVM unit tests and all 12 NavigationTest instrumentation cases passed. [Test log](evidence/tests.txt).
- The RTL visual sweep exposed neutral punctuation placement in the English fallback. The final build sets direction from the resource text. The final APK repeated the keyboard sweep and accessibility checks. Journey statistics, the controlled before/after Perfetto sample and the LTR reference captures use the immediately preceding otherwise equivalent build.

## Evidence

[Implementation](UI03_HOME_SCREEN_IMPLEMENTATION.md) · [Before and after](UI03_VISUAL_REGRESSION.md) · [Reference geometry](UI03_REFERENCE_FIDELITY.md) · [Accessibility](UI03_ACCESSIBILITY_VALIDATION.md) · [Performance](UI03_PERFORMANCE_COMPARISON.md) · [Keyboard cause analysis](UI03_KEYBOARD_ROOT_CAUSE_ANALYSIS.md) · [Scope and changed-file rationale](UI03_SCOPE_AUDIT.md).

## Remaining conditions

The Samsung Galaxy A15 was unavailable. Ready-model behavior was not measured on the isolated device because it had no approved ready-model fixture. The profiling evidence covers debug builds and one handset. The keyboard and navigation targets still require work. NiteLM remains on its existing dependency set. UI-04 was not started.

## Changed-file inventory

```text
app/src/androidTest/java/com/allniteco/nitelm/NavigationTest.kt
app/src/main/java/com/allniteco/nitelm/ui/Design.kt
app/src/main/java/com/allniteco/nitelm/ui/HomeScreen.kt
app/src/main/java/com/allniteco/nitelm/ui/NiteApp.kt
app/src/main/java/com/allniteco/nitelm/ui/NiteIcons.kt
app/src/main/res/values/strings.xml
docs/ui-refinement/ui-03/UI03_ACCESSIBILITY_VALIDATION.md
docs/ui-refinement/ui-03/UI03_COMPLETION_REPORT.md
docs/ui-refinement/ui-03/UI03_COMPOSER_IMPLEMENTATION.md
docs/ui-refinement/ui-03/UI03_HOME_SCREEN_IMPLEMENTATION.md
docs/ui-refinement/ui-03/UI03_KEYBOARD_ROOT_CAUSE_ANALYSIS.md
docs/ui-refinement/ui-03/UI03_NAVIGATION_MAPPING.md
docs/ui-refinement/ui-03/UI03_PERFORMANCE_COMPARISON.md
docs/ui-refinement/ui-03/UI03_REFERENCE_FIDELITY.md
docs/ui-refinement/ui-03/UI03_SCOPE_AUDIT.md
docs/ui-refinement/ui-03/UI03_VISUAL_REGRESSION.md
docs/ui-refinement/ui-03/evidence/A-thread/keyboard-01.txt
docs/ui-refinement/ui-03/evidence/A-thread/keyboard-02.txt
docs/ui-refinement/ui-03/evidence/A-thread/keyboard-03.txt
docs/ui-refinement/ui-03/evidence/A-thread/keyboard-04.txt
docs/ui-refinement/ui-03/evidence/A/drawer-01.txt
docs/ui-refinement/ui-03/evidence/A/drawer-02.txt
docs/ui-refinement/ui-03/evidence/A/drawer-03.txt
docs/ui-refinement/ui-03/evidence/A/drawer.png
docs/ui-refinement/ui-03/evidence/A/history-01.txt
docs/ui-refinement/ui-03/evidence/A/history-02.txt
docs/ui-refinement/ui-03/evidence/A/history-03.txt
docs/ui-refinement/ui-03/evidence/A/keyboard-01.txt
docs/ui-refinement/ui-03/evidence/A/keyboard-02.txt
docs/ui-refinement/ui-03/evidence/A/keyboard-03.txt
docs/ui-refinement/ui-03/evidence/A/keyboard-04.txt
docs/ui-refinement/ui-03/evidence/A/keyboard-05.txt
docs/ui-refinement/ui-03/evidence/A/keyboard-06.txt
docs/ui-refinement/ui-03/evidence/A/keyboard-07.txt
docs/ui-refinement/ui-03/evidence/A/keyboard-08.txt
docs/ui-refinement/ui-03/evidence/A/keyboard-09.txt
docs/ui-refinement/ui-03/evidence/A/keyboard-10.txt
docs/ui-refinement/ui-03/evidence/A/light-home.png
docs/ui-refinement/ui-03/evidence/A/memory-1.txt
docs/ui-refinement/ui-03/evidence/A/memory-2.txt
docs/ui-refinement/ui-03/evidence/A/memory-3.txt
docs/ui-refinement/ui-03/evidence/A/memory-settling-1.txt
docs/ui-refinement/ui-03/evidence/A/memory-settling-2.txt
docs/ui-refinement/ui-03/evidence/A/navigation-01.txt
docs/ui-refinement/ui-03/evidence/A/navigation-02.txt
docs/ui-refinement/ui-03/evidence/A/navigation-03.txt
docs/ui-refinement/ui-03/evidence/A/perfetto-summary.json
docs/ui-refinement/ui-03/evidence/A/settled-idle.txt
docs/ui-refinement/ui-03/evidence/B/keyboard-01.txt
docs/ui-refinement/ui-03/evidence/B/keyboard-02.txt
docs/ui-refinement/ui-03/evidence/B/keyboard-03.txt
docs/ui-refinement/ui-03/evidence/B/keyboard-04.txt
docs/ui-refinement/ui-03/evidence/B/keyboard-05.txt
docs/ui-refinement/ui-03/evidence/B/keyboard-06.txt
docs/ui-refinement/ui-03/evidence/B/keyboard-07.txt
docs/ui-refinement/ui-03/evidence/B/keyboard-08.txt
docs/ui-refinement/ui-03/evidence/B/keyboard-09.txt
docs/ui-refinement/ui-03/evidence/B/keyboard-10.txt
docs/ui-refinement/ui-03/evidence/C-thread/keyboard-01.txt
docs/ui-refinement/ui-03/evidence/C-thread/keyboard-02.txt
docs/ui-refinement/ui-03/evidence/C-thread/keyboard-03.txt
docs/ui-refinement/ui-03/evidence/C-thread/keyboard-04.txt
docs/ui-refinement/ui-03/evidence/C/keyboard-01.txt
docs/ui-refinement/ui-03/evidence/C/keyboard-02.txt
docs/ui-refinement/ui-03/evidence/C/keyboard-03.txt
docs/ui-refinement/ui-03/evidence/D/keyboard-01.txt
docs/ui-refinement/ui-03/evidence/D/keyboard-02.txt
docs/ui-refinement/ui-03/evidence/D/keyboard-03.txt
docs/ui-refinement/ui-03/evidence/D/keyboard-04.txt
docs/ui-refinement/ui-03/evidence/D/keyboard-05.txt
docs/ui-refinement/ui-03/evidence/D/keyboard-06.txt
docs/ui-refinement/ui-03/evidence/D/keyboard-07.txt
docs/ui-refinement/ui-03/evidence/D/keyboard-08.txt
docs/ui-refinement/ui-03/evidence/D/keyboard-09.txt
docs/ui-refinement/ui-03/evidence/D/keyboard-10.txt
docs/ui-refinement/ui-03/evidence/final/accessibility.txt
docs/ui-refinement/ui-03/evidence/final/dark-home.png
docs/ui-refinement/ui-03/evidence/final/dark-ime.png
docs/ui-refinement/ui-03/evidence/final/dark-multiline.png
docs/ui-refinement/ui-03/evidence/final/dock-home.png
docs/ui-refinement/ui-03/evidence/final/dock-models.png
docs/ui-refinement/ui-03/evidence/final/dock-more.png
docs/ui-refinement/ui-03/evidence/final/drawer-01.txt
docs/ui-refinement/ui-03/evidence/final/drawer-02.txt
docs/ui-refinement/ui-03/evidence/final/drawer-03.txt
docs/ui-refinement/ui-03/evidence/final/drawer.png
docs/ui-refinement/ui-03/evidence/final/font200-drawer.png
docs/ui-refinement/ui-03/evidence/final/font200-home.png
docs/ui-refinement/ui-03/evidence/final/geometry.txt
docs/ui-refinement/ui-03/evidence/final/history-01.txt
docs/ui-refinement/ui-03/evidence/final/history-02.txt
docs/ui-refinement/ui-03/evidence/final/history-03.txt
docs/ui-refinement/ui-03/evidence/final/interaction-half-speed.mp4
docs/ui-refinement/ui-03/evidence/final/interaction.mp4
docs/ui-refinement/ui-03/evidence/final/keyboard-01.txt
docs/ui-refinement/ui-03/evidence/final/keyboard-02.txt
docs/ui-refinement/ui-03/evidence/final/keyboard-03.txt
docs/ui-refinement/ui-03/evidence/final/keyboard-04.txt
docs/ui-refinement/ui-03/evidence/final/keyboard-05.txt
docs/ui-refinement/ui-03/evidence/final/keyboard-06.txt
docs/ui-refinement/ui-03/evidence/final/keyboard-07.txt
docs/ui-refinement/ui-03/evidence/final/keyboard-08.txt
docs/ui-refinement/ui-03/evidence/final/keyboard-09.txt
docs/ui-refinement/ui-03/evidence/final/keyboard-10.txt
docs/ui-refinement/ui-03/evidence/final/landscape-drawer.png
docs/ui-refinement/ui-03/evidence/final/landscape-home.png
docs/ui-refinement/ui-03/evidence/final/light-home.png
docs/ui-refinement/ui-03/evidence/final/memory-1.txt
docs/ui-refinement/ui-03/evidence/final/memory-2.txt
docs/ui-refinement/ui-03/evidence/final/memory-3.txt
docs/ui-refinement/ui-03/evidence/final/memory-settling-1.txt
docs/ui-refinement/ui-03/evidence/final/memory-settling-2.txt
docs/ui-refinement/ui-03/evidence/final/navigation-01.txt
docs/ui-refinement/ui-03/evidence/final/navigation-02.txt
docs/ui-refinement/ui-03/evidence/final/navigation-03.txt
docs/ui-refinement/ui-03/evidence/final/normalized-geometry.txt
docs/ui-refinement/ui-03/evidence/final/perfetto-summary.json
docs/ui-refinement/ui-03/evidence/final/personalized-reduced-motion.png
docs/ui-refinement/ui-03/evidence/final/recording.txt
docs/ui-refinement/ui-03/evidence/final/rtl-drawer.png
docs/ui-refinement/ui-03/evidence/final/rtl-home.png
docs/ui-refinement/ui-03/evidence/final/settled-idle.txt
docs/ui-refinement/ui-03/evidence/final/three-button-home.png
docs/ui-refinement/ui-03/evidence/final/three-button-ime.png
docs/ui-refinement/ui-03/evidence/final/warm-home.png
docs/ui-refinement/ui-03/evidence/pre-rtl-fix/keyboard-01.txt
docs/ui-refinement/ui-03/evidence/pre-rtl-fix/keyboard-02.txt
docs/ui-refinement/ui-03/evidence/pre-rtl-fix/keyboard-03.txt
docs/ui-refinement/ui-03/evidence/pre-rtl-fix/keyboard-04.txt
docs/ui-refinement/ui-03/evidence/pre-rtl-fix/keyboard-05.txt
docs/ui-refinement/ui-03/evidence/pre-rtl-fix/keyboard-06.txt
docs/ui-refinement/ui-03/evidence/pre-rtl-fix/keyboard-07.txt
docs/ui-refinement/ui-03/evidence/pre-rtl-fix/keyboard-08.txt
docs/ui-refinement/ui-03/evidence/pre-rtl-fix/keyboard-09.txt
docs/ui-refinement/ui-03/evidence/pre-rtl-fix/keyboard-10.txt
docs/ui-refinement/ui-03/evidence/tests.txt
```
