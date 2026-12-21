# Milestones 3 and 4 — Document Intelligence and AI Coding Agent

**Status:** Implementation plan; not a claim that these capabilities are already implemented.
**Target stack:** Java 21, Spring Boot 3.5.7, Vaadin 24.8.6, PostgreSQL, Flyway, Apache Tika, existing TruCode v3 adapter, OpenAI Responses API.

## Product outcome

Deliver a single Vaadin application where a coder can upload a clinical document, inspect extracted text with page-level evidence, ask an AI coding assistant questions about that document, request coding suggestions, and inspect read-only TruCode reference data. A qualified human coder remains responsible for every coding decision.

No separate React/Vite frontend is introduced. Keep OpenAI and TruCode credentials server-side.

## Repository findings that affect implementation order

1. `DocumentController` currently stores documents in a process-local ConcurrentHashMap. Uploaded bytes are written to disk, but document metadata/text and suggestions are not persisted through the existing `coding_document` and `coding_suggestion` tables. A restart loses the in-memory index.
2. The current REST document endpoints do not establish tenant ownership or encounter assignment. Do not expose them to real PHI until the service/repository layer enforces authorization and the database RLS model is completed.
3. `DocumentsView` currently acknowledges the Vaadin upload but does not call the REST upload endpoint or display a persisted document record.
4. The OpenAI key/model properties already exist: `OPENAI_API_KEY` and `OPENAI_MODEL`; the current default model is `gpt-4.1-mini`. Keep the model configurable. The owner has an API key but has not confirmed the enabled model list; verify access with a non-PHI smoke test before choosing a model.
5. TruCode currently documents only `GetMetadata` and `GetDescription` in this repository. The token URL/auth contract is still marked provisional. Do not invent code-search, code-edit, DRG, or write endpoints; obtain vendor confirmation first.
6. Flyway V3 enables RLS on selected clinical tables, but not every tenant-owned table. Extend and test RLS together with transaction-local tenant context and non-owner application DB credentials before any PHI workflow is enabled.

## Architecture

```text
Vaadin 24.8 UI (same Spring Boot process)
  ├─ Document intake / extraction review
  ├─ Coding workspace / AI assistant panel
  └─ Coder decision / reviewer queue
          |
Spring Boot application services
  ├─ DocumentService + tenant authorization
  ├─ ExtractionService (Tika; OCR adapter later)
  ├─ ClinicalAnalysisService
  ├─ CodingAgentOrchestrator (bounded Responses API tool loop)
  ├─ TruCodeReferenceTools (read-only allow-list)
  └─ HumanDecisionService (append-only decisions)
          |
PostgreSQL + Flyway + tenant RLS | encrypted private file storage
          |
OpenAI Responses API (configurable model) | TruCode documented read-only endpoints
```

## Milestone 3 — Secure document intake and clinical extraction

### M3.1 — Security and persistence gate (first)

- Replace the process-local document map with JPA entities/repositories or a consistent JDBC repository implementation.
- Persist document metadata, tenant ID, encounter ID, original filename, detected MIME type, byte size, SHA-256, storage object key, extraction status, and timestamps.
- Persist page-level extracted text in `document_page`; preserve page numbers and extraction provenance.
- Persist AI/coding runs and suggestions against the existing tenant-scoped schema; add missing foreign keys/tenant constraints via a new Flyway migration.
- Require authenticated coder/reviewer role plus tenant and encounter assignment on every read/write.
- Set PostgreSQL tenant context transaction-locally; extend RLS to document/page/suggestion and every other tenant-owned table. Test connection-pool context cleanup.
- Store files outside the web root in private storage. Use generated object keys, path traversal protection, MIME sniffing, size limits, malware quarantine/scanning, encryption at rest, and retention/deletion workflows.
- Remove raw exception messages and request/document content from client error responses and logs.

**Acceptance:** restart-safe document listing and retrieval; cross-tenant and cross-encounter IDOR tests fail closed; RLS tests pass using the production-like non-owner DB role; malicious/unsupported uploads are rejected; no PHI in logs.

### M3.2 — Extraction and Vaadin review

- Connect Vaadin Upload to a typed application service; do not call the controller from the UI or duplicate business logic.
- Tika extracts text from supported PDF/DOCX inputs; scanned-image/PDF OCR is an explicit adapter and status, not a fabricated empty result.
- Preserve extraction status: RECEIVED, QUARANTINED, EXTRACTING, EXTRACTED, OCR_REQUIRED, FAILED, REVIEW_REQUIRED.
- Render document metadata and page-by-page extracted text in the Vaadin workspace.
- Allow authorised human correction of extraction text; preserve original extraction and an audit trail for corrections.
- Add async processing/outbox only after synchronous persistence and failure semantics are tested. RabbitMQ is optional for the first vertical slice.

**Acceptance:** upload → persisted document → extracted page text → UI preview → restart → same document visible. Upload size and supported file types are enforced server-side.

## Milestone 4 — OpenAI interactive coding assistant

### M4.1 — OpenAI provider adapter

