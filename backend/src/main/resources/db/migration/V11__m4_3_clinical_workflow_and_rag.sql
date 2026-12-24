-- M4.3: persisted clinical AI runs, candidate workflow, immutable decisions and tenant-scoped RAG.
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS hstore;
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

CREATE TABLE clinical_analysis_run (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id),
    document_id UUID NOT NULL,
    encounter_id UUID NOT NULL,
    requested_by UUID NOT NULL REFERENCES app_user(id),
    model_version VARCHAR(120) NOT NULL,
    provider_response_id VARCHAR(160),
    prompt_version VARCHAR(80) NOT NULL,
    schema_version VARCHAR(80) NOT NULL,
    service_date DATE,
    release_context VARCHAR(500),
    coder_question VARCHAR(2000),
    temperature NUMERIC(3,2) NOT NULL CHECK (temperature BETWEEN 0 AND 1),
    estimated_input_tokens INTEGER NOT NULL DEFAULT 0 CHECK (estimated_input_tokens >= 0),
    actual_input_tokens INTEGER NOT NULL DEFAULT 0 CHECK (actual_input_tokens >= 0),
    actual_output_tokens INTEGER NOT NULL DEFAULT 0 CHECK (actual_output_tokens >= 0),
    summary TEXT NOT NULL,
    facts JSONB NOT NULL DEFAULT '[]'::jsonb,
    clarification_questions JSONB NOT NULL DEFAULT '[]'::jsonb,
    limitations JSONB NOT NULL DEFAULT '[]'::jsonb,
    status VARCHAR(30) NOT NULL DEFAULT 'AWAITING_CODER_REVIEW'
      CHECK (status IN ('AWAITING_CODER_REVIEW','AWAITING_REVIEWER','APPROVED','REJECTED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_clinical_analysis_run_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_clinical_analysis_document
      FOREIGN KEY (tenant_id, document_id) REFERENCES coding_document (tenant_id, id),
    CONSTRAINT fk_clinical_analysis_encounter
      FOREIGN KEY (tenant_id, encounter_id) REFERENCES encounter (tenant_id, id)
);
CREATE INDEX idx_clinical_analysis_run_document
    ON clinical_analysis_run (tenant_id, document_id, created_at DESC);

CREATE TABLE clinical_analysis_candidate (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id),
    analysis_run_id UUID NOT NULL,
    code_system VARCHAR(30) NOT NULL,
    code VARCHAR(40) NOT NULL,
    display TEXT NOT NULL,
    rationale TEXT NOT NULL,
    code_set_release VARCHAR(120) NOT NULL,
    evidence JSONB NOT NULL,
    trucode_status VARCHAR(40) NOT NULL,
    trucode_description VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_clinical_analysis_candidate_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_clinical_candidate_run
      FOREIGN KEY (tenant_id, analysis_run_id)
      REFERENCES clinical_analysis_run (tenant_id, id)
);
CREATE INDEX idx_clinical_candidate_run
    ON clinical_analysis_candidate (tenant_id, analysis_run_id, created_at);

CREATE TABLE clinical_analysis_event (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id),
    analysis_run_id UUID NOT NULL,
    candidate_id UUID,
    actor_user_id UUID NOT NULL REFERENCES app_user(id),
    event_type VARCHAR(40) NOT NULL CHECK (event_type IN (
      'ANALYSIS_CREATED','CANDIDATE_ACCEPTED','CANDIDATE_REJECTED','CANDIDATE_EDITED',
      'CLARIFICATION_REQUESTED','REVIEW_APPROVED','REVIEW_REJECTED'
    )),
    previous_code VARCHAR(40),
    revised_code VARCHAR(40),
    reason VARCHAR(2000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_clinical_event_run
      FOREIGN KEY (tenant_id, analysis_run_id)
      REFERENCES clinical_analysis_run (tenant_id, id),
    CONSTRAINT fk_clinical_event_candidate
      FOREIGN KEY (tenant_id, candidate_id)
      REFERENCES clinical_analysis_candidate (tenant_id, id),
    CONSTRAINT ck_clinical_event_candidate_required CHECK (
      (event_type IN ('CANDIDATE_ACCEPTED','CANDIDATE_REJECTED','CANDIDATE_EDITED','CLARIFICATION_REQUESTED')
        AND candidate_id IS NOT NULL)
      OR (event_type IN ('ANALYSIS_CREATED','REVIEW_APPROVED','REVIEW_REJECTED') AND candidate_id IS NULL)
    )
);
CREATE INDEX idx_clinical_event_run
    ON clinical_analysis_event (tenant_id, analysis_run_id, created_at DESC);


