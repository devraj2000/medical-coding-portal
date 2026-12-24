package com.devraj2000.coding.coding.trucode;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;

/**
 * Low-level client for TruCode v3 DRG/Calculate.
 * The payload is intentionally supplied as a JSON object by a versioned mapper;
 * vendor request fields are not guessed or silently synthesized here.
 */
@Component
public class TruCodeDrgCalculateClient {
    private final RestClient restClient;
    private final TruCodeAccessTokenProvider tokens;
    private final String calculateUrl, customerId, customerHeaderName;
    private final boolean enabled;

    public TruCodeDrgCalculateClient(RestClient.Builder builder, TruCodeAccessTokenProvider tokens,
            @Value("${trucode.enabled:false}") boolean enabled,
            @Value("${trucode.api.base-url:https://ws.trucode.com/v3}") String baseUrl,
            @Value("${trucode.customer.id:}") String customerId,
            @Value("${trucode.customer.header-name:}") String customerHeaderName) {
        this.restClient = builder.build();
        this.tokens = tokens;
        this.enabled = enabled;
        this.calculateUrl = baseUrl.replaceAll("/+$", "") + "/DRG/Calculate";
        this.customerId = customerId;
        this.customerHeaderName = customerHeaderName;
    }

    public JsonNode calculate(Map<String, Object> documentedRequest) {
        if (!enabled) throw new IllegalStateException("TruCode integration is disabled.");
        if (documentedRequest == null || documentedRequest.isEmpty())
            throw new IllegalArgumentException("A documented TruCode DRG calculation request is required.");
        try {
            return post(documentedRequest, tokens.getAccessToken());
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 401) {
                tokens.invalidate();
                return post(documentedRequest, tokens.getAccessToken());
            }
            throw ex;
        }
    }

    private JsonNode post(Map<String, Object> payload, String token) {
        return restClient.post().uri(calculateUrl)
                .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                .headers(h -> {
                    h.setBearerAuth(token);
                    if (!customerId.isBlank() && !customerHeaderName.isBlank())
                        h.set(customerHeaderName, customerId);
                })
                .body(payload).retrieve().body(JsonNode.class);
    }

    /** TruCode returns one or more results under drg_calculation_results. */
    public static JsonNode results(JsonNode response) {
        JsonNode results = response == null ? null : response.path("drg_calculation_results")
                .path("drg_calculation_result");
        if (results == null || !results.isArray() || results.isEmpty())
            throw new IllegalStateException("TruCode DRG response contains no calculation results.");
        return results;
    }

    /** DRG 999 is TruCode's ungroupable sentinel, never a final MS-DRG. */
    public static boolean isGroupable(JsonNode result) {
        return result != null && !result.path("grouping_result").path("drg").asText().equals("999")
                && !result.path("grouping_result").path("drg").asText().isBlank();
    }
}
