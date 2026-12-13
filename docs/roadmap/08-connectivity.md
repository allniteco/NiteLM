# 08 · Optional connectivity

This phase is conditional on demonstrated demand and review. Core local phases have no dependency on it.

## Implementation

- Add connectivity/{ConnectionRepository,EndpointPolicy,ConnectionClient,ConsentScope}.kt and Android-only settings under ui/Screens.kt. Reuse Phase 07 capabilities, existing TLS posture and OkHttp only if compatible and locked. Keep connectivity behind a local feature gate and a separate user enablement per connector. Choose one read-only use case, such as fetching a user-pasted HTTPS page into a draft. Preference and storage are separate from model distribution and report submission.
- Validate transport and destination, forbid embedded credentials, reject unsupported schemes and bound bytes, redirects, elapsed time and MIME. Reapply destination validation to each redirect and connection; web import rejects private/link-local/loopback destinations. Never auto-follow links found in imported content. A separately approved manually configured LAN service would use an explicit origin policy and a verified TLS story. No global cleartext exception.
- Show destination, exact categories of data sent and whether installed provider can see prompts/sources/memory. Default context is minimum. Never attach files or memories by default. No local-to-cloud failover. Save secrets with Android Keystore-backed authenticated encryption and redact error bodies/logging. Connection revocation cancels active work and wipes credentials. Keystore failure returns to disconnected.
- Evaluate MCP or external inference only after proving the first connector. Restrict remote tool schema and capability discovery, selected-project scopes, explicit permission, timeouts and tool budgets. No desktop transports or runtime extensions. Scheduled refresh requires an explicit user opt-in, ordinary bounded Android job constraints and visible stale state. Public hosting, remote control and account infrastructure are excluded.

## Gates and rollback

Add ConsentScopeTest, EndpointPolicyTest, CredentialLifecycleTest and OfflineIsolationTest. Use fake endpoints and a controlled fixture network. Verify transport fail-closed, redirects, connectivity loss, revoked token, rate limits, no unexpected background retries, and zero egress for local-only journeys. Record p95 local request startup remains within Phase 00 baseline guardrail when feature installed or disabled. Roll back by disabling entry and canceling jobs, retain previously imported local documents, and offer delete credentials and data. Complete privacy policy/Data safety review before shipping.
