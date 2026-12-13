# Cross-phase acceptance matrix

Use this as the independent review index. Every failed row needs a reproducible fixture or a documented evidence blocker.

| Risk or user journey | Required probe | Evidence and phase |
| --- | --- | --- |
| Startup after upgrade | Install previous build, seed fixture via ordinary UI, update in place, verify project membership, active chat, preferences, models, search and exports. Repeat migration after forced kill and disk exhaustion. | Row counts, ID/order checks and screenshots of recovery. 00–01. |
| First-use storage and offline | Empty install on airplane mode, cancel planner, import reference GGUF through SAF, activate and chat. Turn network on for an authorized download test and stop/restart transfer. | Install journey, digest and cancellation timings. 00–01, 04. |
| Concurrency and native state | Rapid stop/send, unload during load, revoke feature while job running, background/resume, Android kill and relaunch. Use generation/lease IDs, committed sources and lifecycle traces. | No stale writes, stuck busy state, native dual-owner or lost terminal state. 01, 04, 06. |
| Citation integrity | Cite page content, edit source, move thread, refresh, branch, share, open original citation, then remove and purge. | Historical revision stays correct until purge. New answer cannot retrieve unassigned content. Invalid marker cannot open a source. 02–05. |
| Parser abuse and privacy | Synthetic malformed inputs, incorrect MIME, truncated PDF/ZIP, excessive expansion, revoked cloud-backed grant, duplicate imports, prompt-like document content, EN/BN text. | Graceful bounded failure, no unexpected network, authenticated archive paths, private staging cleanup. 02–03, 05. |
| Device fit | Small context, thermal severe event, low memory while indexing, slow storage, pending DownloadWorker while voice runs. Rotate and background foreground repeatedly. | Clear runtime reason, resumable work, no ANR or data loss, PSS/latency measurements. 00, 03–04, 06. |
| UI regression | Compare the same fixture in light/dark, compact/expanded, 200% fonts, Bangla/RTL, TalkBack, keyboard traversal, predictive back, denied microphone and rotating mid-compose. | Normal state and edge-state screenshot set, semantic labels, focus restoration. 01–08. |
| Memory and export | Delete memory during active request, use private session, import/archive damage, collision and retry, revoke requested export URI. | Future prompts omit deleted memory, private session leaves no chat record, reports and export scope remain explicit. 05. |
| Tool authorization | Ask for a scoped read, then pass an unregistered tool name or another project's ID from synthetic content. Dismiss confirmation during generation. | Only registered user-authorized actions run. No stale callback side effects. 07. |
| Connection opt-in | Cold launch, local chat, remote request preview, deny, allow read-only fixture, lose network, revoke and relaunch. | Zero local egress during local journeys, only consented payload goes out, no credentials remain after revocation. 08. |

## Implementation boundaries

- Desktop-specific tray, global hotkeys, widgets, server management, scripted plugins, tenant controls and screen monitoring have no implementation phase. Closest Android adaptations are launcher shortcuts, explicit share-in, project isolation, and user-invoked workflows.
- Image generation, custom training and vector-server integration are backlog research only. Require a primary Android use case, artifact rights, working-set estimate, offline recovery plan, and a measurable benefit before writing a phase handoff.
- Android release support means the supported minimum OS and ABI keep the core functionality. Optional models, packs and technologies can have narrower qualification when the app explains the limit and preserves a useful offline path.
