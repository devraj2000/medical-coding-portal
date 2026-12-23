# M3.2 — Secure document text extraction

## Implemented in the current increment

- Flyway V9 adds a separate extraction lifecycle, attempt counter, lease timestamps, completion timestamp, safe error field and partial queue index.
- Extraction is claimed only when the malware state is `AVAILABLE`; quarantined, scanning, rejected and scan-failed records are never eligible.
- The claim transaction commits before parsing begins. Each worker transaction sets `app.tenant_id` locally and persists results under the same tenant.
- PDF extraction uses PDFBox and stores page-numbered text in `document_page`, plus aggregate text in `coding_document.extracted_text`.
- DOCX extraction uses Apache Tika and stores aggregate document text.
- PNG, JPEG and TIFF are explicitly marked `UNSUPPORTED` until an OCR provider is configured. A PDF with no embedded text is marked `FAILED` with an OCR-required-safe message; it is not treated as an empty successful extraction.
- Vaadin Documents view shows malware and extraction states independently.
- Extraction failures and unsupported formats are audited as system events. Extracted text and document bytes are not written to application logs.

## Configuration

- `DOCUMENT_EXTRACTION_ENABLED=true`
- `DOCUMENT_EXTRACTION_POLL_INTERVAL_MS=7000`
- `DOCUMENT_EXTRACTION_BATCH_SIZE=5`

The scheduler is enabled by default and can be disabled independently of malware scanning.

## Limits and operational notes

- Upload limit remains 25 MB.
- PDF page count is limited to 1,000 per document.
- Extracted text is limited to 5,000,000 characters per document.
- PDF and DOCX text extraction is not OCR. Scanned PDFs and raster images require a separately approved OCR provider and must remain clearly identified as not extracted.
- This increment does not yet provide a page preview, user correction workflow, OCR, retention/deletion, or production PHI approval.
- Before production, validate the migration and extraction worker using the actual non-owner runtime database role, test backup/restore of encrypted objects and keys, and verify tenant isolation in the target deployment.
