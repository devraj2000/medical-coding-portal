-- Milestone 3.2: text extraction is a separate workflow from malware scanning.
-- Only AVAILABLE documents may be claimed by the extraction worker.
ALTER TABLE coding_document
    ADD COLUMN extraction_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN extraction_attempts INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN extraction_started_at TIMESTAMPTZ,
    ADD COLUMN extraction_lease_until TIMESTAMPTZ,
    ADD COLUMN extraction_completed_at TIMESTAMPTZ,
    ADD COLUMN extraction_error VARCHAR(500),
    ADD CONSTRAINT ck_document_extraction_status
        CHECK (extraction_status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED', 'UNSUPPORTED')),
    ADD CONSTRAINT ck_document_extraction_attempts
        CHECK (extraction_attempts >= 0);

CREATE INDEX idx_coding_document_extraction_queue
    ON coding_document (tenant_id, extraction_status, created_at)
    WHERE status = 'AVAILABLE'
      AND extraction_status IN ('PENDING', 'PROCESSING');

COMMENT ON COLUMN coding_document.extraction_status IS
    'Independent text extraction lifecycle. Extraction is eligible only after malware status is AVAILABLE.';

COMMENT ON COLUMN document_page.extracted_text IS
    'Page-level extracted text for supported paginated formats such as PDF.';

