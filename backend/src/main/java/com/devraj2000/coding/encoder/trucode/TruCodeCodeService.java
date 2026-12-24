package com.devraj2000.coding.encoder.trucode;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

@Service
public class TruCodeCodeService {
    private final RestClient restClient;
    private final TruCodeAccessTokenProvider tokenProvider;
    private final String baseUrl;
    private final String customerId;
    private final String customerHeaderName;
    private final boolean enabled;

    /** Compatibility constructor retained for existing tests/callers. */
    public TruCodeCodeService(RestClient.Builder builder, TruCodeAccessTokenProvider tokenProvider,
            String baseUrl, String customerId, boolean enabled) {
        this(builder, tokenProvider, baseUrl, customerId, "", enabled);
    }

    @Autowired
    public TruCodeCodeService(RestClient.Builder builder, TruCodeAccessTokenProvider tokenProvider,
            @Value("${trucode.api.base-url:https://ws.trucode.com/v3}") String baseUrl,
            @Value("${trucode.customer.id:}") String customerId,
            @Value("${trucode.customer.header-name:}") String customerHeaderName,
            @Value("${trucode.enabled:false}") boolean enabled) {
        this.restClient = builder.build();
        this.tokenProvider = tokenProvider;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.customerId = customerId;
        this.customerHeaderName = customerHeaderName == null ? "" : customerHeaderName.trim();
        this.enabled = enabled;
        if (enabled && !this.baseUrl.startsWith("https://")) {
            throw new IllegalStateException("Enabled TruCode integration requires an HTTPS API base URL.");
        }
        if (!this.customerHeaderName.isBlank()
                && !this.customerHeaderName.matches("[A-Za-z0-9-]+")) {
            throw new IllegalArgumentException("Invalid configured TruCode customer header name.");
        }
    }

    public boolean isEnabled() { return enabled; }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getMetadata() {
        requireEnabled();
        List<Map<String, Object>> result = restClient.get().uri(baseUrl + "/Code/GetMetadata")
                .headers(this::applyAuth).accept(MediaType.APPLICATION_JSON)
                .retrieve().body(List.class);
        if (result == null) throw new IllegalStateException("TruCode metadata response was empty.");
        return result;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getDescription(String code, String codeType, LocalDate serviceDate) {
        requireEnabled();
        if (code == null || code.isBlank()) throw new IllegalArgumentException("A code is required.");
        if (codeType == null || codeType.isBlank()) throw new IllegalArgumentException("A code type is required.");
        Map<String, Object> result = restClient.get()
                .uri(UriComponentsBuilder.fromUriString(baseUrl).path("/Code/GetDescription")
                        .queryParam("code", code.trim()).queryParam("code_type", codeType.trim())
                        .queryParamIfPresent("date", Optional.ofNullable(serviceDate)).build().encode().toUri())
                .headers(this::applyAuth).accept(MediaType.APPLICATION_JSON)
                .retrieve().body(Map.class);
        if (result == null) throw new IllegalStateException("TruCode description response was empty.");
        return result;
    }

    private void requireEnabled() {
        if (!enabled) throw new IllegalStateException("TruCode integration is disabled.");
    }

    private void applyAuth(HttpHeaders headers) {
        headers.setBearerAuth(tokenProvider.getAccessToken());
        if (!customerHeaderName.isBlank() && customerId != null && !customerId.isBlank()) {
            headers.set(customerHeaderName, customerId);
        }
    }
}
