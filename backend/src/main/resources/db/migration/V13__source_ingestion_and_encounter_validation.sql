-- M4.5 governed source ingestion and encounter validation audit.
CREATE TABLE coding_import_batch (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 release_id UUID NOT NULL REFERENCES coding_code_set_release(id),
 import_kind VARCHAR(20) NOT NULL CHECK(import_kind IN ('CODES','RULES')),
 source_filename VARCHAR(255) NOT NULL,
 source_checksum VARCHAR(128) NOT NULL,
 source_format VARCHAR(40) NOT NULL,
 staged_count INTEGER NOT NULL DEFAULT 0,
 status VARCHAR(24) NOT NULL DEFAULT 'STAGED' CHECK(status IN ('STAGED','REJECTED','APPROVED','IMPORTED')),
 created_by UUID NOT NULL REFERENCES app_user(id),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 approved_by UUID REFERENCES app_user(id),
 approved_at TIMESTAMPTZ,
 CHECK(status NOT IN ('APPROVED','IMPORTED') OR (approved_by IS NOT NULL AND approved_at IS NOT NULL))
);
CREATE TABLE coding_import_code (
 batch_id UUID NOT NULL REFERENCES coding_import_batch(id) ON DELETE CASCADE,
 line_number INTEGER NOT NULL,
 code VARCHAR(16) NOT NULL,
 active BOOLEAN NOT NULL DEFAULT TRUE,
 billable BOOLEAN,
 short_description VARCHAR(500),
 source_reference VARCHAR(500) NOT NULL,
 PRIMARY KEY(batch_id,line_number),
 UNIQUE(batch_id,code)
);
CREATE TABLE coding_import_rule (
 batch_id UUID NOT NULL REFERENCES coding_import_batch(id) ON DELETE CASCADE,
 line_number INTEGER NOT NULL,
 rule_type VARCHAR(50) NOT NULL,
 code VARCHAR(16) NOT NULL,
 related_code VARCHAR(16),
 required_code VARCHAR(16),
 sequence_before_code VARCHAR(16),
 compatibility_allowed BOOLEAN,
 rule_text TEXT NOT NULL,
 source_reference VARCHAR(500) NOT NULL,
 PRIMARY KEY(batch_id,line_number)
);
CREATE TABLE coding_validation_run (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 tenant_id UUID NOT NULL REFERENCES tenant(id),
 encounter_id UUID NOT NULL REFERENCES encounter(id),
 source_type VARCHAR(30) NOT NULL,
 source_id UUID,
 service_date DATE NOT NULL,
 status VARCHAR(40) NOT NULL,
 created_by UUID NOT NULL REFERENCES app_user(id),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE coding_validation_finding (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 validation_run_id UUID NOT NULL REFERENCES coding_validation_run(id) ON DELETE CASCADE,
 code_system VARCHAR(20) NOT NULL,
 code VARCHAR(16),
 finding_type VARCHAR(80) NOT NULL,
 severity VARCHAR(24) NOT NULL,
 message TEXT NOT NULL,
 source_reference VARCHAR(500)
);
CREATE INDEX idx_coding_import_batch_status ON coding_import_batch(status,created_at DESC);
CREATE INDEX idx_coding_validation_encounter ON coding_validation_run(tenant_id,encounter_id,created_at DESC);
ALTER TABLE coding_validation_run ENABLE ROW LEVEL SECURITY;
ALTER TABLE coding_validation_run FORCE ROW LEVEL SECURITY;
CREATE POLICY coding_validation_tenant_policy ON coding_validation_run
 USING (tenant_id = nullif(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id',true),'')::uuid);
