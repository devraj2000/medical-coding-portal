# TruCode M5.1 — sandbox connectivity verification

## Scope

M5.1 hardens and verifies only the two vendor-documented read operations:
- `GET /Code/GetMetadata`
- `GET /Code/GetDescription`

It does not enable undocumented code search, edits, encoder research, or DRG grouping.

## Vendor contract gate

Before using credentials, obtain written confirmation from TruCode for the exact token URL, grant type, client authentication method (BODY or BASIC), scopes/audience, token response field, customer identifier placement, API base URL, and permitted test environment. The application does not infer or probe these values.

## Configuration

All values are server-side environment variables. Client ID, client secret and customer ID remain blank placeholders until deployment configuration. No credentials are committed. The grant type defaults to `client_credentials`, matching the supplied property name `trucode.grant.type`. The token endpoint and BODY/BASIC authentication method still require vendor confirmation.

| Variable | Purpose |
|---|---|
| `TRUCODE_ENABLED` | Explicit feature switch; false by default |
| `TRUCODE_API_BASE_URL` | Approved HTTPS v3 base URL |
| `TRUCODE_TOKEN_URI` | Vendor-confirmed token endpoint |
| `TRUCODE_CLIENT_ID`, `TRUCODE_CLIENT_SECRET` | Credentials from secret manager |
| `TRUCODE_GRANT_TYPE` | Vendor-confirmed grant type; maps to `trucode.grant.type` |
| `TRUCODE_AUTH_METHOD` | `BODY` or `BASIC`, only as vendor specifies |
| `TRUCODE_SCOPE`, `TRUCODE_AUDIENCE` | Optional vendor-confirmed token parameters |
| `TRUCODE_TOKEN_RESPONSE_FIELD` | Vendor-confirmed access-token response key |
| `TRUCODE_CUSTOMER_ID` | Customer identifier, if required |
| `TRUCODE_CUSTOMER_HEADER_NAME` | Exact vendor-confirmed customer header; blank means do not send |

Example PowerShell (replace placeholders; never commit values):

```powershell
$env:TRUCODE_ENABLED = "true"
$env:TRUCODE_API_BASE_URL = "https://wsstage.trucode.com/v3"
$env:TRUCODE_TOKEN_URI = "<vendor-confirmed-token-url>"
$env:TRUCODE_CLIENT_ID = "<client-id>"
$env:TRUCODE_CLIENT_SECRET = "<client-secret>"
$env:TRUCODE_AUTH_METHOD = "BODY" # or BASIC, only per vendor contract
$env:TRUCODE_SCOPE = "<confirmed-scope>"
$env:TRUCODE_AUDIENCE = "<confirmed-audience>"
$env:TRUCODE_TOKEN_RESPONSE_FIELD = "access_token"
$env:TRUCODE_CUSTOMER_ID = "<customer-id>"
$env:TRUCODE_CUSTOMER_HEADER_NAME = "<confirmed-header-name>"
```

Omit optional variables when the vendor contract does not require them.

## Verification

1. Run `mvn -B clean verify`.
2. Configure only vendor-approved staging credentials and a non-PHI sample code.
3. Invoke `TruCodeConnectivityVerifier.verify(code, codeType, serviceDate)` from an authorized operational/admin action or integration test. It calls metadata then description and checks returned code identity.
4. Repeat with a service date and confirm date semantics with TruCode.
5. Verify invalid credentials, expired tokens, 4xx/5xx responses, and network timeouts fail closed.
6. Review logs to ensure tokens, secrets, patient data, and raw vendor payloads are not emitted.

The verifier is deliberately not an application-startup probe: deployments must not make an external vendor dependency a startup requirement. A successful mocked test proves request construction only; live sandbox verification requires credentials and vendor-approved test data.

## Not in M5.1

The supplied API PDFs do not define search, edit, encoder research/reference, or DRG operations. Those remain unavailable until separately documented, licensed, and tested.


## M5.2 — offline contract and reconciliation gate

The automated `TruCodeSandboxContractTest` suite uses synthetic, non-PHI fixtures to verify:
- Metadata is requested before a description lookup during connectivity verification.
- Bearer authorization and an explicitly configured customer header are sent consistently.
- The optional service date is forwarded to the description endpoint.
- The returned code and code type must match the requested identity.
- Disabled integration makes no vendor call.
- Vendor HTTP failures propagate and cannot be reported as successful validation.

These are deterministic mocked contract tests, not proof of live vendor connectivity. The live known-case reconciliation remains a deployment/vendor activity: use a TruCode-approved sandbox, a small set of vendor-approved non-PHI codes, and record expected versus actual descriptions and effective-date behaviour. Do not store licensed response content beyond the permitted licence scope.
