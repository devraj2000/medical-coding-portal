package com.devraj2000.coding.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenAIResponsesClientTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void sendsStructuredResponsesRequestAndParsesOutputWithoutLoggingContent() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OpenAIResponsesClient client = new OpenAIResponsesClient(
                builder, mapper, "test-secret", "test-model", true, "https://api.openai.com/v1");

        server.expect(requestTo("https://api.openai.com/v1/responses"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-secret"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.model").value("test-model"))
                .andExpect(jsonPath("$.store").value(false))
                .andExpect(jsonPath("$.text.format.type").value("json_schema"))
                .andRespond(withSuccess("""
                    {
                      "id":"resp_test",
                      "status":"completed",
                      "model":"test-model",
                      "output_text":"{\\"summary\\":\\"Clinical summary\\",\\"facts\\":[],\\"codeCandidates\\":[],\\"clarificationQuestions\\":[],\\"limitations\\":[],\\"requiresHumanReview\\":true}",
                      "usage":{"input_tokens":12,"output_tokens":8}
                    }
                    """, MediaType.APPLICATION_JSON));

        var result = client.analyse("Page 1: synthetic non-PHI evidence.", "Summarise facts.");
        assertEquals("resp_test", result.responseId());
        assertEquals("Clinical summary", result.analysis().path("summary").asText());
        assertTrue(result.analysis().path("requiresHumanReview").asBoolean());
        assertEquals(12, result.inputTokens());
        server.verify();
    }

    @Test
    void refusesWhenFeatureFlagIsDisabled() {
        OpenAIResponsesClient client = new OpenAIResponsesClient(
                RestClient.builder(), mapper, "test-secret", "test-model", false,
                "https://api.openai.com/v1");
        assertFalse(client.isConfigured());
        assertThrows(IllegalStateException.class, () -> client.analyse("synthetic evidence", "question"));
    }

    @Test
    void rejectsOutputThatDoesNotRequireHumanReview() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OpenAIResponsesClient client = new OpenAIResponsesClient(
                builder, mapper, "test-secret", "test-model", true, "https://api.openai.com/v1");
        server.expect(requestTo("https://api.openai.com/v1/responses"))
                .andRespond(withSuccess("""
                    {"id":"resp_bad","status":"completed","output_text":"{\\"summary\\":\\"x\\",\\"requiresHumanReview\\":false}"}
                    """, MediaType.APPLICATION_JSON));
        assertThrows(OpenAIResponsesClient.OpenAiProviderException.class,
                () -> client.analyse("synthetic evidence", "question"));
        server.verify();
    }
}
