-- Defence in depth. Set app.tenant_id transaction-locally after auth.
-- Application DB role must not own these tables or have BYPASSRLS.
ALTER TABLE encounter ENABLE ROW LEVEL SECURITY;
ALTER TABLE encounter FORCE ROW LEVEL SECURITY;
CREATE POLICY encounter_tenant_isolation ON encounter
 USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
 WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE coding_run ENABLE ROW LEVEL SECURITY;
ALTER TABLE coding_run FORCE ROW LEVEL SECURITY;
CREATE POLICY coding_run_tenant_isolation ON coding_run
 USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
 WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE code_candidate ENABLE ROW LEVEL SECURITY;
ALTER TABLE code_candidate FORCE ROW LEVEL SECURITY;
CREATE POLICY code_candidate_tenant_isolation ON code_candidate
 USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
 WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE coding_decision ENABLE ROW LEVEL SECURITY;
ALTER TABLE coding_decision FORCE ROW LEVEL SECURITY;
CREATE POLICY coding_decision_tenant_isolation ON coding_decision
 USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
 WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

-- Extend equivalent RLS to every tenant-owned table before production.
