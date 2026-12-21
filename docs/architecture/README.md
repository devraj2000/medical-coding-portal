# Enterprise CAC architecture

## Design
Keep a modular Spring Boot monolith initially. Domains: identity/tenant, encounter, document, clinical extraction, coding, RAG, encoder integration, review, audit and infrastructure. Extract workers/services only when scale or customer deployment boundaries require it.

## Workflow
Upload -> quarantine and malware scan -> OCR/layout extraction -> clinical facts and page-level evidence -> resolve code-set release by encounter/service date -> retrieve approved coding references -> generate candidates -> deterministic validation and permitted encoder operations -> qualified coder decision -> append-only audit.

## Trust boundaries
Clinical documents and retrieved passages are untrusted data, never instructions. Shared coding knowledge must not contain patient PHI. Every candidate records clinical evidence, coding citations, model/prompt/ruleset/code-set versions. Model confidence is not a calibrated probability. No AI-only billing-ready approval.

## Hybrid deployment
Keep PHI-bearing API, database, object storage, OCR and queues in the customer-controlled private environment by default. Cloud inference is disabled until provider, contract/BAA where applicable, residency, egress, minimum-necessary data and security review are approved.

## Persistence
PostgreSQL is the system of record; object storage holds binary files; pgvector plus keyword search indexes only permitted coding knowledge. Use outbox + RabbitMQ for reliable asynchronous processing. Enforce tenant authorization in application services and PostgreSQL RLS.

## Domain separation
ICD-10-CM, ICD-10-PCS, CPT, HCPCS and MS-DRG have separate versioned workflows. Resolve the applicable release by encounter date. DRG grouping must use a validated licensed/official grouper, never an LLM guess.
