-- M3.2 follow-up: human review is stored separately from machine extraction.
ALTER TABLE document_page
    ADD COLUMN reviewed_text TEXT,
    ADD COLUMN reviewed_by UUID REFERENCES app_user(id),
    ADD COLUMN reviewed_at TIMESTAMPTZ;

CREATE TABLE document_text_revision (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id),
    document_id UUID NOT NULL,
    page_number INTEGER NOT NULL CHECK (page_number > 0),
    previous_text TEXT,
    revised_text TEXT NOT NULL,
    reviewer_id UUID NOT NULL REFERENCES app_user(id),
    revision_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_text_revision_tenant_document
      FOREIGN KEY (tenant_id, document_id) REFERENCES coding_document (tenant_id, id)
);
CREATE INDEX idx_document_text_revision_lookup
    ON document_text_revision (tenant_id, document_id, page_number, created_at DESC);

ALTER TABLE document_text_revision ENABLE ROW LEVEL SECURITY;
ALTER TABLE document_text_revision FORCE ROW LEVEL SECURITY;
CREATE POLICY document_text_revision_tenant_isolation ON document_text_revision
    USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

COMMENT ON TABLE document_text_revision IS
    'Append-only history of human corrections to extracted text. Machine-extracted text remains unchanged.';

CREATE FUNCTION prevent_document_text_revision_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'document_text_revision is append-only';
END;
$$;
CREATE TRIGGER trg_document_text_revision_append_only
    BEFORE UPDATE OR DELETE ON document_text_revision
    FOR EACH ROW EXECUTE FUNCTION prevent_document_text_revision_mutation();
