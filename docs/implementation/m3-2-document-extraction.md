# M3.2 — Secure document extraction and human review

## Implemented

- Flyway V9 adds extraction state, retry/lease metadata and a partial queue index. The extraction worker only claims documents with malware status `AVAILABLE`.
- Claim transactions commit before parsing. Tenant context is transaction-local for worker claims, persistence, page writes and audit events.
- PDFBox extracts embedded PDF text page-by-page. Apache Tika extracts DOCX text.
- Optional Tesseract OCR is available for scanned PDF pages and PNG/JPEG/TIFF inputs. Embedded PDF text is preferred; OCR is invoked only for pages without embedded text. OCR is disabled by default.
- PDF page text is stored in `document_page`; aggregate text is stored in `coding_document.extracted_text`.
- Vaadin review UI provides page navigation and editable reviewed text.
- Human corrections are stored separately from machine extraction. Each save writes an immutable `document_text_revision` record with the previous text, revised text, reviewer, optional reason and timestamp. The document audit stream also records the correction.
- Flyway V10 applies tenant RLS to revision history and a database trigger that rejects updates/deletes, preserving the audit trail.
- The UI keeps malware scan and extraction status separate. Failed/unsupported files are not exposed as successfully extracted.

## Configuration

- `DOCUMENT_EXTRACTION_ENABLED=true`
- `DOCUMENT_EXTRACTION_POLL_INTERVAL_MS=7000`
- `DOCUMENT_EXTRACTION_BATCH_SIZE=5`
- `DOCUMENT_OCR_ENABLED=false` (opt in only after installing and validating Tesseract)
- `TESSERACT_EXECUTABLE=tesseract` (or an absolute executable path)
- `TESSERACT_LANGUAGE=eng` (install the matching traineddata language pack)
- `DOCUMENT_OCR_DPI=200` (bounded to 100–300)
- `DOCUMENT_OCR_TIMEOUT_SECONDS=90` (bounded to 5–300)

The application host/container must have the Tesseract executable and requested language data installed. OCR is disabled by default so deployments do not silently depend on an uninstalled native binary. Tesseract runs in a private temporary directory; temporary files are removed after processing. OCR errors are reduced to a safe user-facing status.

## Limits and operational notes

- Upload limit: 25 MB.
- PDF page count: 1,000 maximum.
- Extracted/OCR text: 5,000,000 characters maximum per document.
- OCR DPI is capped at 300 and each Tesseract invocation has a bounded timeout.
- DOCX remains document-level extraction; its review editor presents the document as page 1.
- TIFF input currently uses the first image frame decoded by the JDK ImageIO provider. Multi-frame TIFF should be converted to PDF or split into individual images before upload.
- Human correction does not mutate machine-extracted text. The latest reviewed value is returned to the editor while the original and each revision remain in the database.
- This increment does not yet include rendered PDF/image page previews, a revision-history browser, retention/deletion workflows, or production PHI approval.

## Validation

- Parser unit tests cover embedded PDF text, page boundaries, unsupported image handling, image-only PDF rejection when OCR is disabled, and OCR fallback using a deterministic fake engine.
- PostgreSQL Testcontainers coverage validates tenant isolation and immutability of correction history.
- Run `mvn -B -ntp verify` on Java 21. PostgreSQL integration tests are skipped automatically when Docker is unavailable.
- Before production, validate the migration using the actual non-owner runtime database role, Tesseract language/runtime packages, backup/restore of encrypted objects and keys, and tenant isolation in the target deployment.
