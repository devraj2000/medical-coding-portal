package com.devraj2000.coding.coding.trucode;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.concurrent.locks.ReentrantLock;

/** Server-side OAuth client-credentials token provider with expiry-aware caching. */
@Component
public class TruCodeAccessTokenProvider {
    private final RestClient restClient;
    private final String tokenUri, clientId, clientSecret, grantType, authMethod, scope, audience, tokenField;
    private final ReentrantLock lock = new ReentrantLock();
    private volatile String token;
    private volatile Instant expiresAt = Instant.EPOCH;

    public TruCodeAccessTokenProvider(RestClient.Builder builder,
            @Value("${trucode.auth.token-uri:}") String tokenUri,
            @Value("${trucode.client.id:}") String clientId,
            @Value("${trucode.client.secret:}") String clientSecret,
            @Value("${trucode.grant.type:client_credentials}") String grantType,
            @Value("${trucode.auth.client-auth-method:BODY}") String authMethod,
            @Value("${trucode.auth.scope:}") String scope,
            @Value("${trucode.auth.audience:}") String audience,
            @Value("${trucode.auth.token-response-field:access_token}") String tokenField) {
        this.restClient = builder.build();
        this.tokenUri = tokenUri;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.grantType = grantType;
        this.authMethod = authMethod;
        this.scope = scope;
        this.audience = audience;
        this.tokenField = tokenField;
    }

    public String getAccessToken() {
        if (token != null && Instant.now().isBefore(expiresAt.minusSeconds(30))) return token;
        lock.lock();
        try {
            if (token != null && Instant.now().isBefore(expiresAt.minusSeconds(30))) return token;
            if (tokenUri.isBlank() || clientId.isBlank() || clientSecret.isBlank())
                throw new IllegalStateException("TruCode OAuth credentials and token URI must be configured server-side.");
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", grantType);
            if (!scope.isBlank()) form.add("scope", scope);
            if (!audience.isBlank()) form.add("audience", audience);
            RestClient.RequestBodySpec request = restClient.post().uri(tokenUri)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED).accept(MediaType.APPLICATION_JSON);
            if ("BASIC".equalsIgnoreCase(authMethod)) request.headers(h -> h.setBasicAuth(clientId, clientSecret));
            else { form.add("client_id", clientId); form.add("client_secret", clientSecret); }
            JsonNode body = request.body(form).retrieve().body(JsonNode.class);
            if (body == null || body.path(tokenField).asText().isBlank())
                throw new IllegalStateException("TruCode token response did not contain the configured access-token field.");
            token = body.path(tokenField).asText();
            long expiresIn = body.path("expires_in").asLong(300);
            expiresAt = Instant.now().plusSeconds(Math.max(60, expiresIn));
            return token;
        } finally { lock.unlock(); }
    }

    public void invalidate() { token = null; expiresAt = Instant.EPOCH; }
}
