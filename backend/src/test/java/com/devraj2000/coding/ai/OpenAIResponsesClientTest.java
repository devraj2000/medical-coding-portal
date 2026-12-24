package com.devraj2000.coding.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenAIResponsesClientTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void sendsStructuredResponsesRequestAndParsesOutput() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OpenAIResponsesClient client = new OpenAIResponsesClient(
                builder, mapper, "test-secret", "test-model", true, "https://api.openai.com/v1");

        String outputText = mapper.writeValueAsString(Map.of(
                "summary", "Clinical summary",
                "facts", List.of(),
                "codeCandidates", List.of(),
                "clarificationQuestions", List.of(),
                "limitations", List.of(),
                "requiresHumanReview", true));
        String responseBody = mapper.writeValueAsString(Map.of(
                "id", "resp_test",
                "status", "completed",
                "model", "test-model",
                "output_text", outputText,
                "usage", Map.of("input_tokens", 12, "output_tokens", 8)));

        server.expect(requestTo("https://api.openai.com/v1/responses"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-secret"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.model").value("test-model"))
                .andExpect(jsonPath("$.store").value(false))
                .andExpect(jsonPath("$.temperature").value(0.1))
                .andExpect(jsonPath("$.max_output_tokens").value(1200))
                .andExpect(jsonPath("$.text.format.type").value("json_schema"))
                .andExpect(jsonPath("$.text.format.schema.properties.facts.items.properties.evidence.items.properties.pageNumber.type").value("integer"))
                .andRespond(withSuccess(responseBody, MediaType.APPLICATION_JSON));

        var result = client.analyse("Page 1: synthetic non-PHI evidence.", "Summarise facts.");
        assertEquals("resp_test", result.responseId());
        assertEquals("Clinical summary", result.analysis().path("summary").asText());
        assertTrue(result.analysis().path("requiresHumanReview").asBoolean());
        assertEquals(12, result.inputTokens());
        assertTrue(result.estimatedInputTokens() > 0);
        assertEquals(0.1, result.temperature());
        server.verify();
    }

    @Test
    void rejectsPromptWhenSpringAiTokenBudgetWouldBeExceeded() {
        OpenAIResponsesClient client = new OpenAIResponsesClient(
                RestClient.builder(), mapper, "test-secret", "test-model", true,
                "https://api.openai.com/v1", 1_000, 500, 0.1);
        assertThrows(IllegalArgumentException.class,
                () -> client.analyse("synthetic ".repeat(5_000), "Summarise the document."));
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
    void rejectsOutputThatDoesNotRequireHumanReview() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OpenAIResponsesClient client = new OpenAIResponsesClient(
                builder, mapper, "test-secret", "test-model", true, "https://api.openai.com/v1");
        String outputText = mapper.writeValueAsString(Map.of(
                "summary", "x", "requiresHumanReview", false));
        String responseBody = mapper.writeValueAsString(Map.of(
                "id", "resp_bad", "status", "completed", "output_text", outputText));
        server.expect(requestTo("https://api.openai.com/v1/responses"))
                .andRespond(withSuccess(responseBody, MediaType.APPLICATION_JSON));
        assertThrows(OpenAIResponsesClient.OpenAiProviderException.class,
                () -> client.analyse("synthetic evidence", "question"));
        server.verify();
    }
}
