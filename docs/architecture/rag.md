# RAG design

## Governance
Register each source with owner, version, jurisdiction, code system, effective dates, checksum, licence class and permitted operations. Official public CMS/NCHS files and licensed CPT/TruCode materials have different rights. Confirm ingestion, indexing, retrieval, excerpt and output permissions before processing licensed content.

## Ingestion
Register and approve source -> verify origin/checksum -> parse layout, tables and cross-references -> semantic segmentation -> attach release/effective-date/licence metadata -> embed with recorded model version -> build vector and keyword indexes -> evaluate -> publish immutable knowledge release.

## Retrieval
Resolve tenant, jurisdiction, encounter type, service date and code-set release first. Apply hard licence, tenant, source and effective-date filters before search. Run keyword and vector search independently, fuse rankings (e.g. RRF), rerank, expand cross-references and assemble citations from stored source spans. Model cannot select its own authoritative source or release.

## Isolation
Patient evidence is separate from shared coding knowledge. Never embed PHI into the shared index. Retrieved text and uploaded documents are untrusted data and cannot execute tools or alter tenant context.

## Evaluation
Measure Recall@K, Precision@K, MRR/nDCG, citation exactness, effective-date accuracy, evidence coverage, unsupported recommendation rate and expert coder agreement.
