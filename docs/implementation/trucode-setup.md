# TruCode local setup and verification

## 1. Obtain the authentication contract

Before enabling the integration, obtain the vendor-approved authentication specification from TruCode. Confirm all of the following:

- Token endpoint URL for the selected environment.
- Whether the client uses form-encoded body credentials, HTTP Basic authentication, or another approved method.
- Required grant type, scopes/audience and any additional parameters.
- Exact token response field names and lifetime semantics.
- Whether a customer/tenant identifier is required, and the exact header or parameter name.
- Whether the API expects any additional subscription/API key header.
- Approved production and staging base URLs.

The current PDFs establish the code metadata and description operations, but not these authentication details. Do not guess them or enable the integration in production based on the provisional token implementation.

## 2. Configure environment variables

Example PowerShell session (replace placeholders with vendor-issued values; do not paste real secrets into source files):

```powershell
$env:TRUCODE_ENABLED = "true"
$env:TRUCODE_API_BASE_URL = "https://wsstage.trucode.com/v3"
$env:TRUCODE_TOKEN_URI = "<vendor-confirmed-token-url>"
$env:TRUCODE_CLIENT_ID = "<client-id>"
$env:TRUCODE_CLIENT_SECRET = "<client-secret>"
$env:TRUCODE_CUSTOMER_ID = "<customer-id>"
```

The current implementation sends `grant_type`, `client_id`, and `client_secret` as an `application/x-www-form-urlencoded` request body and expects `access_token` with optional `expires_in`. This is provisional and must be reconciled with the confirmed vendor contract before use.

## 3. Start the application

Configure PostgreSQL as described in the root README, then run:

```powershell
mvn -B clean verify
mvn spring-boot:run
```

Open `http://localhost:8080/coding`.

## 4. Verify the integration in the vendor-approved environment

1. Confirm the application starts with `TRUCODE_ENABLED=true`.
2. Use **View code metadata** and confirm the response matches the vendor's documented code types and validation metadata.
3. Use a vendor-approved test code and code type with **Look up description**.
4. Repeat with a service date and verify that the date is passed using the vendor-documented format.
5. Verify invalid codes, unavailable service, invalid credentials and expired tokens fail safely.
6. Confirm application logs do not contain client secrets, bearer tokens, patient data or raw vendor error bodies.

Do not use real patient information for connectivity tests.

## 5. Remaining encoder scope

The supplied API documents cover only metadata and description lookup. Code search, edit operations, encoder research/reference and DRG analysis require separate vendor-approved API documentation. The placeholder adapter must remain disabled for those capabilities until the corresponding contracts are implemented and tested.
