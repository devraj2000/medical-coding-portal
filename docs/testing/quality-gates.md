# Quality gates

- Unit: release resolver, deterministic rules, mapping and workflow transitions.
- Integration: PostgreSQL/pgvector, RabbitMQ and object storage via Testcontainers.
- Security: tenant isolation, pooled-connection reuse, IDOR, prompt injection, SSRF and malicious uploads.
- TruCode: contract tests against vendor-approved sandbox fixtures only.
- RAG: Recall@K, Precision@K, MRR/nDCG, citation exactness, effective-date accuracy and unsupported recommendation rate.
- Coding: expert-reviewed inpatient/outpatient cases, code-system-specific accuracy, sequencing, principal diagnosis and grouper agreement.
- Operations: load, queue recovery, backup restoration and disaster-recovery exercises.

Release gates require coding leadership, security, privacy, vendor and customer approval. Compilation alone is not clinical validation.
