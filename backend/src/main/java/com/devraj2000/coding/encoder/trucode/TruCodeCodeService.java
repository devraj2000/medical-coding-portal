package com.devraj2000.coding.encoder.trucode;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Client for the documented TruCode v3 Code/GetMetadata and Code/GetDescription
 * web methods. Response payloads remain maps because the vendor documents
 * structural differences between its XML and JSON representations.
 */
@Service
public class TruCodeCodeService {

    private final RestClient restClient;
    private final TruCodeAccessTokenProvider tokenProvider;
    private final String baseUrl;
    private final String customerId;
    private final boolean enabled;

    public TruCodeCodeService(
            RestClient.Builder builder,
            TruCodeAccessTokenProvider tokenProvider,
            @Value("${trucode.api.base-url:https://ws.trucode.com/v3}") String baseUrl,
            @Value("${trucode.customer.id:}") String customerId,
            @Value("${trucode.enabled:false}") boolean enabled) {
        this.restClient = builder.build();
        this.tokenProvider = tokenProvider;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.customerId = customerId;
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Returns the code-type metadata documented by TruCode. */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getMetadata() {
        requireEnabled();
        return restClient.get()
                .uri(baseUrl + "/Code/GetMetadata")
                .headers(this::applyAuth)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(List.class);
    }

    /**
     * Retrieves a code description for a code system and optional service date.
     * The date defaults to TruCode's encounter service date when omitted.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getDescription(String code, String codeType, LocalDate serviceDate) {
        requireEnabled();
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("A code is required.");
        }
        if (codeType == null || codeType.isBlank()) {
            throw new IllegalArgumentException("A code type is required.");
        }

        return restClient.get()
                .uri(UriComponentsBuilder.fromUriString(baseUrl)
                        .path("/Code/GetDescription")
                        .queryParam("code", code.trim())
                        .queryParam("code_type", codeType)
                        .queryParamIfPresent("date", Optional.ofNullable(serviceDate))
                        .build()
                        .encode()
                        .toUri())
                .headers(this::applyAuth)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(Map.class);
    }

    private void requireEnabled() {
        if (!enabled) {
            throw new IllegalStateException(
                    "TruCode integration is disabled. Set TRUCODE_ENABLED=true after configuring vendor credentials.");
        }
    }

    private void applyAuth(HttpHeaders headers) {
        headers.setBearerAuth(tokenProvider.getAccessToken());
        // Customer-ID header placement is intentionally not guessed. Confirm
        // the vendor contract before sending this value to any request header.
    }
}
