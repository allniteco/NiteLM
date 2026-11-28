# Download security audit

Tests exercise canonical catalog validation, rollback floors, duplicate keys, URL scheme and credential rejection, real Ed25519 tampering and wrong-key rejection. The local model importer checks file type, preflight bounds, the expected checksum of named artifacts, available storage and duplicate content. A digest-based private filename prevents untrusted document names from becoming installation paths.

The Android network transport has not been integrated. Redirect policy, invalid Content-Range, concurrent network workers, recovery after process death and revocation remain unverified on Android. Native parser attack surface remains in the app process. Known hashes and a signed catalog do not replace defensive native parser verification. No signing secrets or repository credentials are present in the tested pipeline.
