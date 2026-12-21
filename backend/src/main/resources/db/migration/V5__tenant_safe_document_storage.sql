-- Tenant-safe document intake foundation.
-- Existing legacy documents have no trustworthy tenant/encounter mapping. Their tenant_id
-- remains NULL, so FORCE RLS deliberately makes them invisible to tenant-scoped users.
ALTER TABLE facility ADD CONSTRAINT uq_facility_tenant_id UNIQUE (tenant_id, id);
ALTER TABLE encounter ADD COLUMN facility_id UUID;
ALTER TABLE encounter ADD CONSTRAINT fk_encounter_tenant_facility
    FOREIGN KEY (tenant_id, facility_id) REFERENCES facility (tenant_id, id);
ALTER TABLE encounter ADD CONSTRAINT uq_encounter_tenant_id_facility
    UNIQUE (tenant_id, id, facility_id);

ALTER TABLE coding_document
    ADD COLUMN tenant_id UUID REFERENCES tenant(id),
    ADD COLUMN encounter_id UUID,
    ADD COLUMN facility_id UUID,
    ADD COLUMN uploaded_by UUID REFERENCES app_user(id),
    ADD COLUMN original_filename VARCHAR(255),
    ADD COLUMN byte_size BIGINT,
    ADD COLUMN quarantined_at TIMESTAMPTZ;

ALTER TABLE coding_document
    ADD CONSTRAINT uq_coding_document_tenant_id UNIQUE (tenant_id, id),
    ADD CONSTRAINT fk_document_tenant_encounter_facility
      FOREIGN KEY (tenant_id, encounter_id, facility_id)
      REFERENCES encounter (tenant_id, id, facility_id),
    ADD CONSTRAINT fk_document_tenant_facility
      FOREIGN KEY (tenant_id, facility_id) REFERENCES facility (tenant_id, id),
    ADD CONSTRAINT ck_document_byte_size CHECK (byte_size IS NULL OR byte_size BETWEEN 1 AND 26214400);

CREATE INDEX idx_document_tenant_encounter_created
    ON coding_document (tenant_id, encounter_id, created_at DESC);

ALTER TABLE coding_suggestion ADD COLUMN tenant_id UUID REFERENCES tenant(id);
ALTER TABLE coding_suggestion
    ADD CONSTRAINT fk_suggestion_tenant_document
      FOREIGN KEY (tenant_id, document_id) REFERENCES coding_document (tenant_id, id);

-- NOT VALID preserves legacy pages while enforcing the composite relationship for new writes.
ALTER TABLE document_page
    ADD CONSTRAINT fk_document_page_tenant_document
      FOREIGN KEY (tenant_id, document_id) REFERENCES coding_document (tenant_id, id) NOT VALID;

CREATE TABLE document_audit_event (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id),
    document_id UUID NOT NULL,
    actor_user_id UUID NOT NULL REFERENCES app_user(id),
    event_type VARCHAR(50) NOT NULL,
    event_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_document_audit_tenant_document
      FOREIGN KEY (tenant_id, document_id) REFERENCES coding_document (tenant_id, id)
);
CREATE INDEX idx_document_audit_tenant_document
    ON document_audit_event (tenant_id, document_id, event_at DESC);

CREATE FUNCTION prevent_document_audit_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'document_audit_event is append-only';
END;
$$;
CREATE TRIGGER trg_document_audit_append_only
    BEFORE UPDATE OR DELETE ON document_audit_event
    FOR EACH ROW EXECUTE FUNCTION prevent_document_audit_mutation();

ALTER TABLE coding_document ENABLE ROW LEVEL SECURITY;
ALTER TABLE coding_document FORCE ROW LEVEL SECURITY;
CREATE POLICY coding_document_tenant_isolation ON coding_document
    USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE coding_suggestion ENABLE ROW LEVEL SECURITY;
ALTER TABLE coding_suggestion FORCE ROW LEVEL SECURITY;
CREATE POLICY coding_suggestion_tenant_isolation ON coding_suggestion
    USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE document_page ENABLE ROW LEVEL SECURITY;
ALTER TABLE document_page FORCE ROW LEVEL SECURITY;
CREATE POLICY document_page_tenant_isolation ON document_page
    USING (
      tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid
      AND EXISTS (
        SELECT 1 FROM coding_document d
         WHERE d.id = document_page.document_id AND d.tenant_id = document_page.tenant_id
      )
    )
    WITH CHECK (
      tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid
      AND EXISTS (
        SELECT 1 FROM coding_document d
         WHERE d.id = document_page.document_id AND d.tenant_id = document_page.tenant_id
      )
    );

ALTER TABLE document_audit_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE document_audit_event FORCE ROW LEVEL SECURITY;
CREATE POLICY document_audit_tenant_isolation ON document_audit_event
    USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

-- A missing tenant context intentionally matches no rows. The runtime DB role must
-- be a non-owner role without BYPASSRLS; configure Flyway with a separate migration role.
