# Phase 08.2 owner qualification checklist

## 1. Signed migration with the original vault key

Use a separate physical test device or a fresh disposable emulator. A second profile on the production phone is unsuitable because replacing a package can change its installed code for other profiles on that device.

1. Install or use the original production-delivered NiteScan on the disposable target. Confirm `com.allniteco.nitescan`, note its versionCode, and use `apksigner verify --print-certs <original.apk>` on a copy of the installed base APK to identify the delivery signer. Record only the public fingerprint.
2. Set a screen lock on the disposable target. Create one synthetic multi-page scan and one synthetic vault entry from a distinct fixture. Open both in NiteScan and retain readable fixture copies or their SHA-256 hashes. Export a protected normal v1 backup before the update. The v1 ZIP excludes the vault.
3. Supply a higher-version APK from an owner-approved rehearsal path, signed with the same delivery signer or a valid Android signing lineage. If Google alone controls the delivery key, stop here until you have an authorized way to obtain a compatible rehearsal APK. An upload-key signature, debug key, reinstall and copied ciphertext alone cannot prove vault continuity.
4. Verify the rehearsal APK's certificate and package before installing. On the disposable target only, use `adb -s <disposable-serial> install -r "<compatible-rehearsal.apk>"`. If Android rejects the update, stop and preserve the existing test installation.
5. Open NiteLM **Settings > Export legacy documents**. Then choose **Unlock and export legacy vault**, complete the Android prompt yourself, and select protected local storage. Verify the ZIP indexes and compare each exported fixture's bytes to the expected originals. Record the outcome and hashes of synthetic output only.

## 2. Public policy and reporting

1. Approve the listing entity, monitored privacy contact, effective date, processor details and retention commitments. Put the approved HTML from `docs/privacy-policy/index.html` in a dedicated Pages source and remove its draft notice after approval. Keep the Android privacy copy consistent. Enable HTTPS and verify the public policy in a signed-out browser. [GitHub Pages publishing source](https://docs.github.com/en/pages/getting-started-with-github-pages/configuring-a-publishing-source-for-your-github-pages-site)
2. In the approved managed host, provision one HTTPS instance with a private disk at `/var/data` and non-public operator access. Configure the start command and health route as shown in the [hosting handoff](PHASE_07_HOSTING.md). Verify request size and rate limits at the edge, request-body logging disabled, and an independent daily prune job that can reach the same database. Confirm disk, proxy and backup retention.
3. Return both approved public HTTPS URLs and confirm whether one synthetic test report, with retry under the same ID, may be sent. Keep provider credentials private. Confirm operator access by listing the receipt, reviewing the synthetic excerpt, marking it reviewed, deleting it, and confirming it is absent. Test the scheduled retention job with aged synthetic data in staging or a disposable database. No real report data is needed. [Operator commands](PHASE_08_1_HANDOFF.md)

## 3. Hardware and unplugged testing

On the OnePlus, connect the PC and phone to the same trusted Wi-Fi. Open **Developer options > Wireless debugging** on the phone. In Android Studio choose **Pair Devices Using Wi-Fi** and pair locally. Unplug USB and confirm ADB can still see the phone. Share neither the pairing code nor device credentials in chat. Connect an ARM64 16 KB device and the Galaxy A15 if available. [Android wireless debugging](https://developer.android.com/studio/run/device)

The current bench evidence covers an ARM64 OnePlus Nord CE5 (OP613BL1/CPH2719, MT6897, API 36, 4 KB pages) and separate x86_64 16 KB development-emulator checks. Only 0.8B is admitted. Before broad distribution, compare the owner-exported **Device catalog > Supported devices** list with tested hardware and verify any restrictions. Device exclusions apply to the existing app listing, so review how they affect current NiteScan users. Do not translate one handset result into blanket ARM64 qualification. [Play device targeting](https://support.google.com/googleplay/android-developer/answer/7353455?hl=en)

## 4. Production configuration and manual signing

Return the owner-confirmed highest Play versionCode and selected next code. The release must also exceed the observed local legacy code 42. Confirm Play policy standing, delivery and upload certificate fingerprints, and entitlements separately. Then use the Gradle production properties and Android Studio signing wizard in the [manual release runbook](PHASE_08_RELEASE.md). Enter all keystore information privately in the wizard. Review the unsigned configuration and final evidence before signing. Keep the installed package `com.allniteco.nitescan` and source namespace `com.allniteco.nitelm`.
