# TruCode adapter and vendor integration

## Confirmed v3 code services

The supplied TruCode Web Services documentation confirms these production endpoints and HTTP methods:

- `GET https://ws.trucode.com/v3/Code/GetMetadata` — returns JSON/XML metadata for supported code types, decimal placement, validation regex and diagnosis/procedure grouping.
- `GET https://ws.trucode.com/v3/Code/GetDescription` — requires `code` and `code_type`; optional `date` accepts the documented date formats and otherwise defaults to the encounter service date. JSON includes `value`, `code_type`, `short_description`, and `medium_description`.

Staging base URL: `https://wsstage.trucode.com/v3`.

The Spring service calls these two GET operations using JSON and a bearer token. Query parameters are encoded by the URI builder. The API client exposes raw JSON maps because the vendor notes XML and JSON structures can differ. The Vaadin `/coding` workspace now provides description lookup, an optional service date, and a read-only metadata viewer.

## Authentication still needs vendor confirmation

The supplied PDFs do not document the OAuth token endpoint, required token request encoding, whether credentials belong in the request body or HTTP Basic authentication, customer-ID placement, scopes, or token response fields. The token provider currently implements a conventional form-encoded OAuth client-credentials request and expects `access_token` plus optional `expires_in`; treat this as a provisional assumption, not a vendor-verified contract. Obtain the authentication specification and confirm these details with TruCode before enabling the integration.

Configure the token URL with `TRUCODE_TOKEN_URI`, credentials with `TRUCODE_CLIENT_ID` and `TRUCODE_CLIENT_SECRET`, customer ID with `TRUCODE_CUSTOMER_ID`, and environment with `TRUCODE_API_BASE_URL`. Set `TRUCODE_ENABLED=true` only after the authentication contract is confirmed and validated in the vendor-approved environment. Keep secrets out of source control.

## Adapter boundary

The two documented code lookup methods do not implement code search, coding edits, encoder research/reference retrieval, or DRG grouping. `TruCodeEncoderAdapter` remains an explicit placeholder for those capabilities. Do not claim those capabilities from these documents. Before implementing additional operations, obtain their specific vendor documentation and confirm licence permissions, rate limits, service-date semantics, PHI handling, caching and audit requirements.

Never scrape the UI, reverse engineer private endpoints, or index licensed content without written permission. Use TLS, bounded timeouts, correlation IDs and redacted logs. Fail explicitly when the encoder is unavailable; never silently substitute AI output.
