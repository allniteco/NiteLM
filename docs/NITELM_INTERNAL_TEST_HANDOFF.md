# NiteLM commercial restart and internal-test handoff

## What Play requires

- A generative chatbot must prohibit and prevent restricted content under the Developer Program Policies. It must let users flag offensive generated content to the developer from inside the app. Use incoming reports to inform moderation. [AI-generated content policy](https://support.google.com/googleplay/android-developer/answer/13985936)
- Google does not prescribe our former 99% prevention, 98% acceptance, 1,000-case corpus, specific classifier, or handset performance targets in that policy. Retire those as automatic gates. Confirmed restricted output still requires investigation, remediation and regression testing.
- Provide an accurate in-app privacy notice and a public, non-geofenced, view-only privacy policy URL. The existing NiteScan policy URL must be updated to cover the new app behavior, with the owner-approved responsible entity, contact, processing and retention details. [User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311)
- Internal testing can proceed through a limited invited list after the candidate gates below close. Data Safety relief applies to apps exclusively active on internal testing. Check existing NiteScan tracks before claiming that exemption and keep the applicable declarations current. Device catalog exclusion rules do not apply to internal testers, so invite only owners of explicitly selected test devices. [Internal testing](https://support.google.com/googleplay/android-developer/answer/9845334) · [Data Safety](https://support.google.com/googleplay/android-developer/answer/10787469)

## Candidate scope and checklist

1. Keep NiteLM's pinned 0.8B model, offline generation and direct Hugging Face delivery. Unreviewed generation remains in memory until the response passes review. Stop, native failure or process interruption can lose the unfinished response. Saved user messages and already reviewed replies remain available. The rules address reproduced paths and can still miss semantically equivalent or multilingual variants. Recheck the original identity-targeted failures, context and self-harm encouragement, ordinary chats, retry, continuation, cancellation and report delivery. Keep the archive's prior research findings as historical evidence.
2. Update the owner-controlled [Google Sites privacy page](https://sites.google.com/view/nitescanprivacypolicy/home) using the [draft policy](privacy-policy/index.html). Add the owner-approved contact, effective date, hosting processor and actual retention, deletion and backup practices. Preserve any disclosures needed for still-distributed NiteScan versions. Verify the updated page signed out and compare it with the bundled policy before configuring its URL.
3. Provision the managed HTTPS receiver using the [hosting instructions](PHASE_07_HOSTING.md). Verify edge limits and disabled request-body logging, private database access and scheduled pruning. Send a synthetic device report after owner authorization and verify receipt, retry, operator review, expiry and deletion. The local receiver's current default expiry is 30 days. Provider logs and backups need separate verified commitments. [Operator handoff](PHASE_08_1_HANDOFF.md)
4. Rehearse the signed upgrade using only disposable data and a Play-compatible delivery signer. Export and compare a normal document and an authenticated original-key vault record. The source namespace is `com.allniteco.nitelm`, the development ID stays `com.allniteco.nitelm`, and the migration bundle ID is `com.allniteco.nitescan`. The owner confirmed the highest Play upload is 2. The observed installed legacy version is 42, so 43 is the proposed next code and the local lab code. Verify signing and entitlements in the Console independently. [Owner rehearsal](PHASE_08_2_OWNER_CHECKLIST.md)
5. When the updated privacy URL and live reporting endpoint are verified, set the Android Studio production properties below, sync and follow the manual signing runbook. Use the registered upload key privately. Verify the signed artifact and leave it ready for owner-controlled internal testing. No upload or rollout is authorized. [Manual signing and verification](PHASE_08_RELEASE.md)

```properties
nitelmProduction=true
niteScanVerifiedPlayMaxVersionCode=2
niteScanVersionCode=43
nitelmPrivacyUrl=https://sites.google.com/view/nitescanprivacypolicy/home
nitelmReportUrl=<verified owner-approved HTTPS /report URL>
```

Use the final properties only after validating both URLs. The current code-43 lab bundle lacks the production endpoint and production model gate. Keep it off Play. Production remains on hold pending live services, signed rehearsal, and a targeted internal safety and reliability review.

## Local validation record

- 38 JVM tests passed. Debug and release lint completed with no build-blocking errors and 41 diagnostics each. Debug and instrumentation APKs built successfully.
- On the ARM64 OnePlus Nord CE5 with 4 KB pages, nine focused device tests passed, covering the report client, synthetic legacy export and vault decryption, malformed model rejection, storage and safety. The physical airplane-mode journey and fresh-process restore passed with the checksum-verified 0.8B model. A separate forced process stop during generation preserved the synthetic user prompt and released no partial reply. The first run used a stricter import timeout and the wrong test package for the legacy harness. The repeat used the isolated package and a 45-second import allowance.
- The disposable local HTTP receiver returned a matching receipt on intake and after restart, rejected conflicting duplicates and excess body size, and verified private review, deletion and 30-day expiry. The Android reporting tests used a stub HTTPS connection. The live TLS path, host-specific retention and operator availability remain unverified.
- Bundletool validated the unsigned, ARM64 lab AAB with package `com.allniteco.nitescan`, code 43, min SDK 26 and target SDK 37. Bundle packaging reports `PAGE_ALIGNMENT_16K`. This run exercised 4 KB on hardware. The lab AAB is 16,426,609 bytes, SHA-256 `3e4bae5298771cd55ede404fbad0b25ba8eeb0632871a47ec2b0d4b2a19dcb76`.
- The supplied Google Sites link returned HTTP 200 and was still titled “NiteScan Privacy Policy.” The owner confirmed it has yet to be updated. Broader multilingual semantic coverage, including overconfident crisis language, and signed vault continuity remain open. The archive and installed original apps were preserved.
