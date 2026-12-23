-- Milestone 3.1: prevent cross-tenant relationships even when an application query
-- accidentally supplies a mismatched foreign key. NOT VALID keeps legacy rows readable
-- while PostgreSQL enforces each relationship for all new writes and updates.

ALTER TABLE app_user
    ADD CONSTRAINT uq_app_user_tenant_id UNIQUE (tenant_id, id);

ALTER TABLE coding_run
    ADD CONSTRAINT uq_coding_run_tenant_id UNIQUE (tenant_id, id),
    ADD CONSTRAINT fk_coding_run_tenant_encounter
        FOREIGN KEY (tenant_id, encounter_id)
        REFERENCES encounter (tenant_id, id) NOT VALID;

ALTER TABLE code_candidate
    ADD CONSTRAINT uq_code_candidate_tenant_id UNIQUE (tenant_id, id),
    ADD CONSTRAINT fk_candidate_tenant_encounter
        FOREIGN KEY (tenant_id, encounter_id)
        REFERENCES encounter (tenant_id, id) NOT VALID,
    ADD CONSTRAINT fk_candidate_tenant_run
        FOREIGN KEY (tenant_id, coding_run_id)
        REFERENCES coding_run (tenant_id, id) NOT VALID;

ALTER TABLE coding_decision
    ADD CONSTRAINT fk_decision_tenant_candidate
        FOREIGN KEY (tenant_id, candidate_id)
        REFERENCES code_candidate (tenant_id, id) NOT VALID,
    ADD CONSTRAINT fk_decision_tenant_reviewer
        FOREIGN KEY (tenant_id, reviewer_id)
        REFERENCES app_user (tenant_id, id) NOT VALID;

ALTER TABLE coding_document
    ADD CONSTRAINT fk_document_tenant_uploader
        FOREIGN KEY (tenant_id, uploaded_by)
        REFERENCES app_user (tenant_id, id) NOT VALID;

ALTER TABLE document_audit_event
    ADD CONSTRAINT fk_document_audit_tenant_actor
        FOREIGN KEY (tenant_id, actor_user_id)
        REFERENCES app_user (tenant_id, id) NOT VALID;

-- User/facility assignments are tenant-owned authorization data. Derive the tenant
-- from the assigned user; legacy inconsistent assignments remain hidden and are
-- not silently reassigned to another tenant.
ALTER TABLE user_facility ADD COLUMN tenant_id UUID;

UPDATE user_facility uf
   SET tenant_id = u.tenant_id
  FROM app_user u
 WHERE u.id = uf.user_id;

ALTER TABLE user_facility
    ADD CONSTRAINT ck_user_facility_tenant_present
        CHECK (tenant_id IS NOT NULL) NOT VALID,
    ADD CONSTRAINT fk_user_facility_tenant_user
        FOREIGN KEY (tenant_id, user_id)
        REFERENCES app_user (tenant_id, id) NOT VALID,
    ADD CONSTRAINT fk_user_facility_tenant_facility
        FOREIGN KEY (tenant_id, facility_id)
        REFERENCES facility (tenant_id, id) NOT VALID;

CREATE INDEX idx_user_facility_tenant_user
    ON user_facility (tenant_id, user_id, facility_id);

ALTER TABLE user_facility ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_facility FORCE ROW LEVEL SECURITY;
CREATE POLICY user_facility_tenant_isolation ON user_facility
    USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

COMMENT ON COLUMN user_facility.tenant_id IS
    'Tenant scope for facility assignments; set from the assigned user and enforced by composite foreign keys.';
