# M3.1 database and storage deployment controls

## Separate migration and runtime identities

Run Flyway with a schema-owner/migration identity. Run the application with a separate
login role that is **not** a table owner, is not a superuser, and does not have
`BYPASSRLS`. Do not use the migration identity as `DB_USER` in production.

Example role setup (execute as the database administrator; replace passwords using
your secret manager):

```sql
CREATE ROLE coding_migrator LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE;
CREATE ROLE coding_runtime LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOBYPASSRLS;

GRANT CONNECT ON DATABASE medical_coding TO coding_runtime;
GRANT USAGE ON SCHEMA public TO coding_runtime;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO coding_runtime;
```

The runtime role must not own any RLS-protected table. Review grants against the
application's least-privilege needs before production; the document audit table has a
database trigger that rejects UPDATE and DELETE even if a broad grant exists.

Configure independent credentials:

- `DB_USER` / `DB_PASSWORD`: `coding_runtime`
- `DB_MIGRATION_USER` / `DB_MIGRATION_PASSWORD`: `coding_migrator`
- `DB_URL` and optional `DB_MIGRATION_URL`: database JDBC URLs

For future tables, grant only the required runtime privileges through migration-owned
default privileges. Never grant `BYPASSRLS`.

## Document encryption key

Set `DOCUMENT_STORAGE_ENCRYPTION_KEY` to a base64-encoded 32-byte random key.
Generate it outside the application and store it in a secret manager. Example PowerShell:

```powershell
$bytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$rng.Dispose()
[Convert]::ToBase64String($bytes)
```

Do not commit the generated key or place it in `application.yml`. Losing the key makes
stored documents unrecoverable; rotate only with a planned decrypt/re-encrypt migration
and a tested backup/restore procedure.

`STORAGE_DIR` must point to a private volume outside the web root. Backups of that
volume and the encryption key must be managed separately and access-controlled.

## Current safety gate

New uploads are persisted as `QUARANTINED`. This increment does not include an
anti-malware scanner, OCR/extraction worker, document download endpoint, or key rotation.
Do not transition documents out of quarantine or process real PHI until scanner
integration, operational permissions, backup/restore, retention/deletion, and the
PostgreSQL integration tests are verified in the target environment.