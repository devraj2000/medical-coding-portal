# MS-DRG grouper integration

## Scope

The application now defines a vendor-neutral grouping boundary:

- `MsDrgGroupingRequest`: discharge date, principal/admitting/secondary diagnoses, per-diagnosis POA indicators, ICD-10-PCS procedures, age, sex, discharge status and hospital provider number.
- `MsDrgGroupingResult`: DRG/MDC, severity, risk, relative weight, length-of-stay metrics, fiscal year, warnings and raw provenance.
- `MsDrgGrouper`: provider contract for a licensed grouper runtime.

The existing `MsDrgAssignmentService` remains responsible for tenant-scoped persistence and audit history. A grouper must return a proposal; it must not finalise an encounter.

## TruCode capability and current blocker

TruCode Encoder product terms describe MS-DRG grouping as a capability when licensed. This does not establish that the application's currently documented TruCode Web Services v3 endpoints expose a callable grouping operation. The API material currently present in this repository documents `/Code/GetMetadata` and `/Code/GetDescription`, not a DRG grouping request/response contract.

Therefore this implementation deliberately does not invent a TruCode endpoint, payload, authentication scope or response mapping. The live adapter must be added only after TruBridge supplies the partner API/SDK contract and confirms the account's MS-DRG grouping entitlement.

Required vendor artifacts:
1. API/SDK specification and supported operation/version.
2. Request/response examples, including POA and discharge disposition.
3. Authentication and customer/tenant routing requirements.
4. Supported fiscal-year grouper versions and effective-date rules.
5. Test/sandbox access plus known-answer test cases.
6. Licensing confirmation for server-side SaaS integration and result persistence.

## CMS fallback

The CMS MS-DRG Grouper and Medicare Code Editor are a separate integration option. Obtain the current official CMS release package and its integration instructions, then implement a versioned CMS adapter and validate it against CMS known-answer cases. Do not substitute HCPCS annual/quarterly files for the MS-DRG grouper runtime.

## Acceptance criteria for production grouping

- Grouper version is selected from discharge date, not current date.
- Missing required inputs produce explicit validation errors; they never silently become a plausible DRG.
- Invalid/un-groupable results are retained as diagnostics, not persisted as successful assignments.
- Results are stored as PROPOSED with raw input/output, source, release/version and audit event.
- Re-grouping creates a new immutable result.
- Human-authorised finalisation is a separate workflow.
- PostgreSQL tests prove tenant isolation and persistence.
- Contract tests cover known cases, POA, discharge status, procedures, edge cases and fiscal-year boundaries.