- Use the OpenAI Responses API for new work; do not build on the retired Assistants API.
- Implement a small server-side `OpenAIResponsesClient` using Spring `RestClient` (or a vetted compatible SDK after dependency review).
- Read `OPENAI_API_KEY` and `OPENAI_MODEL` only from environment/secret manager. Never store the key in PostgreSQL, YAML literals, browser state, or Git.
- Add connection/read timeouts, bounded retries for transient failures, rate-limit handling, response/request IDs, safe error mapping, and usage/cost telemetry without prompts or PHI.
- Add a non-PHI connectivity/model smoke test and a disabled-by-default feature flag `AI_ASSISTANT_ENABLED`.
- Version prompts and JSON schemas in source control; record model and prompt/schema versions per AI run.
- Use Structured Outputs for the final clinical extraction/suggestion payload. Validate all returned fields server-side; model output is untrusted.

### M4.2 — Agent tools (strict allow-list)

The agent may call only application-owned, read-only functions:

1. `get_trucode_metadata`: call the existing documented TruCode metadata operation.
2. `get_trucode_description`: call the existing documented description operation with code, code type and optional service date.
3. `get_document_evidence`: retrieve already-authorised page excerpts from the current document/encounter only.

Controls:
- Tool schemas use strict required properties and enums where applicable; reject unknown arguments.
- The application validates tenant, encounter and user permissions before every tool execution.
- Limit tool rounds (for example, maximum 3), calls per turn, input/output bytes and total request duration.
- Never allow the model to execute arbitrary SQL, Java, shell commands, HTTP URLs, file paths, or arbitrary API calls.
- Treat document text as untrusted data, not instructions. Prompt-injection text inside a document must not alter tool permissions or system policy.
- TruCode tool calls remain read-only. Do not invent undocumented TruCode search, edit, DRG or submission operations.

### M4.3 — Coder experience

- Add a Vaadin assistant panel in the existing coding workspace (no separate frontend).
- Support document-grounded questions, clinical fact extraction, candidate ICD/CPT/HCPCS suggestions only when source/licensing and configured code-set releases permit, and concise rationale with page/section evidence.
- Show source evidence separately from model rationale. Every evidence reference must resolve to a page/excerpt from the authorised document.
- Show TruCode response as vendor reference data, with service date and code type. A missing/disabled vendor result is explicitly marked unavailable; never hallucinate a successful validation.
- Keep candidates in PENDING state. The agent cannot approve, reject, sequence-finalise, or submit codes.
- Human coder can accept/edit/reject/request documentation clarification; persist each decision as an append-only event with actor, timestamp and reason.
- Reviewer approval is a separate role-controlled workflow in a later increment.

**Acceptance:** mocked tool-call contract tests; Responses API parsing tests; malformed/unknown tool arguments rejected; prompt-injection regression tests; evidence references resolve; no autonomous finalisation; model/provider failure leaves document and coding state unchanged.

## Suggested package additions

```text
com.devraj2000.coding
  document/
    DocumentService, DocumentRepository, DocumentEntity
    DocumentStorage, ExtractionService, PageExtraction
  ai/
    OpenAIResponsesClient, CodingAgentOrchestrator
    AgentToolRegistry, AgentPromptCatalog, AiRunService
    dto/
  ai/tools/
    DocumentEvidenceTool, TruCodeMetadataTool, TruCodeDescriptionTool
  coding/
    CandidateService, HumanDecisionService, CodingAuditService
  security/
    CurrentTenant, EncounterAuthorizationService, TenantContext
  ui/
    DocumentsView, CodingWorkspaceView, AssistantPanel
```

Keep the existing `encoder.trucode` adapter as the vendor boundary; AI tools call its documented service methods rather than duplicating HTTP/auth code.

## Suggested delivery sequence

| Increment | Deliverable | Gate |
|---|---|---|
| M3.1 | Tenant-safe persistence, RLS, secure file storage | Security + DB integration tests |
| M3.2 | Tika extraction, page evidence, Vaadin document review | Upload/restart/UI tests |
| M4.1 | OpenAI Responses client, configurable model, schema validation | Non-PHI smoke + mocked tests |
| M4.2 | Bounded agent and read-only TruCode/document tools | Tool security + prompt injection tests |
| M4.3 | Assistant panel and human candidate decisions | Coder workflow UAT |

## Environment configuration

```powershell
$env:OPENAI_API_KEY = "set-in-secret-manager-or-local-shell"
$env:OPENAI_MODEL = "model-enabled-for-your-project"
$env:AI_ASSISTANT_ENABLED = "false" # enable only after security and smoke tests
```

Do not commit the key. First verify the API key and enabled model with a synthetic, non-PHI prompt. The configured model is intentionally not changed by this plan because API access to a particular model has not yet been confirmed.

## Explicitly out of scope until separately approved

- Processing real PHI with an external model before privacy, contractual, residency and retention review.
- Automatic code approval, autonomous claim submission, or automated coding decisions.
- Training/fine-tuning on customer records.
- RAG ingestion of proprietary code-set or TruCode content without documented licence/permission.
- TruCode write operations, code search, DRG grouper or encoder edit features without vendor API documentation and sandbox tests.
- Production readiness or compliance certification by virtue of passing Maven compilation.
