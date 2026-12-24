# M4.7 — Native CMS HCPCS ingestion and MS-DRG grouper integration

## Native HCPCS quarterly ingestion

The admin code-set import page accepts the CMS quarterly Alpha-Numeric HCPCS ZIP directly. The importer:

1. Opens the ZIP with bounded archive/member sizes and selects the ANWEB text/data member; it does not mistake the transaction report, NOC workbook or corrections workbook for the active catalogue.
2. Reads header-driven CSV/TSV ANWEB rows and the legacy CMS fixed-width ANWEB record layout.
3. Normalizes the code, short/long description, active state and CMS source-row reference into the existing staged-import pipeline.
4. Applies the registered release effective date to action/termination dates. The release remains non-executable until a different privileged administrator approves the staged batch.
5. Records the SHA-256 of the original ZIP, not the normalized interchange bytes, in the import batch.

CPT numeric codes and D-series CDT codes are not imported from the HCPCS package. Their descriptors are subject to AMA/ADA copyright and separate licensing terms. HCPCS Level II national codes and two-character modifiers are supported. The importer does not infer coverage, payment, medical necessity or clinical appropriateness from catalogue membership.

### Operator procedure

- Register an HCPCS release with CMS as authority, PUBLIC as licence class, the CMS quarterly release label/version and its date-of-service effective date.
- Upload the original CMS ZIP on the Code-set source imports screen.
- Stage the catalogue and review the staged row count/source checksum.
- Have a second administrator approve the batch.
- Run release-aware validation against synthetic cases before enabling the release for operational coding.

CMS publishes complete quarterly HCPCS files and identifies their effective dates on the [HCPCS Quarterly Update](https://www.cms.gov/medicare/coding-billing/healthcare-common-procedure-system/quarterly-update) page. The CMS 2027 update notice identifies January 1, April 1, July 1 and October 1 effective dates, with the date of service controlling.

## MS-DRG grouper — integration dependency

The existing ms_drg_assignment model persists immutable, tenant-scoped, versioned grouper outputs and append-only events. It is a result store, not a grouper engine. No local DRG rules, sample mappings or AI-generated assignments are used as a substitute for the CMS software.

CMS currently publishes the FY 2027 MS-DRG Grouper and Medicare Code Editor Java Standalone package, version 44.0 (V440), effective for discharges from October 1, 2026 through March 31, 2027. CMS also lists version 44.1 effective April 1, 2027. The CMS grouper uses principal diagnosis, additional diagnoses, procedures, admit/discharge dates and, for some groups, age, sex and discharge status.

Official package and documentation: [CMS MS-DRG Classifications and Software](https://www.cms.gov/medicare/payment/prospective-payment-systems/acute-inpatient-pps/ms-drg-classifications-and-software).

The V44 Java source/reference-binary ZIP is not present in this repository and could not be retrieved through the current repository tooling. The executable Java package and its integration contract must be inspected before binding to its public entry points. Do not copy the CMS rules into an independently invented implementation or label a mocked result as CMS output.

### Remaining implementation gates

- Add the official V44 Java standalone ZIP as a controlled build input or provide its exact Maven-compatible JARs and installation/API documentation.
- Implement a version-selecting adapter that selects V44.0/V44.1 by discharge date and maps CMS input/output fields without dropping grouper messages or edit results.
- Reconcile known synthetic inpatient cases against the CMS reference implementation, including MDC, base DRG, severity split, HAC/POA and invalid-code/MCE findings.
- Extend the encounter model/input validation for admission/discharge dates, age, sex, discharge status, principal diagnosis, up to 24 additional diagnoses and up to 25 procedures.
- Only permit final DRG delivery after a successful CMS grouper run and explicit authorised human approval. Preserve the input, output, grouper package checksum/version and audit event.

The current assignment persistence endpoint remains a storage boundary. Until the official V44 runtime and its contract tests are integrated, it must not be presented as automatic MS-DRG grouping or final claim delivery.
