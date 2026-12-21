package com.devraj2000.coding.encoder.trucode;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriBuilder;

/**
 * Client for the documented TruCode v3 Code/GetMetadata and Code/GetDescription
 * web methods. Response payloads are retained as JSON maps because the vendor
 * documents structural differences between its XML and JSON representations.
 */
@Service
public class TruCodeCodeService {

    private final RestClient restClient;
    private final TruCodeAccessTokenProvider tokenProvider;
    private final String baseUrl;
    private final String customerId;

    public TruCodeCodeService(
            RestClient.Builder builder,
            TruCodeAccessTokenProvider tokenProvider,
            @Value("${trucode.api.base-url:https://ws.trucode.com/v3}") String baseUrl,
            @Value("${trucode.customer.id:}") String customerId) {
        this.restClient = builder.build();
        this.tokenProvider = tokenProvider;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.customerId = customerId;
    }

    /** Returns the code-type metadata documented by TruCode. */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getMetadata() {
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
    public Map<String, Object> getDescription(
            String code,
            String codeType,
            LocalDate serviceDate) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("code is required");
        }
        if (codeType == null || codeType.isBlank()) {
            throw new IllegalArgumentException("codeType is required");
        }

        return restClient.get()
                .uri(uriBuilder -> {
                    UriBuilder uri = uriBuilder
                            .path(baseUrl + "/Code/GetDescription")
                            .queryParam("code", code)
                            .queryParam("code_type", codeType);
                    if (serviceDate != null) {
                        uri.queryParam("date", serviceDate);
                    }
                    return uri.build();
                })
                .headers(this::applyAuth)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(Map.class);
    }

    private void applyAuth(HttpHeaders headers) {
        headers.setBearerAuth(tokenProvider.getAccessToken());
        if (customerId != null && !customerId.isBlank()) {
            // Header placement is intentionally not guessed; customer ID is
            // configuration only until TruCode confirms whether/how it is sent.
        }
    }
}
