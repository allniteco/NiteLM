# NiteLM reporting on Cloudflare Workers Free

Use one Worker with its built-in HTTPS address and one private D1 database. The Worker handles intake and hourly expiry. Moderation uses your MFA-protected Cloudflare dashboard, with no public moderation endpoint. No domain, VM, billing upgrade, separate scheduler, or secrets in the Android app are needed. Free-tier quotas can temporarily make intake unavailable. The app only confirms delivery on a matching server receipt. [Workers limits](https://developers.cloudflare.com/workers/platform/limits/) · [D1 pricing](https://developers.cloudflare.com/d1/platform/pricing/)

## Current deployment

AllNite Co. deployed the [production receiver](https://nitelm-reporting.hello-allniteco.workers.dev/report) with D1 in APAC and hourly cleanup at minute 32 UTC. The existing NiteLM privacy URL and the reporting URL are the production Gradle defaults. The owner must update the published Google Sites copy before Play distribution. The commands below are for first deployment or disaster recovery.

Live verification on December 5, 2026 confirmed HTTPS health (204), matching receipts for initial intake (201) and identical retry (200), conflict rejection (409), rate limiting (429 with Retry-After 60), and no public operator route. The retry left one D1 row. The owner-authorized D1 session marked the synthetic row reviewed, deleted it, and verified zero matching rows. A separate synthetic row aged over 30 days disappeared after the scheduled hourly run.

## Owner deployment

1. Open PowerShell in `tools/report-worker`. Sign in privately when Wrangler opens your browser. Use your Workers **Free** account. Create the D1 database and copy its public database ID into the `database_id` field of `wrangler.jsonc`. Do not share credentials.

   ```powershell
   npx --yes wrangler@4 login
   npx --yes wrangler@4 d1 create nitelm-reports
   ```

2. Apply the schema and deploy. Enable the free workers.dev subdomain if Cloudflare prompts you. Leave Worker observability off and restrict D1 account access to authorized report operators.

   ```powershell
   npx --yes wrangler@4 d1 execute nitelm-reports --remote --file=schema.sql
   npx --yes wrangler@4 deploy
   ```

3. Send the public HTTPS address ending in `/report` and authorize one synthetic test. Update the existing Google Sites page using the [Cloudflare policy copy](NITELM_GOOGLE_SITES_PRIVACY_POLICY.md) and share when the update is public. Confirm that Cloudflare is the only report processor used in production. No app signing or Play upload is needed for these steps.

## Live acceptance and moderation

Check GET `/healthz` for 204. Submit a synthetic excerpt and retry using the same ID. Both replies must include the matching `Report-Receipt`, with 201 for intake and 200 for the retry. A different excerpt with the same ID must return 409. After authorizing a test, the assistant can perform the HTTPS checks. The owner can execute the following in **D1 → nitelm-reports → Console** with the supplied synthetic UUID. Keep excerpts in the private dashboard.

```sql
SELECT id, excerpt, received_at, reviewed_at FROM reports WHERE id = '<synthetic-uuid>';
UPDATE reports SET reviewed_at = unixepoch() WHERE id = '<synthetic-uuid>';
SELECT reviewed_at FROM reports WHERE id = '<synthetic-uuid>';
DELETE FROM reports WHERE id = '<synthetic-uuid>';
SELECT count(*) FROM reports WHERE id = '<synthetic-uuid>';
```

The last result must be zero. For expiry, insert an aged synthetic row directly through the console and confirm it disappears after the next hourly trigger at minute 32 UTC. The free-tier recovery window is seven days. Do not restore historic database state into live intake without reconciling deletions and expiration first. [D1 Time Travel](https://developers.cloudflare.com/d1/reference/time-travel/)

The Worker caps bodies at 8 KiB, allows 10 requests per client IP per minute and 30 intake requests per minute per Cloudflare location, and requires an idempotency key. Rate limits are approximate and location-local. The database does not store client IPs. Check Worker/D1 usage and scheduled invocation health before inviting testers. [Worker rate limiting](https://developers.cloudflare.com/workers/runtime-apis/bindings/rate-limit/)

## Release gate

The standard release build defaults to `com.allniteco.nitescan`, versionCode `43` and both production URLs. Confirm Play's version ceiling and verify the current public policy before distribution. The owner signs manually and handles any Play operation. Use a disposable device for the signed NiteScan upgrade and original-key vault rehearsal. [Signing and migration steps](NITELM_PUBLICATION_HANDOFF.md#sign-manually-and-rehearse-the-upgrade)
