-- M4.4 / PR17. Use a dedicated release table: V2 already owns code_set_release for
-- the original encounter workflow and code_candidate foreign keys. Keep that legacy
-- table intact while the deterministic engine uses this richer, governed catalogue.
CREATE EXTENSION IF NOT EXISTS btree_gist;
CREATE TABLE coding_code_set_release (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 code_system VARCHAR(20) NOT NULL CHECK(code_system IN ('ICD10CM','CPT','HCPCS','ICD10PCS')),
 release_label VARCHAR(120) NOT NULL,effective_from DATE NOT NULL,effective_through DATE,
 source_authority VARCHAR(160) NOT NULL,source_version VARCHAR(120) NOT NULL,
 licence_class VARCHAR(40) NOT NULL CHECK(licence_class IN ('PUBLIC','LICENSED','CUSTOMER_LICENSED')),
 source_checksum VARCHAR(128),approved BOOLEAN NOT NULL DEFAULT FALSE,
 approved_by UUID REFERENCES app_user(id),approved_at TIMESTAMPTZ,created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 CHECK(effective_through IS NULL OR effective_through>=effective_from),
 CHECK(NOT approved OR (approved_by IS NOT NULL AND approved_at IS NOT NULL)),
 UNIQUE(code_system,release_label,source_version),
 EXCLUDE USING gist (code_system WITH =,
   daterange(effective_from,COALESCE(effective_through,'infinity'::date),'[]') WITH &&)
   WHERE (approved=TRUE)
);
CREATE INDEX idx_coding_code_set_release_effective ON coding_code_set_release(code_system,effective_from,effective_through) WHERE approved=TRUE;
CREATE TABLE coding_reference_code (
 release_id UUID NOT NULL REFERENCES coding_code_set_release(id),code VARCHAR(16) NOT NULL,
 active BOOLEAN NOT NULL DEFAULT TRUE,billable BOOLEAN,short_description VARCHAR(500),
 source_reference VARCHAR(500) NOT NULL,PRIMARY KEY(release_id,code)
);
CREATE INDEX idx_coding_reference_code_code ON coding_reference_code(code);
CREATE TABLE coding_rule (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),release_id UUID NOT NULL REFERENCES coding_code_set_release(id),
 rule_type VARCHAR(50) NOT NULL CHECK(rule_type IN ('EXCLUDES1','EXCLUDES2','INCLUSION_NOTE','EXCLUSION_NOTE','ADDITIONAL_CODE_REQUIRED','SEQUENCE_BEFORE','DIAGNOSIS_PROCEDURE_COMPATIBILITY')),
 code VARCHAR(16) NOT NULL,related_code VARCHAR(16),required_code VARCHAR(16),sequence_before_code VARCHAR(16),
 compatibility_allowed BOOLEAN,rule_text TEXT NOT NULL,source_reference VARCHAR(500) NOT NULL,
 approved BOOLEAN NOT NULL DEFAULT FALSE,approved_by UUID REFERENCES app_user(id),approved_at TIMESTAMPTZ,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 CHECK(NOT approved OR (approved_by IS NOT NULL AND approved_at IS NOT NULL)),
 CHECK(rule_type<>'ADDITIONAL_CODE_REQUIRED' OR required_code IS NOT NULL),
 CHECK(rule_type<>'SEQUENCE_BEFORE' OR sequence_before_code IS NOT NULL),
 CHECK(rule_type<>'DIAGNOSIS_PROCEDURE_COMPATIBILITY' OR (related_code IS NOT NULL AND compatibility_allowed IS NOT NULL))
);
CREATE INDEX idx_coding_rule_release_code ON coding_rule(release_id,code) WHERE approved=TRUE;
CREATE INDEX idx_coding_rule_release_related ON coding_rule(release_id,related_code) WHERE approved=TRUE;
COMMENT ON TABLE coding_code_set_release IS 'Approved source- and licence-governed deterministic code-set releases; separate from legacy workflow release records.';
COMMENT ON TABLE coding_reference_code IS 'Code membership/status for one exact release; import only permitted authoritative content.';
COMMENT ON TABLE coding_rule IS 'Source-backed release-specific coding rules; never populate from model-generated or unverified rules.';
