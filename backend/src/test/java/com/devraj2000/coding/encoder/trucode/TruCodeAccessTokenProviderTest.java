package com.devraj2000.coding.encoder.trucode;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class TruCodeAccessTokenProviderTest {

    @Test
    void requestsAndCachesClientCredentialsToken() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        TruCodeAccessTokenProvider provider = new TruCodeAccessTokenProvider(
                builder, "https://auth.example.test/token", "client-id", "client-secret", "client_credentials");

        server.expect(requestTo("https://auth.example.test/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().string(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("grant_type=client_credentials"),
                        org.hamcrest.Matchers.containsString("client_id=client-id"),
                        org.hamcrest.Matchers.containsString("client_secret=client-secret"))))
                .andRespond(withSuccess("""
                        {"access_token":"token-123","token_type":"Bearer","expires_in":3600}
                        """, MediaType.APPLICATION_JSON));

        assertEquals("token-123", provider.getAccessToken());
        assertEquals("token-123", provider.getAccessToken());
        server.verify();
    }

    @Test
    void failsClearlyWhenTokenUriIsMissing() {
        TruCodeAccessTokenProvider provider = new TruCodeAccessTokenProvider(
                RestClient.builder(), "", "client-id", "client-secret", "client_credentials");

        IllegalStateException error = assertThrows(IllegalStateException.class, provider::getAccessToken);
        assertTrue(error.getMessage().contains("token URI is not configured"));
    }

    @Test
    void failsWhenCredentialsAreMissing() {
        TruCodeAccessTokenProvider provider = new TruCodeAccessTokenProvider(
                RestClient.builder(), "https://auth.example.test/token", "", "", "client_credentials");

        IllegalStateException error = assertThrows(IllegalStateException.class, provider::getAccessToken);
        assertTrue(error.getMessage().contains("client credentials are not configured"));
    }

    @Test
    void rejectsTokenResponseWithoutAccessToken() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        TruCodeAccessTokenProvider provider = new TruCodeAccessTokenProvider(
                builder, "https://auth.example.test/token", "client-id", "client-secret", "client_credentials");

        server.expect(requestTo("https://auth.example.test/token"))
                .andRespond(withSuccess("{\"expires_in\":3600}", MediaType.APPLICATION_JSON));

        assertThrows(IllegalStateException.class, provider::getAccessToken);
        server.verify();
    }
}
