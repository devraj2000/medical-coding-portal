package com.devraj2000.coding.encoder.trucode;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class TruCodeAuthenticationContractTest {
    @Test
    void supportsVendorConfirmedHttpBasicClientAuthentication() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        TruCodeAccessTokenProvider provider = new TruCodeAccessTokenProvider(
                builder, "https://auth.example.test/token", "client-id", "client-secret",
                "client_credentials", "BASIC", "codes.read", "tenant-a", "access_token");

        server.expect(requestTo("https://auth.example.test/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Basic Y2xpZW50LWlkOmNsaWVudC1zZWNyZXQ="))
                .andExpect(content().string(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("grant_type=client_credentials"),
                        org.hamcrest.Matchers.containsString("scope=codes.read"),
                        org.hamcrest.Matchers.containsString("audience=tenant-a"))))
                .andRespond(withSuccess("{\"access_token\":\"opaque-token\",\"expires_in\":3600}",
                        MediaType.APPLICATION_JSON));

        assertEquals("opaque-token", provider.getAccessToken());
        server.verify();
    }

    @Test
    void rejectsUnsupportedAuthenticationMethod() {
        assertThrows(IllegalArgumentException.class, () -> new TruCodeAccessTokenProvider(
                RestClient.builder(), "https://auth.example.test/token", "id", "secret",
                "client_credentials", "QUERY", "", "", "access_token"));
    }
}
