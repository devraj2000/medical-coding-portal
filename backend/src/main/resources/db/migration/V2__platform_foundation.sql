-- Initial platform foundation. Extend tenant ownership and constraints before production.
CREATE TABLE tenant (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE app_user (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id),
    external_subject VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL,
    status VARCHAR(30) NOT NULL,
    UNIQUE (tenant_id, external_subject)
);
CREATE TABLE encounter (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id),
    patient_ref VARCHAR(255) NOT NULL,
    encounter_type VARCHAR(30) NOT NULL CHECK (encounter_type IN ('INPATIENT','OUTPATIENT')),
    service_date DATE,
    admission_date DATE,
    discharge_date DATE,
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, id)
);
CREATE TABLE document_page (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id),
    document_id UUID NOT NULL,
    page_number INTEGER NOT NULL CHECK (page_number > 0),
    extracted_text TEXT,
    extraction_status VARCHAR(30) NOT NULL,
    UNIQUE (document_id, page_number)
);
CREATE TABLE code_set_release (
    id UUID PRIMARY KEY,
    system VARCHAR(30) NOT NULL,
    version VARCHAR(40) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE,
    source_checksum CHAR(64) NOT NULL,
    published_at TIMESTAMPTZ,
    UNIQUE (system, version),
    CHECK (effective_to IS NULL OR effective_to >= effective_from)
);
CREATE TABLE coding_run (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id),
    encounter_id UUID NOT NULL REFERENCES encounter(id),
    workflow_type VARCHAR(30) NOT NULL,
    status VARCHAR(30) NOT NULL,
    model_version VARCHAR(120),
    prompt_version VARCHAR(80),
    ruleset_version VARCHAR(80),
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE code_candidate (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id),
    encounter_id UUID NOT NULL REFERENCES encounter(id),
    coding_run_id UUID NOT NULL REFERENCES coding_run(id),
    code_set_release_id UUID NOT NULL REFERENCES code_set_release(id),
    code_system VARCHAR(30) NOT NULL,
    code VARCHAR(40) NOT NULL,
    description TEXT,
    source VARCHAR(30) NOT NULL,
    rationale TEXT,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE coding_decision (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id),
    candidate_id UUID NOT NULL REFERENCES code_candidate(id),
    reviewer_id UUID NOT NULL REFERENCES app_user(id),
    decision VARCHAR(30) NOT NULL CHECK (decision IN ('APPROVED','REJECTED','QUERY_REQUIRED','MODIFIED')),
    reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE knowledge_source (
    id UUID PRIMARY KEY,
    source_key VARCHAR(160) NOT NULL,
    source_version VARCHAR(80) NOT NULL,
    source_type VARCHAR(40) NOT NULL,
    jurisdiction VARCHAR(40) NOT NULL,
    code_system VARCHAR(30),
    licence_class VARCHAR(60) NOT NULL,
    permitted_indexing BOOLEAN NOT NULL DEFAULT FALSE,
    effective_from DATE,
    effective_to DATE,
    checksum CHAR(64) NOT NULL,
    status VARCHAR(30) NOT NULL,
    UNIQUE (source_key, source_version)
);
CREATE TABLE knowledge_chunk (
    id UUID PRIMARY KEY,
    source_id UUID NOT NULL REFERENCES knowledge_source(id),
    chunk_key VARCHAR(200) NOT NULL,
    section VARCHAR(300),
    chunk_text TEXT NOT NULL,
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    search_vector TSVECTOR GENERATED ALWAYS AS (to_tsvector('english', coalesce(chunk_text,''))) STORED,
    UNIQUE (source_id, chunk_key)
);
CREATE INDEX idx_encounter_tenant_date ON encounter(tenant_id, service_date);
CREATE INDEX idx_coding_run_encounter ON coding_run(tenant_id, encounter_id, created_at DESC);
CREATE INDEX idx_candidate_encounter ON code_candidate(tenant_id, encounter_id, status);
CREATE INDEX idx_knowledge_chunk_fts ON knowledge_chunk USING GIN(search_vector);
-- pgvector extension/embedding column is a separately gated migration once the
-- extension and chosen embedding dimensions are verified in each deployment.
