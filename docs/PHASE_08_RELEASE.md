# Phase 08 manual release handoff

## Before building a production candidate

1. In Play Console, select the exact package `com.allniteco.nitescan`. Record the highest used version code across all uploaded artifacts and tracks, existing active audiences and entitlement obligations, app-signing certificate history, registered upload certificate, and current policy standing.
2. Complete the legacy-access rehearsal below before authorizing any replacement. Keep the release on hold until the scanner and vault continuity decision is implemented and verified.
3. Approve the privacy text, listing entity, contact, effective date and retention commitments. Use the [hosting handoff](PHASE_07_HOSTING.md) for the GitHub Pages policy and managed HTTPS report receiver. Confirm real receipt, deduplication, operator moderation, expiry and deletion before supplying public URLs. See the [Play worksheet](PHASE_06_PLAY_COMPLIANCE.md) for reviewer steps and declaration drafts.

## Android Studio signing

In the Gradle user-home `gradle.properties` used by Android Studio, add these temporary non-secret properties. Replace each placeholder before syncing.

```properties
nitelmProduction=true
niteScanVerifiedPlayMaxVersionCode=<owner-verified integer>
niteScanVersionCode=<new integer greater than the Play ceiling and local code 42>
nitelmPrivacyUrl=<approved public HTTPS privacy policy URL>
nitelmReportUrl=<approved production HTTPS report endpoint>
```

Leave x86 development disabled. Sync with **File > Sync Project with Gradle Files**. Use **Build > Generate Signed Bundle / APK > Android App Bundle**. Select module `:app`. In the wizard, personally select the existing upload keystore and alias whose public certificate matches Play Console and enter the credentials privately. Clear any option to remember passwords. Select the **release** build type, choose a new private output directory, and complete the wizard. Remove the temporary non-secret production properties after the build and sync again for routine development. [Android Studio signing guide](https://developer.android.com/studio/publish/app-signing)

Verify the new file locally before any upload. `jarsigner -verify -verbose -certs <signed.aab>` must verify the signature. Compare the signer SHA-256 with the registered upload certificate in Play Console. Use `bundletool validate --bundle=<signed.aab>` and `bundletool dump manifest --bundle=<signed.aab> --module=base` to confirm package, code, minimum and target SDK. Check the bundle configuration for 16 KB page alignment and confirm ARM64 splits. Record the AAB SHA-256 and retain the exact reviewed artifact. The upload key and Play app-signing key have different roles in a Play App Signing rollout. [Play App Signing](https://support.google.com/googleplay/android-developer/answer/9842756)

## Data-preservation and migration rehearsal

1. Keep the original signed NiteScan app installed. On a disposable device or profile, install the same baseline distributed to the users being tested and create synthetic scans, multi-page documents, edited versions, collaboration records, vault entries, profile and form drafts. Verify they can be opened in the original app.
2. From NiteScan, export a v1 backup with originals and collaboration selected, and export independent readable copies using existing scanner features. Keep the copies on protected owner-controlled storage. Run `python -B tools/verify_nitescan_backup.py <archive.zip>` on each backup. Record the SHA-256 and counts. This preflight reads without extracting or restoring. It cannot cover vault content and cannot prove a successful restore.
3. Use the legacy app's supported vault access and owner-authorized export where available. Verify exported content is readable and protect plaintext separately. Document any unsupported vault/profile/draft continuity as a blocker. Ciphertext copies alone do not establish recovery.
4. First restore the synthetic backup in a second disposable NiteScan installation. Compare document counts and hashes, open each format, and exercise collaboration, scanner and protected records. Restore can overwrite document state, so use only the test installation.
5. After owner authorization and access to a compatible delivery signer, rehearse a same-package in-place update on the disposable installation. Use a strictly higher version and the installed app's signing certificate or accepted lineage. For Play-delivered users, rehearse a correctly Play-signed update through an owner-approved path. An APK signed only with the upload key cannot be assumed compatible with the installed APK. Preserve the baseline app and evidence if an update is rejected.
6. Confirm update acceptance, then use **Settings > Export legacy documents** and **Unlock and export legacy vault**. Compare the readable results against independently saved synthetic fixtures. The recovery tool reads supported legacy records and exports them, while scanner editing and the NiteScan restore workflow require the original app. Confirm entitlement and scanner continuity with the owner before replacing the publicly offered application.

## Release and reviewer evidence

- Package `com.allniteco.nitescan`, source namespace `com.allniteco.nitelm`, min SDK 26, target SDK 37, ARM64 release. The device catalog and offered APK splits require owner verification. Explicit production builds require an enabled, checksum-pinned model for both manual import and activation. The 0.8B model is the only admitted model. Development builds retain the existing custom import validation path.
- For the foreground service declaration, record a short video showing Model Store, approval of the approximately 533 MB download, foreground notification, pause and resume, cancellation, and the resulting available model state. The declaration should describe the user-initiated `dataSync` service and the effect of deferral or interruption. Rehearse denied notifications and Android timeout behavior on eligible devices. [Play foreground-service declaration guidance](https://support.google.com/googleplay/android-developer/answer/13392821)
- Use the Play worksheet for Data Safety, IARC, audience, AI asset disclosure, account/access and review instructions. Verify all claims against the actual release binary and deployed services before owner submissions.
