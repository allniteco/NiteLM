# UI-01 scope protection

Phase UI-01 changes are confined to this documentation directory and synthetic device evidence. The debug APK was built using the repository's existing device-test suffix support. The isolated package makes fixture data independent of existing packages.

Future changes may touch UI layout, gesture presentation, motion, visual assets and rendering. Preserve actions, navigation semantics, back handling and message behavior. Keep inference/native libraries, models, downloads, safety and validation, persistence formats/migrations, network/reporting/privacy, business rules, signing, release configuration, application identity and store metadata outside the work.

Before staging, check the diff and artifact contents, verify the source checkpoint is on the existing GitHub branch, and stage this directory explicitly. Keep private device identifiers, user conversations, logs unrelated to rendering, signing material and pre-existing artifacts outside evidence. Preserve the source checkpoint for comparison.

A reference-derived implementation must retain recognizable NiteLM branding and its own layout details and visual assets. Audit candidate licenses at the exact consumed revision before introducing anything new.
