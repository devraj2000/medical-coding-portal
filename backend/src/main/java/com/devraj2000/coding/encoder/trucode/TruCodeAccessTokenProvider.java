package com.devraj2000.coding.encoder.trucode;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * OAuth client-credentials token provider. Vendor-specific request details are
 * configuration-driven; BODY remains the legacy default and must be vendor-confirmed.
 */
@Component
public class TruCodeAccessTokenProvider {
    private static final long EXPIRY_SKEW_SECONDS = 60;

    private final RestClient restClient;
    private final String tokenUri;
    private final String clientId;
    private final String clientSecret;
    private final String grantType;
    private final String authMethod;
    private final String scope;
    private final String audience;
    private final String tokenResponseField;
    private volatile CachedToken cachedToken;

    /** Compatibility constructor retained for focused unit tests and existing callers. */
    public TruCodeAccessTokenProvider(RestClient.Builder builder, String tokenUri,
            String clientId, String clientSecret, String grantType) {
        this(builder, tokenUri, clientId, clientSecret, grantType, "BODY", "", "", "access_token");
    }

    @Autowired
    public TruCodeAccessTokenProvider(RestClient.Builder builder,
            @Value("${trucode.auth.token-uri:}") String tokenUri,
            @Value("${trucode.client.id:}") String clientId,
            @Value("${trucode.client.secret:}") String clientSecret,
            @Value("${trucode.grant.type:${trucode.grant-type:client_credentials}}") String grantType,
            @Value("${trucode.auth.client-auth-method:BODY}") String authMethod,
            @Value("${trucode.auth.scope:}") String scope,
            @Value("${trucode.auth.audience:}") String audience,
            @Value("${trucode.auth.token-response-field:access_token}") String tokenResponseField) {
        this.restClient = builder.build();
        this.tokenUri = tokenUri;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.grantType = Objects.requireNonNullElse(grantType, "client_credentials");
        this.authMethod = Objects.requireNonNullElse(authMethod, "BODY").trim().toUpperCase();
        this.scope = scope;
        this.audience = audience;
        this.tokenResponseField = Objects.requireNonNullElse(tokenResponseField, "access_token");
        if (!this.authMethod.equals("BODY") && !this.authMethod.equals("BASIC")) {
            throw new IllegalArgumentException("Unsupported TruCode client authentication method. Use BODY or BASIC.");
        }
        if (this.tokenResponseField.isBlank()) {
            throw new IllegalArgumentException("TruCode token response field must not be blank.");
        }
    }

    public String getAccessToken() {
        CachedToken current = cachedToken;
        if (current != null && current.isUsable()) return current.value();
        synchronized (this) {
            current = cachedToken;
            if (current != null && current.isUsable()) return current.value();
            cachedToken = requestToken();
            return cachedToken.value();
        }
    }

    private CachedToken requestToken() {
        if (tokenUri == null || tokenUri.isBlank()) {
            throw new IllegalStateException("TruCode token URI is not configured.");
        }
        if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()) {
            throw new IllegalStateException("TruCode client credentials are not configured.");
        }

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", grantType);
        if ("BODY".equals(authMethod)) {
            form.add("client_id", clientId);
            form.add("client_secret", clientSecret);
        }
        if (scope != null && !scope.isBlank()) form.add("scope", scope);
        if (audience != null && !audience.isBlank()) form.add("audience", audience);

        Map<?, ?> response = restClient.post().uri(tokenUri)
                .headers(headers -> {
                    headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
                    headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
                    if ("BASIC".equals(authMethod)) headers.setBasicAuth(clientId, clientSecret);
                })
                .body(form).retrieve().body(Map.class);

        Object tokenValue = response == null ? null : response.get(tokenResponseField);
        if (!(tokenValue instanceof String accessToken) || accessToken.isBlank()) {
            throw new IllegalStateException("TruCode token response did not contain the configured token field.");
        }

        long expiresIn = 300;
        Object expiry = response == null ? null : response.get("expires_in");
        if (expiry instanceof Number number) expiresIn = number.longValue();
        else if (expiry instanceof String value) {
            try { expiresIn = Long.parseLong(value); } catch (NumberFormatException ignored) { /* conservative default */ }
        }
        if (expiresIn <= 0) throw new IllegalStateException("TruCode returned a non-positive token lifetime.");
        return new CachedToken(accessToken, Instant.now().plusSeconds(Math.max(1, expiresIn - EXPIRY_SKEW_SECONDS)));
    }

    private record CachedToken(String value, Instant refreshAt) {
        boolean isUsable() { return Instant.now().isBefore(refreshAt); }
    }
}
