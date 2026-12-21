# Medical Coding Portal

A single-application medical coding workspace built with Java 21, Spring Boot 3.5.7 and Vaadin 24.8.6. The UI and backend run in one Spring Boot process; there is no separate React/Vite frontend or Node development server.

## Technology

- Java 21
- Spring Boot 3.5.7
- Vaadin Flow 24.8.6
- PostgreSQL, Spring Data JPA and Flyway
- Apache Tika for document text extraction
- TruCode Web Services v3 reference lookup (GetMetadata and GetDescription)
- OpenAI integration foundation (suggestions require human validation)

## Run locally

Prerequisites: JDK 21, Maven 3.9+, Docker.

1. Start PostgreSQL: `docker compose up -d postgres`
2. Configure `DB_URL`, `DB_USER`, `DB_PASSWORD`.
3. Configure TruCode only after obtaining its approved authentication specification (see [TruCode setup](docs/implementation/trucode-setup.md)).
4. From the repository root run: `mvn spring-boot:run`
5. Open http://localhost:8080.

The Vaadin Maven plugin manages the frontend build. No separate `npm run dev` process is required.

## UI routes

- `/` — operational overview
- `/encounters` — encounter queue placeholder
- `/coding` — TruCode description lookup and metadata viewer
- `/documents` — document upload entry point
- `/admin` — administration placeholder

## TruCode integration status

The Vaadin coding workspace is wired to the Spring service for the documented v3 `GET /Code/GetDescription` and `GET /Code/GetMetadata` operations. The service sends a bearer token obtained from the cached client-credentials token provider, supports an optional service date for description lookup, and is guarded by `TRUCODE_ENABLED`.

**Important authentication blocker:** the supplied TruCode API PDFs document the two code operations but do not establish the OAuth token URL, client authentication method, scopes, or customer-ID placement. The current token request is a provisional form-encoded client-credentials implementation. Do not enable it against production until TruCode confirms the authentication contract. The broader encoder adapter (code search, edits, DRG analysis) remains intentionally unimplemented because the available API documents do not define those operations.

## Configuration

Set secrets outside source control:

- `TRUCODE_ENABLED=true`
- `TRUCODE_API_BASE_URL=https://ws.trucode.com/v3` (staging: `https://wsstage.trucode.com/v3`)
- `TRUCODE_TOKEN_URI` — vendor-confirmed token endpoint
- `TRUCODE_CLIENT_ID`
- `TRUCODE_CLIENT_SECRET`
- `TRUCODE_CUSTOMER_ID` — retained as configuration until vendor confirms its transport/header placement

Never commit credentials, tokens, or PHI.

## Safety and production readiness

This repository is a development foundation, not a validated coding or billing product. A retrieved description is reference information only. A qualified coder must validate every code, evidence statement, sequencing decision and applicable rule. TruCode metadata/descriptions do not constitute full encoder functionality.

Do not process real PHI until authentication, tenant authorization, malware scanning, encryption, audit logging, retention controls, secure document storage, OCR, operational monitoring and applicable privacy/compliance obligations have been implemented and validated. Ensure required CPT/HCPCS and other content licences are in place.
