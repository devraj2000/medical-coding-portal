# M4.1 — OpenAI Responses API foundation

## Scope

This increment introduces a server-side, feature-flagged OpenAI Responses API adapter for structured clinical-document analysis. It does not yet persist coding runs, retrieve document evidence, call TruCode from the agent, or expose autonomous coding decisions. Those belong to the following M4 slices.

## Implementation

- Uses `POST /v1/responses` with the configurable `OPENAI_MODEL`.
- Reads `OPENAI_API_KEY` only from the server environment.
- Uses Structured Outputs (`text.format` with strict JSON Schema) for summary, clinical facts, evidence excerpts, candidate code suggestions, clarification questions and limitations.
- Sets `store=false` and does not log prompts, document text, response bodies or credentials.
- Enforces bounded evidence/question lengths and maps provider failures to safe categories.
- Records response ID, returned model and token usage in the in-memory response contract for later persistence.
- Requires `requiresHumanReview=true`; a response that violates this invariant is rejected.
- Treats document content as untrusted input and explicitly guards against instructions embedded in clinical text.
- Feature flag defaults to disabled: `AI_ASSISTANT_ENABLED=false`.

## Configuration

PowerShell local development:

```powershell
$env:OPENAI_API_KEY = "set-through-a-local-secret-store"
$env:OPENAI_MODEL = "the-model-enabled-for-your-project"
$env:OPENAI_BASE_URL = "https://api.openai.com/v1"
$env:AI_ASSISTANT_ENABLED = "false"
```

Keep the flag disabled until the model/key smoke test and privacy review are complete. Do not put credentials in YAML, GitHub Actions logs, UI fields, database rows, or chat messages. If a key is accidentally disclosed, revoke and rotate it.

## Privacy and clinical safety gate

The adapter is not permission to send production PHI to an external provider. Before enabling it for real records, confirm the organisation's legal basis, applicable data-processing agreement, approved project/account, retention and abuse-monitoring settings, regional requirements, minimum-necessary data handling, and customer authorisation. Initial smoke tests must use synthetic, non-PHI text.

The output is untrusted decision support. Application-side evidence validation and code-set release checks are required before any candidate can be displayed as a supported suggestion. Human coder approval remains mandatory.

## Validation

- Mock HTTP tests cover request shape, bearer authentication, structured output parsing, feature-flag enforcement and rejection of outputs that do not require human review.
- CI must run Maven verification without live OpenAI credentials.
- A separate manual smoke test with synthetic text is required after the user configures a key and confirms the model is enabled.

## Next M4 increments

- M4.2: tenant-authorised document evidence service, strict allow-listed TruCode metadata/description tools, bounded Responses function-call loop, prompt-injection and tool-argument tests.
- M4.3: persisted AI runs and candidate records, Vaadin assistant experience, and append-only human coder accept/edit/reject/clarification decisions.
- No undocumented TruCode code-search, edit, DRG, or submission endpoints will be implemented. The current vendor documents confirm only metadata and description lookup.
