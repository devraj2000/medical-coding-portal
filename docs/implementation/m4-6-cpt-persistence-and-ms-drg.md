# M4.6 — TruCode CPT persistence and MS-DRG result lifecycle

## CPT lookup and persistence

Clinical analysis already calls the documented TruCode v3 `/Code/GetDescription` endpoint using the `CPT4` code type. M4.6 adds a persistence boundary that reuses that response (no second vendor request) and stores only the returned code and bounded short description.

Persistence is controlled by `TRUCODE_CPT_PERSISTENCE_ENABLED` (default `false`). When enabled, the service requires an approved CPT release covering the encounter service date, with source authority containing AMA and licence class `LICENSED` or `CUSTOMER_LICENSED`. It upserts into `trucode_cpt_reference` by release and code, retaining endpoint, retrieval timestamp and service date. A mismatched code response is rejected. The full vendor response is not retained.

Example deployment setting (only after iMedX confirms the applicable data-use permissions):

```properties
TRUCODE_CPT_PERSISTENCE_ENABLED=true
```

The setting does not create or imply a licence. It is a deployment control to prevent accidental caching before the agreement is confirmed.

## MS-DRG result model

Migration V15 adds tenant-scoped, immutable `ms_drg_assignment` records and append-only assignment events. Results capture:
- MS-DRG and MDC identifiers/descriptions;
- grouper name and exact grouper version;
- severity of illness and risk of mortality;
- relative weight and mean length-of-stay measures when supplied;
- principal diagnosis, secondary diagnoses and procedures;
- input/output provenance and assignment status.

`MsDrgAssignmentService` validates tenant ownership and records versioned results. Re-grouping creates a new assignment rather than overwriting an earlier result.

## Integration boundary and remaining dependency

The repository currently contains only the documented TruCode metadata and code-description endpoint contracts. It does not contain a verified MS-DRG grouping endpoint request/response schema or a licensed grouper SDK contract. Therefore this increment delivers the persistence and provider-facing result boundary, but does **not** claim to calculate an MS-DRG. A real grouper adapter must be implemented against iMedX's documented TruCode DRG API/SDK or another authorised CMS MS-DRG grouper, including its fiscal-year grouper version and required clinical inputs.

No synthetic DRG assignments, weights, or grouping rules are seeded.
