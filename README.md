# Medical Coding Portal

A single-application medical coding workspace built with Java 21, Spring Boot 3.5.7 and Vaadin 24.8.6. The UI and backend run in one Spring Boot process; there is no separate React/Vite frontend or Node development server.

## Technology

- Java 21
- Spring Boot 3.5.7
- Vaadin Flow 24.8.6
- PostgreSQL, Spring Data JPA and Flyway
- Apache Tika for document text extraction
- TruCode Web Services v3 reference lookup (GetMetadata and GetDescription)
- Spring Security with database-backed local authentication and role-based Vaadin routes

## Run locally

Prerequisites: JDK 21, Maven 3.9+, Docker.

1. Start PostgreSQL: `docker compose up -d postgres`
2. Configure `DB_URL`, `DB_USER`, `DB_PASSWORD`.
3. Configure the initial Super Admin using environment variables (see below).
4. From the repository root run: `mvn spring-boot:run`
5. Open http://localhost:8080/login.

The Vaadin Maven plugin manages the frontend build. No separate `npm run dev` process is required.

## Initial Super Admin provisioning

Set both values through the deployment environment or a secrets manager before first startup:

- `APP_BOOTSTRAP_SUPER_ADMIN_EMAIL`
- `APP_BOOTSTRAP_SUPER_ADMIN_PASSWORD` (minimum 14 characters)

The bootstrap runner creates a platform-level account with the `SUPER_ADMIN` role only when that email does not already exist. It never logs the password or overwrites an existing account. If either value is absent, bootstrap is skipped. Do not put credentials in source control, Docker Compose defaults, or application YAML.

Passwords are stored using BCrypt (cost factor 12). The login form is served by Vaadin and protected by Spring Security. Super Admin routes and server-side administrative operations require `ROLE_SUPER_ADMIN`.

## Milestone 2 administration routes

- `/admin` — global Super Admin dashboard
- `/admin/users` — create users, assign roles and enable/disable accounts
- `/admin/organisations` — create and list organisations (tenant records)
- `/admin/facilities` — create and list facilities within an organisation
- `/admin/audit` — latest 250 administrative audit events
- `/login` — authentication

Roles seeded by Flyway: `SUPER_ADMIN`, `ORG_ADMIN`, `FACILITY_ADMIN`, `CODER`, and `REVIEWER`. Super Admin is platform-scoped; all other roles require an organisation assignment when provisioned.

## Security scope and production limitations

This milestone establishes authentication, role-protected administration routes, password hashing, secure first-admin bootstrap, and audit events for administrative writes. It is not yet a complete production identity or compliance implementation:

- MFA is not integrated; enforce it through an approved identity provider before production use.
- Organisation/facility scoping is represented in the schema and user provisioning, but tenant-aware service predicates and RLS policies must be completed and tested before granting tenant users access to PHI-bearing workflows.
- Facility-level user assignments, role changes after creation, password reset/rotation, account recovery, session policy, audit tamper-evidence/retention and system settings UI remain follow-up work.
- Existing clinical routes are authenticated, but their data access must still be reviewed for tenant isolation before real PHI is processed.
- Do not process real PHI until authentication, authorisation, malware scanning, encryption, retention, secure document storage, OCR and applicable privacy/compliance obligations are implemented and validated.

## TruCode integration status

The coding workspace is wired to the Spring service for the documented v3 `GET /Code/GetDescription` and `GET /Code/GetMetadata` operations. The service sends a bearer token obtained from the cached client-credentials token provider, supports an optional service date for description lookup, and is guarded by `TRUCODE_ENABLED`.

**Important authentication blocker:** the supplied TruCode API PDFs document the two code operations but do not establish the OAuth token URL, client authentication method, scopes, or customer-ID placement. The current token request is provisional. Do not enable it against production until TruCode confirms the authentication contract. The broader encoder adapter (code search, edits, DRG analysis) remains intentionally unimplemented because the available API documents do not define those operations.

## Safety

A retrieved code description is reference information, not a coding recommendation. A qualified coder must validate every code, evidence statement, sequencing decision and applicable rule. Ensure required CPT/HCPCS and other content licences are in place.

## Milestones 3 and 4 — Document Intelligence and AI Coding Agent

The implementation roadmap and trust-boundary design are documented in:

- [Milestone 3 and 4 implementation plan](docs/implementation/milestone-3-4-plan.md)
- [AI Coding Agent architecture](docs/architecture/ai-coding-agent.md)

The current OpenAI configuration is `OPENAI_API_KEY` and `OPENAI_MODEL` (default: `gpt-4.1-mini`). Keep the model configurable and verify model access with a synthetic, non-PHI request before enabling the assistant. New agent work should use the Responses API with a bounded server-side tool allow-list. The assistant must not approve or submit codes; human coder review remains mandatory.

**Current implementation gap:** the existing document REST controller keeps its document index in process memory and does not enforce tenant/encounter ownership. The current Vaadin upload is not yet connected to persisted document processing. Complete the tenant-safe persistence, storage, authorisation and RLS gates in Milestone 3 before using real patient data or sending clinical content to an external model.

## Malware scanning

Uploaded documents are encrypted at rest and remain quarantined until the background ClamAV worker receives an explicit clean verdict. See docs/security/malware-scan-workflow.md for local setup, state transitions, and operational controls.
