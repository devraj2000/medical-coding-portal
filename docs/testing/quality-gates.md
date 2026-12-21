# Quality gates

- Unit: release resolver, deterministic rules, mapping and workflow transitions.
- Integration: PostgreSQL/pgvector, RabbitMQ and object storage via Testcontainers.
- Security: tenant isolation, pooled-connection reuse, IDOR, prompt injection, SSRF and malicious uploads.
- TruCode: contract tests against vendor-approved sandbox fixtures only.
- RAG: Recall@K, Precision@K, MRR/nDCG, citation exactness, effective-date accuracy and unsupported recommendation rate.
- Coding: expert-reviewed inpatient/outpatient cases, code-system-specific accuracy, sequencing, principal diagnosis and grouper agreement.
- Operations: load, queue recovery, backup restoration and disaster-recovery exercises.

Release gates require coding leadership, security, privacy, vendor and customer approval. Compilation alone is not clinical validation.


## Implemented unit-test baseline

The Maven test source set is `backend/src/test/java`; `mvn clean verify` runs these tests before the build can pass.

Current focused tests cover:
- TruCode code-description lookup: disabled state, required inputs, optional service date, bearer header and JSON mapping.
- TruCode metadata lookup: bearer header and response mapping.
- OAuth token provider: client-credentials form, token caching, missing configuration and malformed token response.
- TruCode adapter: advertised capabilities and explicit failures for unsupported operations.
- Document controller: supported upload, empty/unsupported file rejection and document retrieval/not-found behavior.

Tests use mocked HTTP responses and temporary local storage. They do not call the live TruCode or OpenAI services.

## Remaining test work before production

- Add database integration tests for Flyway migrations, tenant row-level security and repository behavior using Testcontainers.
- Add controller-level MockMvc tests for HTTP status codes, multipart limits, error response shape and authorization.
- Add security tests for tenant isolation, IDOR, PHI access, malware scanning and audit events.
- Add approved TruCode sandbox contract tests once the vendor confirms the OAuth endpoint, credential placement, customer identifier and scopes.
- Add UI-level tests for Vaadin navigation and coding-workspace interactions.
- Add OCR and AI suggestion tests using deterministic fixtures; never assert clinical correctness from model output alone.

Do not interpret this focused unit suite as complete production or clinical validation.
