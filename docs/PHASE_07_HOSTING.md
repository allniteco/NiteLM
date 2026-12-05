# Hosting handoff

## Managed report intake

The local receiver uses Python's standard library and SQLite. Render is a candidate for a manually created web service with edge-terminated HTTPS, a persistent disk, and one instance. Its edge forwards HTTP inside the managed service environment. Disable automatic deployment and choose the region and paid disk plan only after approval. See [Render web services](https://render.com/docs/web-services) and [persistent disks](https://render.com/docs/disks).

Use a supported Python runtime, mount the private disk at `/var/data`, and set the start command to `python -B tools/report_receiver.py --bind 0.0.0.0 --database /var/data/reports.sqlite`. The process reads the managed `PORT` value. Use `/healthz` as the health check. Restrict operator access to the single service instance and disk. No admin data route is exposed. The app should point to the approved HTTPS `/report` path via `nitelmReportUrl`.

Before opening intake, verify edge request size and rate limits, confirm proxy and disk retention and deletion, and test that receipts persist across restarts. Set a scheduled deletion process for idle periods, and establish monitored moderation access. Verify device receipt with a synthetic excerpt and its duplicate. The SQLite receiver's idempotency and storage cap do not replace edge abuse limits or moderation operations.

## GitHub Pages privacy policy

Use the prepared `docs/privacy-policy/index.html` in a dedicated Pages repository or an explicitly approved publishing branch. Publish only the policy assets. The listing entity, monitored privacy contact, effective date and verified retention commitments must be approved before publication. Use an HTTPS URL with no sign-in and verify it from a clean browser before injecting `nitelmPrivacyUrl`. Read [GitHub's publishing-source instructions](https://docs.github.com/en/pages/getting-started-with-github-pages/configuring-a-publishing-source-for-your-github-pages-site).

No cloud service, Pages workflow or public URL has been activated.
