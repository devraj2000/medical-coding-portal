# Medical Coding Portal

A single-application medical coding workspace built with Java 21, Spring Boot 3.5.7 and Vaadin 24.8. The UI and backend run in one Spring Boot process; there is no separate React/Vite frontend or Node development server.

## Technology

- Java 21
- Spring Boot 3.5.7
- Vaadin Flow 24.8.6
- PostgreSQL, Spring Data JPA and Flyway
- Apache Tika for document text extraction
- TruCode Web Services v3 adapter foundation
- OpenAI Responses API integration (suggestions require human validation)

## Run locally

Prerequisites: JDK 21, Maven 3.9+, Docker.

1. Start PostgreSQL: `docker compose up -d postgres`
2. Configure `DB_URL`, `DB_USER`, `DB_PASSWORD` and optionally `OPENAI_API_KEY`.
3. From the repository root run: `mvn spring-boot:run`
4. Open http://localhost:8080.

The Vaadin Maven plugin manages the frontend build. No separate `npm run dev` process is required.

## UI routes

- `/` — operational overview
- `/encounters` — encounter queue placeholder
- `/coding` — code lookup workspace
- `/documents` — document upload entry point
- `/admin` — administration placeholder

## Existing backend and TruCode work

The existing Java backend remains under `backend/src/main/java` and resources/migrations remain under `backend/src/main/resources`. The root Maven build compiles these sources as one application. TruCode's documented v3 `Code/GetMetadata` and `Code/GetDescription` client and the provisional OAuth token provider are preserved.

The authentication token endpoint and request contract still require confirmation from TruCode. The code lookup UI is a presentation foundation and is not yet connected to the service. The document upload view is not yet connected to durable document persistence/extraction.

## Safety and production readiness

This repository is a development foundation, not a validated coding or billing product. AI suggestions are unverified decision support only; a qualified coder must validate every code, evidence statement, sequencing decision and applicable rule. TruCode metadata/descriptions do not constitute full encoder functionality.

Do not process real PHI until authentication, tenant authorization, malware scanning, encryption, audit logging, retention controls, secure document storage, OCR, operational monitoring and applicable privacy/compliance obligations have been implemented and validated. Ensure required CPT/HCPCS and other content licences are in place.
