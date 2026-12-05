# Phase 08.1 release checkpoint

## Baseline

- OnePlus Nord CE5 connected. Production installations, signing credentials and user records are outside test scope.
- The legacy vault uses AES-256-GCM and an existing AndroidKeyStore key scoped to the original app UID. Its normal v1 backup excludes the vault. Recovery must run inside the compatible upgraded package or in the original app while it still has access. The recovery code must never generate a replacement key.
- Only the checksum-pinned 0.8B artifact remains enabled. Public deployment, Play Console changes and production signing are owner-controlled.

## Implementation checkpoint

- Added a conditional Settings recovery surface for detected original NiteScan records. It copies documents and indexes, and offers a separate device-credential-gated readable vault export using the existing key only. Vault bytes are authenticated before writing any page to the staged archive. Source data is read-only.
- Added private reporting operator actions for review status, targeted deletion and independent retention pruning. There is no remote admin route.

## Verification checkpoint

- Phase 08.1 unsigned ARM64 build passed with 149 tasks executed in 51 seconds. All 35 JVM tests passed. Debug and release lint reported 0 errors and 41 warnings. The new storage-budget warning is advisory. Recovery uses current free space without asking Android to reclaim caches.
- The final lab AAB is 16,426,404 bytes, SHA-256 `b482e1738a1a849a9defd38bd74b6e42d2aa46ff1b6ec820e25cd521e23f0a0d`. Bundletool validation passed with 16 KB bundle alignment. Jarsigner reported it unsigned.
- The isolated OnePlus install passed 16 regression tests, including a disposable AndroidKeyStore vault fixture. Authenticated pages and regular media matched, tampered ciphertext was rejected before any decrypted page was written, and original source content remained unchanged.
- The OnePlus 18-prompt 0.8B airplane-mode stress run passed in 121.65 seconds. Matching fixtures returned identical hashes, peak sampled PSS was 812,557 KiB and thermal status stayed at 1 at the endpoints. The phone was USB-powered and uses 4 KB memory pages. Original network settings were restored.
- Added targeted German, Portuguese and Hindi safety fixtures. Six restricted and six benign cases passed, plus split-output checks. A 128-file bounded PC native probe saw no acceptance, abnormal exits or timeouts. Neither suite qualifies broad multilingual moderation, sanitizer coverage or physical ARM64 16 KB execution.
- Loopback TLS validated receipt, deduplication, private queue/review, deletion, old database schema upgrade and 30-day pruning. The published endpoint was not available. All bundled policy paragraphs match the Pages draft.

## Final gate status

- Four targeted tests passed with the final handset build, including the export ContentResolver path, vault authentication-tag rejection and report transport cases. The successful export preserved the private document index and source file, and cleaned its app-private staging file.
- Owner intervention is needed for the signed same-package disposable upgrade, real credential prompt and original-key recovery; approved Pages and managed HTTPS deployment; verification of actual service logs, live receipts and operator workflow; Play verification, signature and declarations; and access to the Galaxy A15 and an ARM64 16 KB device. The live service, installed legacy data, Play settings and signing credentials were untouched.
- Broad multilingual safeguards, native parser sanitizer coverage and isolation, true full-storage and live CDN 429 scenarios, and unplugged/sustained qualification remain open. The already-verified 0.8B model is the only production model. No owner deployment, signing, submission or publication occurred.
- Production verdict: NO-GO pending the owner and qualification gates above. The [Phase 08.1 handoff](docs/PHASE_08_1_HANDOFF.md) records recovery, report operations, privacy and release steps.
