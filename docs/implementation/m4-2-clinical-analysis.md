# M4.2 — Evidence-grounded clinical analysis

## Scope

This increment adds the first user-visible clinical coding workflow in the existing Vaadin application. A coder selects an extracted document, supplies service-date and code-set release context, and requests structured clinical analysis.

## Workflow

1. The user selects only a document returned by the existing authenticated, tenant/facility-scoped document listing.
2. `DocumentService.getExtractedPages` rechecks access and returns the currently reviewed page text where available.
3. The analysis service sends bounded page-labelled excerpts and the coder's question to the configured OpenAI Responses adapter.
4. The service validates every returned evidence citation against the selected document's actual page text. Facts/candidates with invalid or missing page evidence are discarded.
5. Candidate suggestions are withheld when the coder has not supplied code-set release context.
6. For candidate systems supported by the documented TruCode service mapping, the application performs read-only `Code/GetDescription` lookup. A result is labelled as a retrieved reference only when the returned code matches the requested code.
7. The Vaadin workspace displays facts, candidate suggestions, source page excerpts, vendor reference status, clarification questions and limitations.

## Important semantics

- A TruCode description lookup is not represented as complete code validation. It does not prove code-set release applicability, inclusion/exclusion rules, sequencing, medical necessity, payer policy or claim compliance.
- TruCode integration is disabled unless its administrator-controlled feature flag and approved credentials are configured.
- No code-search, encoder-edit, DRG or submission endpoints are assumed.
- AI candidates are not persisted or finalised in this increment. The UI explicitly states that human review is required.
- The model never receives direct database access or arbitrary tools. Document authorisation remains in the Java service.
- Page excerpts are checked against the source text before rendering. This is a source-grounding check, not a clinical accuracy guarantee.

## Limits

- The current OpenAI adapter uses a bounded text context. Large documents that exceed the limit must be reviewed in smaller document sections; no silent truncation is performed.
- The coder must supply applicable code-set release context. Do not infer it from the current calendar date.
- TruCode metadata and description calls are the only vendor operations used.
- Production PHI remains blocked pending organisational privacy/contract review and explicit approval for the selected OpenAI project/account.

## Validation

Mocked unit tests cover source-evidence validation, rejection of unsupported evidence references, release-context gating, and TruCode description retrieval status. CI does not require live OpenAI or TruCode credentials.
