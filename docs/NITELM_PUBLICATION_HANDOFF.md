# NiteLM 1.0.0 publication handoff

## Release identity

Launcher **NiteLM** · application ID `com.allniteco.nitescan` · versionName `1.0.0` · versionCode `43` · source namespace `com.allniteco.nitelm`. Development keeps its own application ID. This update adds offline AI chat and a legacy recovery export. It does not provide a scanner editor or a NiteScan backup-restore workflow.

The default unsigned release bundle at `app/build/outputs/bundle/release/app-release.aab` is 16,422,050 bytes with SHA-256 `235e5de087cfb984605243f67636d61020586b8a49cc75b80e9444a8aa971ced`. Bundletool confirmed the package, version and ARM64 payload. JVM tests and release lint passed. The bundle includes the Cloudflare HTTPS report receiver and Google Sites privacy URL, with the production model gate enabled. The default debug package is `com.allniteco.nitelm.debug`.

## Privacy and reporting

**Current hosting plan:** Use the [Cloudflare Free deployment](NITELM_REPORTING_FREE_TIER.md). The Render instructions below document the superseded option.

1. Use the [published NiteLM Privacy Policy](https://sites.google.com/view/nitelm-privacy-policy/home) in Play Console. The production build defaults to this URL. It returned HTTP 200 without an account and contains the AllNite Co. contact, download, reporting, retention and legacy recovery disclosures. Preserve the old NiteScan disclosure while those builds are distributed. Confirm the public policy still matches the actual hosted report service before signing.
2. Create one paid Render Python web service in your account using a private repo containing only [report_receiver.py](../tools/report_receiver.py). Keep automatic deploys off. Use a supported Python 3 runtime, an empty build command if the UI permits it (otherwise `python --version`), one instance, a 1 GB private persistent disk at `/var/data`, and health path `/healthz`. Render terminates HTTPS. Set the start command to:

   ```text
   python -B report_receiver.py --bind 0.0.0.0 --database /var/data/reports.sqlite
   ```

3. Use a Hobby workspace with one Starter web service and a 1 GB disk. The listed base cost is approximately US$7.25 per month before taxes or overages. Enable MFA for owner-only dashboard and shell access. Keep request-body logging off and confirm provider log retention. Render's edge handles DDoS mitigation. The receiver caps requests at 8 KiB, uses a five-second connection timeout, and applies a shared budget of 30 report attempts per minute with a burst of 10, returning 429 with Retry-After when saturated. This cap also affects legitimate reports during sustained abuse. The SQLite queue is capped at 10,000 records and prunes after 30 days on a sweep that runs at startup and hourly. No scheduled job or external database is needed. Monitor 429s, storage and health, and review reports regularly. Render disk snapshots are retained seven days. [Render pricing](https://render.com/pricing) · [Render disk](https://render.com/docs/disks) · [Render DDoS](https://render.com/docs/ddos-protection)
4. After you authorize deployment, return the public HTTPS `/report` URL and authorize a synthetic test. Verify `GET /healthz` returns 204. Submit a synthetic report from an isolated test build. Confirm the in-app success message and find its database row. Also POST one synthetic payload twice with the same UUID and matching `Idempotency-Key`. Expect 201 then 200 and `Report-Receipt` equal to that UUID on both. Reusing it with a different excerpt must return 409. Use the commands below in the Render Shell. Use an aged record in a disposable database to verify idle expiry. Keep report excerpts out of shared logs.

   ```text
   python -B report_receiver.py --database /var/data/reports.sqlite --operator list
   python -B report_receiver.py --database /var/data/reports.sqlite --operator show --id <synthetic-report-id>
   python -B report_receiver.py --database /var/data/reports.sqlite --operator review --id <synthetic-report-id>
   python -B report_receiver.py --database /var/data/reports.sqlite --operator delete --id <synthetic-report-id>
   python -B report_receiver.py --database /var/data/reports.sqlite --operator show --id <synthetic-report-id>
   ```

   The final command should return `"found": false`. Establish a monitored owner workflow for deletion requests. Use the submission time and excerpt description to locate the report without collecting a full chat.

## Sign manually and rehearse the upgrade

1. In Play Console's App bundle explorer, confirm the highest previously used versionCode. Owner-reported Play maximum is 2. The observed installed NiteScan code is 42. If Play shows a code of 43 or higher, choose a new unused code above both numbers. Also verify the Play app-signing and upload certificate SHA-256 fingerprints, policy standing and entitlement obligations.
2. Verify the public policy and sync Gradle. The release package, version and production URLs are configured by default. No identity-related Gradle properties are needed. If Play already has code 43 or higher, update `versionCode` in `app/build.gradle.kts` before generating a signed bundle.

3. Sync Gradle. Select **Build > Generate Signed Bundle / APK > Android App Bundle > :app > release**. Use the registered upload key and enter its credentials privately. Save to a fresh private directory, then run `jarsigner -verify -verbose -certs <signed.aab>`, `bundletool validate --bundle=<signed.aab>`, and `bundletool dump manifest --bundle=<signed.aab> --module=base`. Check the registered upload fingerprint, package, version, ARM64, and 16 KB alignment. Save the AAB SHA-256. [Android app signing](https://developer.android.com/studio/publish/app-signing)
4. On a **disposable device** install the original NiteScan using its original delivery signer. Enable screen lock, create a distinct synthetic multi-page document and vault entry, verify both open, and export a normal v1 backup. Save independent original fixtures and SHA-256 values. The normal backup excludes vault data.
5. Verify the original and rehearsal APKs with `apksigner verify --print-certs <apk>`. You need a higher-version rehearsal APK bearing the production delivery signer or an accepted signing lineage. An upload-signed AAB or debug APK cannot establish compatibility. If Google controls delivery signing, obtain a Play-delivered update through an owner-authorized testing path. Any upload and internal rollout is your separate action. With compatible local APKs only, use `adb -s <disposable-serial> install -r <rehearsal.apk>`. If rejected, stop and preserve the original test app.
6. In NiteLM Settings, select **Export legacy documents**, then **Unlock and export legacy vault**. Authenticate locally using the disposable device's original screen lock. Export to protected local storage and compare the normal and vault output with the synthetic originals. Verify the source still exists, and record counts, hashes and delivery signer. Validate entitlements and the decision for users who still need scanner editing. Keep live user devices out of this rehearsal.

## Play Console answers for NiteLM 1.0.0

Apply these answers to NiteLM's behavior. For package-wide Data Safety, merge any disclosures still required for distributed NiteScan releases. Use actual provider and edge behavior when answering the network metadata rows. [Data Safety guidance](https://support.google.com/googleplay/android-developer/answer/10787469)

| Form or field | Answer and evidence |
| --- | --- |
| Collects covered data | **Yes.** Messages → Other in-app messages: optional AI response excerpt, collected only by consent, not ephemeral, for app functionality and moderation/safety. The per-report UUID is a transaction reference, with no stable device or user identifier. |
| Shares that report data | **No** where Cloudflare acts only as the developer's contracted service provider. The developer retains the optional report. Confirm any additional processors before completing the form. |
| Model request metadata | The user initiates HTTPS downloads from Hugging Face and approved download hosts. Disclose IP or request metadata under the applicable types if provider practices make it collectable or shareable under the form. Confirm the provider use and any exemption before answering. Chats are absent from these requests. |
| Other collection | No in-app accounts, ads, analytics, uploaded chat history, or developer collection of locally exported files in NiteLM. User-directed sharing uses the user's selected destination. Verify legacy variants separately. |
| Encryption and deletion | NiteLM uses HTTPS for off-device data in these flows. **User can request deletion** once the inbox and operator process are confirmed. No account creation or account deletion flow applies to NiteLM. |
| Ads / app access | **No ads** for NiteLM. All chat features are accessible without sign-in. Model download and compatible storage/hardware are needed. The legacy vault requires an eligible upgrade and original device authentication. |
| Target audience and content rating | Propose **18+** for unrestricted text chat, subject to owner confirmation. Complete the actual IARC questionnaire describing interactive AI-generated text, safety controls, external sharing and foreseeable outputs. Use the assigned rating. |
| AI-generated content | Offline text-to-text chatbot. The app checks inputs and contextual data and reviews a complete generated reply before display. Users report from the assistant message menu with a preview and consent. The rules have known language and paraphrase limits. Developer triages reports to improve safeguards. |
| Foreground service | **Data sync / user-initiated model download.** Download starts after explicit approval. Visible progress and pause/cancel support user control. A stopped transfer leaves the model unavailable until completion and integrity verification. Attach a recording of the real workflow and resulting activation. |
| Listing, devices and licenses | Disclose offline AI, approximately 533 MB model transfer, one enabled model, ARM64 and min SDK 26. Review the device catalog and limit tester invitations to verified hardware. The GGUF is downloaded separately, with upstream licensing and attribution retained. Declare AI-assisted store assets based on actual assets used. |

## Reviewer instructions

No login or code is needed. Open **Model Store**, approve the approximately 533 MB download of **Qwen3.5 0.8B**, then activate it. In Chat, ask “Explain how to care for a basil plant.” After the reply, disconnect networking and ask a different benign question. Reconnect, open the assistant message's menu, select **Report AI response**, review the excerpt and send a synthetic report. Confirm the receipt message. Find the policy in **Settings > Privacy Center**. Exercise legacy export only on a disposable signed-upgrade fixture with synthetic data.

## Release notes

NiteLM 1.0.0 adds on-device AI chat. Download the starter model once, then chat offline. Save and organize conversations locally, share selected replies, and report offensive AI responses from the message menu. If you are updating from NiteScan, eligible devices can export supported legacy documents and unlocked vault records. This release does not include document scanning or editing.
