# Medical Coding Portal MVP

Manual upload → text extraction → OpenAI coding suggestions → human review.

## Stack
Java 21 / Spring Boot 3.5.7, React + TypeScript + Vite, PostgreSQL, Apache Tika, OpenAI Responses API.

## Run
1. Install JDK 21, Maven 3.9+, Node 20+, Docker.
2. Set `OPENAI_API_KEY` in your environment (never commit it).
3. `docker compose up -d postgres`
4. `cd backend && mvn spring-boot:run`
5. In another terminal: `cd frontend && npm install && npm run dev`
6. Open http://localhost:5173.

API: `POST /api/documents` (multipart `file`), `POST /api/documents/{id}/suggestions`, `GET /api/documents/{id}/suggestions`.

## Important limitations
This is a starter MVP, not a validated coding product. AI outputs are unverified suggestions only. No TruCode API or authoritative licensed catalogue is connected yet; CPT content requires appropriate AMA licensing. The model is instructed not to invent codes, but this is not a substitute for deterministic terminology validation. Scanned images require OCR; current extraction is best-effort text extraction only. Add OCR, page-level evidence coordinates, authentication, tenant isolation, malware scanning, encryption, audit logging, retention controls and expert validation before handling real PHI or production use. Assess HIPAA/BAA and applicable privacy obligations before sending PHI to external providers.
