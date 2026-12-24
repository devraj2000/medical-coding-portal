package com.devraj2000.coding.encoder.trucode;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * M5.2 offline contract/reconciliation tests. They validate only the two
 * documented GET operations and deliberately use synthetic, non-PHI fixtures.
 */
class TruCodeSandboxContractTest {

    @Test
    void metadataThenDescriptionReconcilesRequestedCodeAndType() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        TruCodeAccessTokenProvider tokens = mock(TruCodeAccessTokenProvider.class);
        when(tokens.getAccessToken()).thenReturn("synthetic-token");
        TruCodeCodeService api = new TruCodeCodeService(
                builder, tokens, "https://wsstage.example.test/v3", "tenant-demo", "X-Customer-Id", true);
        TruCodeConnectivityVerifier verifier = new TruCodeConnectivityVerifier(api);

        server.expect(requestTo("https://wsstage.example.test/v3/Code/GetMetadata"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer synthetic-token"))
                .andExpect(header("X-Customer-Id", "tenant-demo"))
                .andRespond(withSuccess("""
                        [{"code_type":"ICD10CM_DX","description":"Diagnosis"}]
                        """, MediaType.APPLICATION_JSON));

        server.expect(requestTo("https://wsstage.example.test/v3/Code/GetDescription?code=A00.0&code_type=ICD10CM_DX&date=2026-01-15"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer synthetic-token"))
                .andExpect(header("X-Customer-Id", "tenant-demo"))
                .andRespond(withSuccess("""
                        {"value":"A00.0","code_type":"ICD10CM_DX",
                         "short_description":"Synthetic description",
                         "medium_description":"Synthetic medium description"}
                        """, MediaType.APPLICATION_JSON));

        var result = verifier.verify("A00.0", "ICD10CM_DX", LocalDate.of(2026, 1, 15));

        assertTrue(result.successful());
        assertTrue(result.metadataReachable());
        assertTrue(result.descriptionReachable());
        server.verify();
    }

    @Test
    void reconciliationFailsWhenVendorReturnsDifferentCodeIdentity() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        TruCodeAccessTokenProvider tokens = mock(TruCodeAccessTokenProvider.class);
        when(tokens.getAccessToken()).thenReturn("synthetic-token");
        TruCodeCodeService api = new TruCodeCodeService(
                builder, tokens, "https://wsstage.example.test/v3", "", true);
        TruCodeConnectivityVerifier verifier = new TruCodeConnectivityVerifier(api);

        server.expect(requestTo("https://wsstage.example.test/v3/Code/GetMetadata"))
                .andRespond(withSuccess("[{\"code_type\":\"ICD10CM_DX\"}]", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://wsstage.example.test/v3/Code/GetDescription?code=A00.0&code_type=ICD10CM_DX"))
                .andRespond(withSuccess("""
                        {"value":"A00.1","code_type":"ICD10CM_DX","short_description":"Synthetic"}
                        """, MediaType.APPLICATION_JSON));

        var result = verifier.verify("A00.0", "ICD10CM_DX", null);

        assertFalse(result.successful());
        assertTrue(result.metadataReachable());
        assertTrue(result.descriptionReachable());
        server.verify();
    }

    @Test
    void verifierDoesNotCallVendorWhenDisabled() {
        TruCodeCodeService api = new TruCodeCodeService(
                RestClient.builder(), mock(TruCodeAccessTokenProvider.class),
                "https://wsstage.example.test/v3", "", false);

        var result = new TruCodeConnectivityVerifier(api).verify("A00.0", "ICD10CM_DX", null);

        assertFalse(result.successful());
        assertFalse(result.metadataReachable());
        assertFalse(result.descriptionReachable());
    }

    @Test
    void vendorFailurePropagatesRatherThanReportingSuccessfulValidation() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        TruCodeAccessTokenProvider tokens = mock(TruCodeAccessTokenProvider.class);
        when(tokens.getAccessToken()).thenReturn("synthetic-token");
        TruCodeCodeService api = new TruCodeCodeService(
                builder, tokens, "https://wsstage.example.test/v3", "", true);

        server.expect(requestTo("https://wsstage.example.test/v3/Code/GetMetadata"))
                .andRespond(withServerError());

        assertThrows(org.springframework.web.client.HttpServerErrorException.class, api::getMetadata);
        server.verify();
    }
}
