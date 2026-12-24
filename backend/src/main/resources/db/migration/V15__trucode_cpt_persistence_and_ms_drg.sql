-- M4.6: TruCode-backed CPT reference cache and encounter MS-DRG result lifecycle.
-- CPT descriptions are cached only when the deployment explicitly enables persistence
-- and an approved AMA-authorised CPT release is active for the encounter service date.
CREATE TABLE trucode_cpt_reference (
  release_id UUID NOT NULL REFERENCES coding_code_set_release(id),
  code VARCHAR(16) NOT NULL,
  short_description VARCHAR(500) NOT NULL,
  source_system VARCHAR(40) NOT NULL DEFAULT 'TRUCODE',
  source_endpoint VARCHAR(120) NOT NULL DEFAULT '/Code/GetDescription',
  source_retrieved_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  service_date DATE,
  PRIMARY KEY (release_id, code)
);
CREATE INDEX idx_trucode_cpt_reference_code ON trucode_cpt_reference(code);

-- A grouper result is a versioned encounter artifact. Re-grouping creates a new row;
-- prior results remain available for audit and comparison.
CREATE TABLE ms_drg_assignment (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id UUID NOT NULL REFERENCES tenant(id),
  encounter_id UUID NOT NULL,
  analysis_run_id UUID,
  grouper_name VARCHAR(80) NOT NULL,
  grouper_version VARCHAR(120) NOT NULL,
  drg_code VARCHAR(3) NOT NULL CHECK (drg_code ~ '^[0-9]{3}$'),
  drg_description VARCHAR(500),
  mdc_code VARCHAR(2),
  mdc_description VARCHAR(300),
  severity_of_illness SMALLINT CHECK (severity_of_illness BETWEEN 0 AND 4),
  risk_of_mortality SMALLINT CHECK (risk_of_mortality BETWEEN 0 AND 4),
  relative_weight NUMERIC(12,6),
  geometric_mean_los NUMERIC(10,3),
  arithmetic_mean_los NUMERIC(10,3),
  principal_diagnosis VARCHAR(16),
  secondary_diagnoses JSONB NOT NULL DEFAULT '[]'::jsonb,
  procedure_codes JSONB NOT NULL DEFAULT '[]'::jsonb,
  grouper_input JSONB NOT NULL DEFAULT '{}'::jsonb,
  grouper_output JSONB NOT NULL DEFAULT '{}'::jsonb,
  status VARCHAR(20) NOT NULL CHECK (status IN ('PROPOSED','FINAL','REJECTED')),
  source_reference VARCHAR(500) NOT NULL,
  created_by UUID NOT NULL REFERENCES app_user(id),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT fk_ms_drg_encounter FOREIGN KEY (tenant_id, encounter_id)
    REFERENCES encounter(tenant_id, id),
  CONSTRAINT fk_ms_drg_analysis_run FOREIGN KEY (tenant_id, analysis_run_id)
    REFERENCES clinical_analysis_run(tenant_id, id)
);
CREATE INDEX idx_ms_drg_encounter_history
  ON ms_drg_assignment(tenant_id, encounter_id, created_at DESC);

CREATE TABLE ms_drg_assignment_event (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id UUID NOT NULL REFERENCES tenant(id),
  assignment_id UUID NOT NULL REFERENCES ms_drg_assignment(id),
  actor_user_id UUID NOT NULL REFERENCES app_user(id),
  event_type VARCHAR(30) NOT NULL CHECK (event_type IN ('ASSIGNED','FINALISED','REJECTED')),
  reason VARCHAR(2000),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_ms_drg_assignment_event_history
  ON ms_drg_assignment_event(tenant_id, assignment_id, created_at DESC);

ALTER TABLE ms_drg_assignment ENABLE ROW LEVEL SECURITY;
ALTER TABLE ms_drg_assignment FORCE ROW LEVEL SECURITY;
CREATE POLICY ms_drg_assignment_tenant_policy ON ms_drg_assignment
 USING (tenant_id = nullif(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id',true),'')::uuid);

ALTER TABLE ms_drg_assignment_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE ms_drg_assignment_event FORCE ROW LEVEL SECURITY;
CREATE POLICY ms_drg_assignment_event_tenant_policy ON ms_drg_assignment_event
 USING (tenant_id = nullif(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id',true),'')::uuid);

CREATE FUNCTION prevent_ms_drg_assignment_mutation() RETURNS trigger
LANGUAGE plpgsql AS $m46$
BEGIN
  RAISE EXCEPTION 'MS-DRG assignments are immutable; create a new grouper result instead';
END;
$m46$;
CREATE TRIGGER trg_ms_drg_assignment_immutable
  BEFORE UPDATE OR DELETE ON ms_drg_assignment
  FOR EACH ROW EXECUTE FUNCTION prevent_ms_drg_assignment_mutation();

CREATE FUNCTION prevent_ms_drg_event_mutation() RETURNS trigger
LANGUAGE plpgsql AS $m46$
BEGIN
  RAISE EXCEPTION 'MS-DRG assignment events are append-only';
END;
$m46$;
CREATE TRIGGER trg_ms_drg_event_append_only
  BEFORE UPDATE OR DELETE ON ms_drg_assignment_event
  FOR EACH ROW EXECUTE FUNCTION prevent_ms_drg_event_mutation();

COMMENT ON TABLE trucode_cpt_reference IS
  'Minimal TruCode CPT description cache. Populate only when approved AMA-authorised release and deployment policy permit persistence.';
COMMENT ON TABLE ms_drg_assignment IS
  'Tenant-scoped immutable MS-DRG grouper outputs, including grouper version, clinical inputs and audit provenance.';
