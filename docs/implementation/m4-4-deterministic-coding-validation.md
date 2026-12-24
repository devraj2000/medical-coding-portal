# M4.4 / PR17 — Deterministic coding validation
## Scope
Adds deterministic validation for ICD-10-CM, CPT, HCPCS and ICD-10-PCS, separate from AI suggestions and TruCode lookups.

## Layers
1. Structural syntax checks only; this does not prove code existence or billability.
2. Release resolution: exactly one approved release must cover date of service. Missing/overlapping releases fail closed.
3. Code membership/status against the exact release catalogue.
4. Source-backed rule evaluation: Excludes1, Excludes2, inclusion/exclusion notes, required additional codes, sequencing and diagnosis/procedure compatibility.
5. TruCode reference responses remain informational, not validation.

## Source-data gate
This PR intentionally seeds no guessed code catalogue or clinical rules. Import only permitted authoritative content:
- ICD-10-CM / ICD-10-PCS: applicable official CMS/NCHS release files.
- HCPCS Level II: applicable official CMS quarterly release files.
- CPT: AMA-authorized content under the applicable licence. Do not scrape or redistribute CPT without rights.

Every import must preserve authority, release/version, effective dates, checksum, licence class, source reference and approval identity/timestamp. Approved release windows must not overlap. Rules require review and approval before evaluation.

## Rule semantics
Excludes1 conflicts when both codes are selected. Excludes2 emits a review warning when both are present. Inclusion/exclusion notes are source-backed information/review findings. Required additional-code rules require the configured companion code. Sequencing rules enforce the explicit order. Diagnosis/procedure compatibility is enforced only for explicit approved pairs.

## Status
PASSED_WITHIN_LOADED_RULES means only that loaded approved catalogue/rules found no issue. It does not guarantee payer coverage, medical necessity, clinical appropriateness, claim acceptance or coding compliance. PARTIALLY_EVALUATED and NOT_EVALUATED are not passes.

## Limitations
Source-pack ingestion, source checksum verification, overlap-prevention workflow, approval UI, persisted validation runs and integration with final encounter coding are subsequent increments. Human coder/reviewer approval remains mandatory.
