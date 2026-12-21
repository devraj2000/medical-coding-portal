package com.devraj2000.coding.encoder.trucode;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class TruCodeCodeServiceTest {

    @Test
    void rejectsCallsWhenIntegrationIsDisabled() {
        TruCodeCodeService service = new TruCodeCodeService(
                RestClient.builder(), mock(TruCodeAccessTokenProvider.class), "https://example.test/v3", "", false);

        assertFalse(service.isEnabled());
        assertThrows(IllegalStateException.class, service::getMetadata);
        assertThrows(IllegalStateException.class,
                () -> service.getDescription("A00.0", "ICD10CM_DX", null));
    }

    @Test
    void validatesRequiredCodeAndCodeTypeBeforeCallingVendor() {
        TruCodeCodeService service = new TruCodeCodeService(
                RestClient.builder(), mock(TruCodeAccessTokenProvider.class), "https://example.test/v3", "", true);

        assertThrows(IllegalArgumentException.class,
                () -> service.getDescription(" ", "ICD10CM_DX", null));
        assertThrows(IllegalArgumentException.class,
                () -> service.getDescription("A00.0", " ", null));
    }

    @Test
    void retrievesDescriptionWithBearerTokenAndOptionalServiceDate() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        TruCodeAccessTokenProvider tokenProvider = mock(TruCodeAccessTokenProvider.class);
        when(tokenProvider.getAccessToken()).thenReturn("test-token");
        TruCodeCodeService service = new TruCodeCodeService(
                builder, tokenProvider, "https://example.test/v3", "", true);

        server.expect(requestTo("https://example.test/v3/Code/GetDescription?code=A00.0&code_type=ICD10CM_DX&date=2026-01-15"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer test-token"))
                .andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withSuccess("""
                        {"value":"A00.0","code_type":"ICD10CM_DX",
                         "short_description":"Cholera due to Vibrio cholerae 01, biovar cholerae",
                         "medium_description":"Example description"}
                        """, MediaType.APPLICATION_JSON));

        var result = service.getDescription("A00.0", "ICD10CM_DX", LocalDate.of(2026, 1, 15));

        assertEquals("A00.0", result.get("value"));
        assertEquals("ICD10CM_DX", result.get("code_type"));
        assertEquals("Example description", result.get("medium_description"));
        server.verify();
    }

    @Test
    void retrievesMetadataWithBearerToken() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        TruCodeAccessTokenProvider tokenProvider = mock(TruCodeAccessTokenProvider.class);
        when(tokenProvider.getAccessToken()).thenReturn("metadata-token");
        TruCodeCodeService service = new TruCodeCodeService(
                builder, tokenProvider, "https://example.test/v3", "", true);

        server.expect(requestTo("https://example.test/v3/Code/GetMetadata"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer metadata-token"))
                .andRespond(withSuccess("""
                        [{"code_type":"ICD10CM_DX","description":"Diagnosis"}]
                        """, MediaType.APPLICATION_JSON));

        var metadata = service.getMetadata();

        assertEquals(1, metadata.size());
        assertEquals("ICD10CM_DX", metadata.getFirst().get("code_type"));
        server.verify();
    }
}
