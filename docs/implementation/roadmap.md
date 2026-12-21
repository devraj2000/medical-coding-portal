# Delivery roadmap

## Phase 0 — Discovery
- TruCode API/SDK specification, sandbox and permitted capabilities.
- CPT/HCPCS and vendor content indexing/retrieval rights.
- Hybrid PHI boundary, BAA where applicable, residency and approved model.

## Phase 1 — Foundation
- Replace in-memory document map with repositories.
- Tenant/user/encounter/document/audit aggregates.
- OIDC, RBAC, tenant authorization and RLS.
- Encrypted object storage, quarantine and malware scan.
- Outbox and RabbitMQ worker.

## Phase 2 — Document intelligence
- OCR/layout extraction, page-level evidence.
- Clinical facts, negation, temporality and uncertainty.
- Human correction workflow.

## Phase 3 — RAG
- Source registry and licence enforcement.
- Versioned ingestion, semantic chunking, pgvector + keyword retrieval.
- Reranking, citation validation and evaluation.

## Phase 4 — Coding
- Code-set release resolver and deterministic validators.
- Separate inpatient/outpatient workflows.
- Append-only human decisions.
- Validated DRG grouper integration where licensed.

## Phase 5 — TruCode
- Vendor-approved adapter operations only.
- Sandbox contract tests and known-case reconciliation.
- Explicit fail-closed behaviour.

## Phase 6 — Enterprise hardening
- Threat model, penetration/load tests, backup/restore, DR, monitoring and UAT.
- Coding, security, privacy and customer sign-off.

Compilation is not clinical validation or production approval.
