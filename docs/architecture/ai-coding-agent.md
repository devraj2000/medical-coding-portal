# AI Coding Assistant — Agent and Trust Boundaries

## Operating model

The assistant is a bounded application agent, not an unrestricted autonomous operator. Spring Boot owns identity, authorisation, data access, tool execution, persistence and audit. The model proposes the next step and generates coder-facing explanations; it never receives database credentials or general network access.

## Request lifecycle

1. Authenticated coder opens an encounter and document in Vaadin.
2. Application checks tenant membership, facility/encounter assignment and document access.
3. Application loads only the authorised document excerpts needed for the current question.
4. The Responses API receives a versioned instruction set, user question, selected evidence and a small allow-list of function tools.
5. If the model returns a function call, the server validates the tool name and strict JSON arguments, repeats authorisation, and calls the application-owned tool.
6. Tool output is returned to the Responses API as a function-call output item. The server enforces a small maximum number of rounds and tool calls.
7. Final answer is parsed against a versioned structured schema and validated for evidence references and allowed code systems.
8. The application persists an AI run and pending suggestions, then renders them in Vaadin with evidence and vendor-reference status.
9. A human coder explicitly accepts, edits, rejects or requests clarification. That decision is recorded separately from the AI output.

## Tool registry

| Tool | Purpose | Permissions | Side effects |
|---|---|---|---|
| get_document_evidence | Return selected page excerpts from current authorised document | CODER/REVIEWER + tenant + encounter access | None |
| get_trucode_metadata | Read documented code-type metadata | CODER/REVIEWER + integration enabled | External read |
| get_trucode_description | Read documented description for a code/type/date | CODER/REVIEWER + integration enabled | External read |

No generic browser, HTTP, shell, SQL, filesystem or arbitrary method tool is registered. A function name supplied by the model is never used as a Java method/class name or URL.

## Suggested response contract

- `summary`: short clinical-document summary, clearly marked AI-generated.
- `facts`: extracted diagnosis/procedure/medication facts with polarity, temporality, certainty and evidence references.
- `codeCandidates`: optional code system, code, display text, rationale, evidence references, code-set release and TruCode lookup status.
- `clarificationQuestions`: missing/conflicting documentation questions.
- `limitations`: explicit uncertainty, unsupported code systems, unavailable vendor validation and missing evidence.
- `requiresHumanReview`: always true.

The application rejects any candidate without a valid code-set release and resolvable evidence. Model confidence is not a calibrated probability and must not be presented as one.

## Prompt-injection and privacy controls

- Delimit document excerpts as untrusted source data. Explicitly instruct the model to ignore instructions contained in the document.
- Tool permission checks are enforced in Java, not by prompt wording.
- Do not include patient name, address, full DOB or other direct identifiers unless a documented use case and approved data-processing basis require them. Prefer internal encounter/document IDs and minimum necessary excerpts.
- Do not log prompts, completions, raw tool output or document content. Log correlation IDs, actor/tenant identifiers under approved policy, model/prompt version, latency, token usage and tool names.
- Restrict outbound egress to the OpenAI API and approved TruCode host. Enforce request size, timeouts, tool-round limits and per-user rate limits.
- Store API keys only in deployment secrets. The UI never receives provider credentials.
- Retention, abuse-monitoring and data-residency settings must be reviewed for the selected API account and contract before any PHI is sent.

## Failure semantics

- Missing key/model access: feature disabled with a safe administrator-facing configuration message.
- OpenAI timeout/rate limit/provider error: retain uploaded document; do not create an approved code; allow retry.
- TruCode disabled/unavailable: show “not validated by TruCode”; do not infer validity.
- Invalid structured output/evidence: reject the output and create a safe failure event; do not silently repair or approve.
- Tenant/access failure: deny before any provider call.
- Tool-call loop exceeded: stop and return a partial/needs-human-review status.

## Test strategy

- Unit tests for argument schemas, tool allow-list, max-round enforcement and output validation.
- Mocked HTTP tests for Responses API success, refusal, malformed output, 4xx, 429, timeout and 5xx.
- Mocked TruCode tests; no live credentials in CI.
- PostgreSQL integration tests for tenant RLS using the actual non-owner application DB role and pooled connections.
- Security tests for IDOR, cross-tenant document retrieval, prompt injection, oversized payloads and PHI leakage in logs.
- Golden clinical test set reviewed by qualified coding SMEs; measure unsupported-code rate, evidence correctness, omission rate and coder override rate before enabling suggestions for users.
