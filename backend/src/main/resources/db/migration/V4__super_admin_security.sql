-- Platform-level authentication and administration foundation.
-- Existing app_user records are retained; new local users receive BCrypt password hashes.
ALTER TABLE app_user ALTER COLUMN tenant_id DROP NOT NULL;
ALTER TABLE app_user ADD COLUMN display_name VARCHAR(200);
ALTER TABLE app_user ADD COLUMN password_hash VARCHAR(100);
CREATE UNIQUE INDEX uq_app_user_email_ci ON app_user (lower(email));

CREATE TABLE app_role (
    id UUID PRIMARY KEY,
    role_code VARCHAR(40) NOT NULL UNIQUE,
    description VARCHAR(250) NOT NULL
);
CREATE TABLE app_permission (
    id UUID PRIMARY KEY,
    permission_code VARCHAR(80) NOT NULL UNIQUE,
    description VARCHAR(250) NOT NULL
);
CREATE TABLE role_permission (
    role_id UUID NOT NULL REFERENCES app_role(id) ON DELETE CASCADE,
    permission_id UUID NOT NULL REFERENCES app_permission(id) ON DELETE CASCADE,
    PRIMARY KEY (role_id, permission_id)
);
CREATE TABLE app_user_role (
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    role_id UUID NOT NULL REFERENCES app_role(id) ON DELETE RESTRICT,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, role_id)
);
CREATE TABLE facility (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE RESTRICT,
    name VARCHAR(200) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, name)
);
CREATE TABLE user_facility (
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    facility_id UUID NOT NULL REFERENCES facility(id) ON DELETE CASCADE,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, facility_id)
);
CREATE TABLE audit_log (
    id UUID PRIMARY KEY,
    actor_email VARCHAR(255) NOT NULL,
    action VARCHAR(100) NOT NULL,
    target_type VARCHAR(80) NOT NULL,
    target_id VARCHAR(100) NOT NULL,
    details TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_log_created_at ON audit_log(created_at DESC);
CREATE INDEX idx_app_user_role_role ON app_user_role(role_id, user_id);

CREATE TABLE system_setting (
    setting_key VARCHAR(120) PRIMARY KEY,
    setting_value TEXT,
    secret_reference VARCHAR(500),
    updated_by VARCHAR(255),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

INSERT INTO app_role (id, role_code, description) VALUES
 ('a1000000-0000-4000-8000-000000000001', 'SUPER_ADMIN', 'Global platform administration'),
 ('a1000000-0000-4000-8000-000000000002', 'ORG_ADMIN', 'Administration within one organisation'),
 ('a1000000-0000-4000-8000-000000000003', 'FACILITY_ADMIN', 'Administration within assigned facilities'),
 ('a1000000-0000-4000-8000-000000000004', 'CODER', 'Medical coding operations'),
 ('a1000000-0000-4000-8000-000000000005', 'REVIEWER', 'Coding review and approval');

INSERT INTO app_permission (id, permission_code, description) VALUES
 ('a2000000-0000-4000-8000-000000000001', 'PLATFORM_ADMIN', 'Manage global platform configuration'),
 ('a2000000-0000-4000-8000-000000000002', 'USER_MANAGE', 'Create and manage users'),
 ('a2000000-0000-4000-8000-000000000003', 'ORG_MANAGE', 'Manage organisations'),
 ('a2000000-0000-4000-8000-000000000004', 'FACILITY_MANAGE', 'Manage facilities'),
 ('a2000000-0000-4000-8000-000000000005', 'AUDIT_READ', 'Read administrative audit logs'),
 ('a2000000-0000-4000-8000-000000000006', 'CODING_WORK', 'Perform coding work'),
 ('a2000000-0000-4000-8000-000000000007', 'CODING_REVIEW', 'Review coding work');

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.role_code = 'SUPER_ADMIN';
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r JOIN app_permission p
  ON p.permission_code IN ('USER_MANAGE', 'ORG_MANAGE', 'FACILITY_MANAGE')
WHERE r.role_code = 'ORG_ADMIN';
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r JOIN app_permission p
  ON p.permission_code IN ('USER_MANAGE', 'FACILITY_MANAGE')
WHERE r.role_code = 'FACILITY_ADMIN';
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r JOIN app_permission p
  ON p.permission_code = 'CODING_WORK'
WHERE r.role_code = 'CODER';
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r JOIN app_permission p
  ON p.permission_code IN ('CODING_WORK', 'CODING_REVIEW')
WHERE r.role_code = 'REVIEWER';

-- Do not apply tenant RLS to global administration tables using an implicit bypass.
-- Tenant-aware service/repository predicates and RLS policies must be added together
-- before tenant-scoped users are granted access to PHI-bearing workflows.
