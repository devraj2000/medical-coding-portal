# TruCode v3 DRG Calculate integration

## Implemented transport

- Production endpoint: `POST https://ws.trucode.com/v3/DRG/Calculate`.
- Base URL is configurable with `TRUCODE_API_BASE_URL`; use the staging host for non-production verification.
- Server-side OAuth client-credentials token acquisition is expiry-cached. The token URI, grant type, client authentication method, scope, audience, and response token field are external configuration.
- Optional customer identifier header is configurable.
- A 401 invalidates the cached token and retries the request once. Other HTTP errors are surfaced; no retry is made for validation or authorization errors.
- Multiple response rows are retained. The mapper extracts primary status, DRG/MDC, grouper/pricer provenance, weight, ALOS/GMLOS, reimbursement and cost-outlier status while retaining each complete raw result.
- DRG 999 is explicitly marked ungroupable.

## Deliberate safety boundary

The documented material supplied for this implementation specifies the endpoint and response envelope but does not provide the complete request JSON schema. Therefore `TruCodeDrgCalculateClient.calculate` accepts a JSON map produced by a future, schema-verified request mapper. This change does **not** guess vendor field names or map the application's encounter DTO into an unverified payload. It also does not automatically finalise or deliver a DRG.

## Required deployment configuration

Set `TRUCODE_ENABLED=true`, `TRUCODE_TOKEN_URI`, `TRUCODE_CLIENT_ID`, `TRUCODE_CLIENT_SECRET`, and any required customer header values through the deployment secret/configuration manager. Keep credentials out of source control. Confirm whether the token endpoint expects BODY or BASIC client authentication with TruCode before enabling production traffic.

## Remaining integration gate

Before enabling encounter-to-DRG execution, implement the request mapper against TruCode's complete request schema (including grouping/pricing sources, diagnosis/procedure structures, POA, and resequencing options), then validate against the TruCode staging tenant. Persist the raw vendor request/response with tenant and encounter provenance through the existing assignment service, and keep every result PROPOSED pending authorised human approval.
