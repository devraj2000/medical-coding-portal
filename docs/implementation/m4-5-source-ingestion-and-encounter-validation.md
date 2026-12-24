# M4.5 — Governed source ingestion and encounter validation

## Scope delivered in this increment

- Adds source release registration with authority, version, effective dates and licence class.
- Adds staging tables for code catalogue and rule imports. Staged rows are not executable.
- Adds SHA-256 source checksums, source filename, row counts and uploader/approver audit fields.
- Adds a privileged Vaadin import workbench at `/admin/code-sets/import`.
- Adds a native fixed-width CMS ICD-10-CM/PCS Order File adapter. It imports valid-code rows only, excludes header rows, applies the ICD-10-CM decimal convention, preserves short and long titles, and records the original source package SHA-256.
- Enforces two-person approval: the uploader cannot approve their own batch.
- Enforces AMA authority metadata plus a licensed/customer-licensed classification for CPT release imports.
- Validates imported code structure against the selected code system.
- Adds encounter-scoped validation audit records and invokes deterministic validation after a coder accepts or edits a clinical-analysis candidate.
- Persists each finding, severity, code, source reference and validation run status.

## Source interchange CSV

The import workbench accepts UTF-8 CSV (quoted fields and escaped quotes supported), max 50 MB. For ICD-10-CM/PCS it also accepts the CMS fixed-width Order File `.txt` format (maximum 50 MB). The order-file adapter uses CMS's documented field positions and valid-code flag.

Code catalogue columns:

```csv
code,active,billable,short_description,long_description,source_reference
E11.9,true,true,Type 2 diabetes mellitus without complications,CMS:ICD10CM:FY2026:tabular:...
```

Rule columns:

```csv
rule_type,code,related_code,required_code,sequence_before_code,compatibility_allowed,rule_text,source_reference
EXCLUDES1,E11.9,E10.9,,,,Do not code together,CMS:ICD10CM:FY2026:tabular:...
```

Supported rule types: EXCLUDES1, EXCLUDES2, INCLUSION_NOTE, EXCLUSION_NOTE,
ADDITIONAL_CODE_REQUIRED, SEQUENCE_BEFORE and DIAGNOSIS_PROCEDURE_COMPATIBILITY.

Import sequence:
1. Register a code-set release.
2. Stage the code catalogue and the corresponding rules.
3. Review source checksums, row counts and source references outside the system.
4. Have a different administrator approve each staged batch.
5. Approving the code batch publishes the release catalogue; approving the rule batch publishes its source-backed rules.

Stage both batches before approving the code batch. The approval operation is intentionally not available to the uploader.

## Official source boundaries

- ICD-10-CM and ICD-10-PCS content must originate from the applicable CMS/NCHS release package.
- HCPCS Level II content must originate from the applicable CMS quarterly release package.
- CPT content must originate from AMA-authorised licensed content. Do not upload, store, or redistribute CPT content unless the organisation's licence permits that use.
- Rule rows must retain an exact source reference. The system does not generate coding rules from an LLM.

**Important limitation:** the native CMS ICD order-file adapter covers the order-file catalogue, not the full tabular XML/index/rule content. HCPCS quarterly ZIPs still need their current CMS record-layout adapter (the current path is normalized CSV); CPT uses the licensed normalized CSV path and cannot be populated without your AMA-authorised file and proof of permitted use. The application does not ship official datasets or seed synthetic catalogue/rule data.

## Encounter integration

When a coder accepts or edits a candidate in the clinical analysis workflow, the system loads all currently accepted/edited candidates for that analysis run, groups them by code system, runs release-aware validation using the encounter service date, and persists a separate validation run and findings under the tenant and encounter. A missing service date creates a NOT_EVALUATED audit finding rather than inventing a date. Reference lookup via TruCode remains separate from code validity.

This is a deterministic coding aid, not final coding approval. Human coder and reviewer sign-off remains mandatory. Payer-specific compatibility rules must be imported only from approved, applicable sources.
