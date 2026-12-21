package com.devraj2000.coding.encoder.trucode;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * Obtains and caches TruCode OAuth access tokens using the client-credentials grant.
 *
 * The token endpoint is deliberately configuration-driven: its exact URL and any
 * vendor-specific requirements must be confirmed from TruCode's approved API docs.
 */
@Component
public class TruCodeAccessTokenProvider {

    private static final long EXPIRY_SKEW_SECONDS = 60;

    private final RestClient restClient;
    private final String tokenUri;
    private final String clientId;
    private final String clientSecret;
    private final String grantType;

    private volatile CachedToken cachedToken;

    public TruCodeAccessTokenProvider(
            RestClient.Builder restClientBuilder,
            @Value("${trucode.auth.token-uri:}") String tokenUri,
            @Value("${trucode.client.id:}") String clientId,
            @Value("${trucode.client.secret:}") String clientSecret,
            @Value("${trucode.grant-type:client_credentials}") String grantType) {
        this.restClient = restClientBuilder.build();
        this.tokenUri = tokenUri;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.grantType = grantType;
    }

    /**
     * Returns a valid bearer token, requesting a new one when absent or near expiry.
     */
    public String getAccessToken() {
        CachedToken current = cachedToken;
        if (current != null && current.isUsable()) {
            return current.value();
        }

        synchronized (this) {
            current = cachedToken;
            if (current != null && current.isUsable()) {
                return current.value();
            }
            cachedToken = requestToken();
            return cachedToken.value();
        }
    }

    private CachedToken requestToken() {
        if (tokenUri == null || tokenUri.isBlank()) {
            throw new IllegalStateException(
                    "TruCode token URI is not configured. Set TRUCODE_TOKEN_URI from the approved vendor documentation.");
        }
        if (clientId == null || clientId.isBlank()
                || clientSecret == null || clientSecret.isBlank()) {
            throw new IllegalStateException("TruCode client credentials are not configured.");
        }

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", Objects.requireNonNullElse(grantType, "client_credentials"));
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);

        Map response = restClient.post()
                .uri(tokenUri)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .body(form)
                .retrieve()
                .body(Map.class);

        if (response == null || !(response.get("access_token") instanceof String accessToken)
                || accessToken.isBlank()) {
            throw new IllegalStateException("TruCode token response did not contain an access_token.");
        }

        long expiresIn = 300;
        Object expiresInValue = response.get("expires_in");
        if (expiresInValue instanceof Number number) {
            expiresIn = number.longValue();
        } else if (expiresInValue instanceof String value) {
            try {
                expiresIn = Long.parseLong(value);
            } catch (NumberFormatException ignored) {
                // Use conservative default when the optional field is malformed.
            }
        }
        if (expiresIn <= 0) {
            throw new IllegalStateException("TruCode returned a non-positive token lifetime.");
        }

        Instant refreshAt = Instant.now().plusSeconds(Math.max(1, expiresIn - EXPIRY_SKEW_SECONDS));
        return new CachedToken(accessToken, refreshAt);
    }

    private record CachedToken(String value, Instant refreshAt) {
        boolean isUsable() {
            return Instant.now().isBefore(refreshAt);
        }
    }
}