CREATE FUNCTION prevent_clinical_analysis_candidate_mutation() RETURNS trigger
LANGUAGE plpgsql AS $m43$
BEGIN
    RAISE EXCEPTION 'clinical_analysis_candidate is immutable; record a new decision event';
END;
$m43$;
CREATE TRIGGER trg_clinical_analysis_candidate_immutable
    BEFORE UPDATE OR DELETE ON clinical_analysis_candidate
    FOR EACH ROW EXECUTE FUNCTION prevent_clinical_analysis_candidate_mutation();

CREATE FUNCTION protect_clinical_analysis_run_payload() RETURNS trigger
LANGUAGE plpgsql AS $m43$
BEGIN
    IF (to_jsonb(NEW) - 'status') IS DISTINCT FROM (to_jsonb(OLD) - 'status') THEN
        RAISE EXCEPTION 'clinical_analysis_run payload is immutable; only workflow status may change';
    END IF;
    RETURN NEW;
END;
$m43$;
CREATE TRIGGER trg_clinical_analysis_run_payload_immutable
    BEFORE UPDATE ON clinical_analysis_run
    FOR EACH ROW EXECUTE FUNCTION protect_clinical_analysis_run_payload();

CREATE FUNCTION enforce_clinical_analysis_event_actor() RETURNS trigger
LANGUAGE plpgsql AS $m43$
BEGIN
    IF NEW.actor_user_id IS DISTINCT FROM nullif(current_setting('app.user_id', true), '')::uuid THEN
        RAISE EXCEPTION 'clinical analysis event actor must match the authenticated application user';
    END IF;
    RETURN NEW;
END;
$m43$;
CREATE TRIGGER trg_clinical_analysis_event_actor
    BEFORE INSERT ON clinical_analysis_event
    FOR EACH ROW EXECUTE FUNCTION enforce_clinical_analysis_event_actor();

CREATE FUNCTION prevent_clinical_analysis_event_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'clinical_analysis_event is append-only';
END;
$$;
CREATE TRIGGER trg_clinical_analysis_event_append_only
    BEFORE UPDATE OR DELETE ON clinical_analysis_event
    FOR EACH ROW EXECUTE FUNCTION prevent_clinical_analysis_event_mutation();

ALTER TABLE clinical_analysis_run ENABLE ROW LEVEL SECURITY;
ALTER TABLE clinical_analysis_run FORCE ROW LEVEL SECURITY;
CREATE POLICY clinical_analysis_run_tenant_isolation ON clinical_analysis_run
 USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
 WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE clinical_analysis_candidate ENABLE ROW LEVEL SECURITY;
ALTER TABLE clinical_analysis_candidate FORCE ROW LEVEL SECURITY;
CREATE POLICY clinical_analysis_candidate_tenant_isolation ON clinical_analysis_candidate
 USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
 WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE clinical_analysis_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE clinical_analysis_event FORCE ROW LEVEL SECURITY;
CREATE POLICY clinical_analysis_event_tenant_isolation ON clinical_analysis_event
 USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
 WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

-- Spring AI PgVectorStore schema; metadata carries tenant and source licence/effective-date filters.
CREATE TABLE vector_store (
    id UUID PRIMARY KEY,
    content TEXT NOT NULL,
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    embedding vector(1536) NOT NULL
);
CREATE INDEX idx_vector_store_embedding_hnsw
    ON vector_store USING hnsw (embedding vector_cosine_ops);
CREATE INDEX idx_vector_store_tenant_metadata
    ON vector_store ((metadata ->> 'tenant_id'));
ALTER TABLE vector_store ENABLE ROW LEVEL SECURITY;
ALTER TABLE vector_store FORCE ROW LEVEL SECURITY;
CREATE POLICY vector_store_tenant_isolation ON vector_store
 USING (metadata ->> 'tenant_id' = current_setting('app.tenant_id', true))
 WITH CHECK (metadata ->> 'tenant_id' = current_setting('app.tenant_id', true));

COMMENT ON TABLE clinical_analysis_run IS
  'Tenant-scoped immutable record of AI clinical analysis inputs, outputs, model, prompt and token usage.';
COMMENT ON TABLE clinical_analysis_candidate IS
  'Evidence-backed model suggestions. Human decisions are stored separately as append-only events.';
COMMENT ON TABLE clinical_analysis_event IS
  'Append-only coder and reviewer decisions for clinical analysis runs.';
COMMENT ON TABLE vector_store IS
  'Tenant-isolated Spring AI pgvector index. Only licence-approved knowledge chunks may be embedded.';
