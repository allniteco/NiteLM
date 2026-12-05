# Phase 08 release checkpoint

## Baseline

- Feature freeze. Preserved the existing 128 working-tree entries and prior checkpoints.
- OnePlus Nord CE5 is connected. Production applications and user data are outside the migration rehearsal.
- Prior evidence identifies installed NiteScan code 42 as a local observation. The Play track ceiling, app signing lineage, upload key, policy standing, installs and entitlements are still unverified.
- No authorized public deployment, submission or publication is in scope.

## Revised scope and build configuration

- The owner will verify Console history and entitlements and handle credential access, signing and publication. Earlier Console inspection was stopped and is not used to close those gates.
- Added explicit production validation for the owner-verified Play version ceiling, a greater release version code, and approved HTTPS reporting and privacy-policy URLs. The existing laboratory package mapping, ARM64 restriction and separate debug application ID remain available.

## Build and preservation evidence

- Final cache-free ARM64 build passed in 55 seconds with 149 tasks executed. The local unsigned candidate uses `com.allniteco.nitescan`, laboratory versionCode 43, min SDK 26, target SDK 37, and ARM64. Namespace remains `com.allniteco.nitelm`. APK 16 KB ZIP alignment passed.
- AAB 16,416,258 bytes, SHA-256 `1c6af2563d3cf23141e8fe1ff5f98e8c02f802e37117431c46381d9c98d2c7d4`. Jarsigner verified it is unsigned. The unsigned release APK is 18,728,356 bytes and the development APK is 22,566,610 bytes.
- All 31 JVM tests passed. Both lint variants passed with 40 warnings and no errors. Synthetic production checks rejected missing Play ceilings, stale version codes and missing endpoints, and accepted a valid placeholder configuration without contacting any endpoint.
- Added a read-only backup preflight. It accepted a valid disposable NiteScan v1 archive and rejected five malformed fixtures, including an outside reference and a traversal path. No real backup was read, extracted or restored. The scanner, vault and signed same-package rehearsal are still open.
- Local synthetic report receipt, retry deduplication, expiry and operator deletion passed. This does not verify live HTTPS hosting, retention operations or moderation ownership.
- Wrote the manual Android Studio signing and disposable migration walkthrough in `docs/PHASE_08_RELEASE.md`. Production signing work is reserved for the owner.

## Final model admission and artifact verification

- Explicit production release builds admit only enabled pinned GGUF bytes before native import or activation. Production staging is bounded to the largest enabled artifact. Manual import of the approved 0.8B file is supported. Unknown and disabled models are rejected. Development builds retain their previous validation path. Verified the production BuildConfig flag with synthetic non-live URLs.
- Final cache-free build after the gate took 50 seconds with 149 executed tasks. All 33 JVM tests passed. Both lint variants have 0 errors and 40 warnings.
- Final unsigned laboratory AAB supersedes the earlier checkpoint artifact. It is 16,417,628 bytes and SHA-256 `ac152525d57af4557dd186f8f00fe217f9cda32ad0360b822f403d10d5d0741b`. Bundletool validation passed and reports PAGE_ALIGNMENT_16K. The base manifest resolves to `com.allniteco.nitescan`, code 43 for the lab, min SDK 26, target SDK 37, and `com.allniteco.nitelm.MainActivity`. The package has no production signature.

## Handset and stress evidence

- The isolated OnePlus QA package passed 18 focused regressions in 125.171 seconds and the offline import/chat flow in 38.526 seconds. An 18-prompt 0.8B stress run passed in 96.873 seconds with identical hashes within each fixture, 762,475 KiB peak sampled PSS and thermal status 0 throughout its endpoints. The device was USB-powered. Original networking settings were restored.
- After the last build, reinstalled only the isolated QA package and its instrumentation companion. Native startup, invalid-model rejection and both report transport cases passed in the final artifact's targeted device run.

## Verdict and remaining gates

| Gate | Status | Evidence or dependency |
| --- | --- | --- |
| Package, namespace, build and archive alignment | VERIFIED | Unsigned lab build and manifest validated. |
| Production model admission | VERIFIED | 0.8B only. Tests cover known-valid, wrong-size, wrong-hash and disabled entries. |
| Local backup preflight and report protocol | VERIFIED | Synthetic fixtures only. |
| Legacy scanner and document/vault continuity | FAILED | No NiteScan schema reader or scanner surface in current NiteLM. No vault continuation verified. |
| Signed migration and final AAB signature | BLOCKED | Owner-only signing, compatible delivery certificate, and disposable upgrade rehearsal. |
| Play version history, standing, installations and entitlements | BLOCKED | Owner verification. Code 43 is laboratory-only. |
| Live report delivery, moderation and privacy hosting | BLOCKED | Approved endpoints, public policy details, retention, deletion and operational ownership. |
| Play declarations and reviewer evidence | BLOCKED | Owner-submitted declarations, final disclosures, foreground-service video and target-OS evidence, device catalog and Play offering. |
| AI coverage and native parser qualification | BLOCKED | Broader multilingual adversarial and false-positive evaluation, sanitizer fuzzing and parser isolation. The production allowlist reduces exposure to arbitrary native model inputs. |
| Device, performance and distribution qualification | BLOCKED | Galaxy A15, physical ARM64 16 KB, sustained and unplugged qualification, frame/ANR/accessibility coverage, real HTTP 429 and actual full storage. 2B, 4B and 9B remain disabled. |

Production verdict is NO-GO. No owner signing credentials were accessed. No production artifact was signed, and nothing was submitted, deployed or published.
