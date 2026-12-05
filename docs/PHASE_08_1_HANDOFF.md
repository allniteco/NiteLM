# Phase 08.1 owner handoff

## Legacy recovery

On a disposable device or profile, install the original NiteScan with a compatible delivery signature. Create a regular multi-page scan and vault records containing processed pages, originals and color masters. Enable a screen lock, verify the records in NiteScan, and export an independent protected v1 backup. Use the [signed upgrade procedure](PHASE_08_RELEASE.md) only with synthetic data and an accepted signing lineage.

After updating in place, open Settings and use **Export legacy documents**. Verify every referenced page and the `recovery-index.json` counts. For encrypted records, choose **Unlock and export legacy vault**, complete Android authentication and save to protected local storage. Verify recovered pages against the original synthetic data. The readable ZIP contains document and collaboration indexes, regular media and any requested authenticated vault copies. The legacy encrypted index, encrypted files and key stay in the original sandbox. No recreation or fallback key is attempted. A separately installed app cannot access that key.

This feature exports recovered data. NiteLM provides no scanner editing workflow. Unavailable keys, unsupported or oversized records, and missing references require recovery from the original app or separate backup. The older v1 backup validator remains available for archives. The new recovery ZIP is a preservation archive with its own format and is not a v1 NiteScan restore archive.

## Managed reporting and privacy hosting

After owner approval, use the [managed host and GitHub Pages setup](PHASE_07_HOSTING.md). Approve the policy's legal entity, contact, effective date, service providers and actual retention commitments. The HTML and bundled text now disclose local legacy recovery. Confirm the public HTML is reachable without a sign-in and that it matches the build. Leave placeholders out of publication.

On the authorized private host, run the following commands against its mounted database. The intake server has no network admin routes. Review the queue regularly and keep the output of `show` out of shared logs and chats.

```text
python -B tools/report_receiver.py --database /var/data/reports.sqlite --operator list
python -B tools/report_receiver.py --database /var/data/reports.sqlite --operator show --id <report-id>
python -B tools/report_receiver.py --database /var/data/reports.sqlite --operator review --id <report-id>
python -B tools/report_receiver.py --database /var/data/reports.sqlite --operator delete --id <report-id>
python -B tools/report_receiver.py --database /var/data/reports.sqlite --operator prune
```

Schedule daily pruning against the same mounted database. Independent pruning runs even without a new report. Confirm the HTTPS edge body-size and rate limits, provider log retention, disk and backup policy, operator access and deletion procedures. Send a synthetic app report through the approved URL and verify the exact receipt, duplicate handling, review, and deletion before enabling real intake. Active database deletion does not establish removal from host or backup copies.

## Play review and signing

Use the [manual signing runbook](PHASE_08_RELEASE.md) and [Play declaration worksheet](PHASE_06_PLAY_COMPLIANCE.md). Describe the new NiteScan recovery export as local, user-controlled and available after compatible upgrades where legacy records are present. Review retention and all distributed legacy tracks for Data Safety. The reviewer can exercise normal 0.8B offline inference and open the report preview in a fresh install. Provide approved synthetic migration reviewer evidence separately after rehearsing the upgrade. Keep production admission limited to the verified 0.8B file.
