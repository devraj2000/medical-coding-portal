# Security baseline

- OIDC authentication, MFA for privileged users, short-lived tokens.
- RBAC plus encounter assignment and tenant authorization on every request.
- PostgreSQL RLS as defence in depth; app DB role must not bypass RLS.
- Set tenant context transaction-locally; test connection-pool isolation.
- TLS in transit; encryption for database, backups and object storage.
- Secrets in Vault/managed secret store; never commit credentials.
- Upload allow-list, MIME sniffing, size limits, malware scan, quarantine and parser isolation.
- PHI-redacted logs/traces/metrics; no raw documents or prompts in telemetry.
- Append-only audit events, access monitoring, retention and verified deletion.
- Private network and egress allow-list for model/vendor calls.
- Encrypted backups, restore drills, documented RPO/RTO.
- Threat-model IDOR, cross-tenant retrieval, prompt injection, SSRF and malicious files.

HIPAA applicability and compliance require customer/legal/security assessment, contracts and operational controls. Technical controls alone do not establish certification. No production PHI until risk analysis, BAA where applicable and approvals are complete.
