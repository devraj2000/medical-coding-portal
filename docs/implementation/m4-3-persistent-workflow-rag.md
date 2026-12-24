# M4.3 — Persistent clinical analysis, decisions, token budget and RAG

## Delivery scope

- Persist each AI analysis, its model/prompt/schema versions, date/release context, temperature, estimated and provider-reported token usage, summary, facts, clarification questions and limitations.
- Persist code candidates separately from human decisions.
- Append coder accept/reject/edit/clarification events; never update or delete decision events.
- Require an independent reviewer (not the analysis creator) to approve or reject a run after candidate decisions are terminal.
- Enforce tenant and facility access in application queries and PostgreSQL FORCE ROW LEVEL SECURITY.
- Keep all candidate decisions as decision-support workflow; no automatic claim submission or coding finalisation.

## Spring AI and token controls

Spring AI 1.1.8 is managed by its BOM and is compatible with the repository's Spring Boot 3.5 line.

- `JTokkitTokenCountEstimator` estimates prompt tokens using CL100K_BASE.
- The estimate includes a 10% safety reserve plus 200 tokens for request/schema overhead; it is an estimate, not provider billing usage.
- Default maximum input budget: 6,500 estimated tokens.
- Default maximum output: 1,200 tokens.
- Default temperature: 0.1; the application clamps the configured value to 0.0–0.3 for repeatable clinical extraction.
- Document pages are ranked against the coder's question and selected within a 4,000-token page-evidence budget.
- Retrieved coding reference context is capped at 700 tokens.
- Provider-reported input/output usage is stored separately from the estimate.
- The Responses API request uses `store=false`; no prompt or response body is logged.

Environment settings:
- `AI_MAX_INPUT_TOKENS=6500`
- `AI_MAX_OUTPUT_TOKENS=1200`
- `AI_TEMPERATURE=0.1`
- `OPENAI_API_KEY` and `AI_ASSISTANT_ENABLED=true` are still required for analysis.

## RAG and vector database

The optional `rag` Spring profile enables Spring AI OpenAI embeddings and the PGVector VectorStore.

- Embedding model: `text-embedding-3-small`, 1,536 dimensions.
- Vector database: PostgreSQL + pgvector, HNSW cosine index.
- Only knowledge chunks joined to ACTIVE sources with `permitted_indexing=true`, a non-empty source version, a US/USA jurisdiction, and an effective date covering the service date can be embedded/retrieved.
- The query first uses PostgreSQL full-text search to select at most eight compact chunks; only missing or checksum-changed chunks are embedded.
- Similarity retrieval is tenant-filtered; the vector table also has FORCE RLS based on `metadata.tenant_id`.
- Every retrieved chunk is revalidated against current source status, indexing permission, jurisdiction, version, effective date and checksum before prompt inclusion.
- Patient documents are not embedded in this knowledge index. Page evidence remains sourced from the currently authorised document.
- If the service date is missing, RAG is skipped and code candidates remain withheld by M4.2.

Enable with:
```powershell
$env:SPRING_PROFILES_ACTIVE = "rag"
$env:OPENAI_API_KEY = "YOUR_KEY"
$env:AI_ASSISTANT_ENABLED = "true"
$env:RAG_ENABLED = "true"
```

The PostgreSQL deployment must provide the pgvector, hstore and uuid-ossp extensions. Migration V11 creates the RLS-protected `vector_store` table and does not ask Spring AI to create or replace the schema.

## Tenant-safe persistence

Migration V11 adds:
- `clinical_analysis_run`: analysis inputs/outputs and token/model metadata.
- `clinical_analysis_candidate`: evidence-backed suggestions.
- `clinical_analysis_event`: append-only analysis-created, coder-decision and reviewer events.
- `vector_store`: tenant-isolated Spring AI PGVector table.

All three workflow tables and the vector table use FORCE RLS. The audit event table has a database trigger that rejects UPDATE and DELETE. Run status is a workflow projection; the immutable event stream is the audit source.

## Operational / privacy boundary

- Do not send production PHI to an external model until the organisation has approved the provider, contractual terms, retention, region and privacy/security controls.
- API keys and embedding credentials must be stored in environment variables or the deployment secret manager, never source control or chat.
- Only source content with explicit indexing permission may be embedded. The system does not ingest arbitrary payer or licensed encoder content.
- TruCode descriptions remain reference lookups, not full code validation or release verification.
- Code-set release master data still requires verified official source files and checksums before it can be treated as authoritative.
