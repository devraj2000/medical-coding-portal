package com.devraj2000.coding.ai;

import com.devraj2000.coding.document.DocumentService;
import com.devraj2000.coding.encoder.trucode.TruCodeCodeService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ClinicalCodingAnalysisServiceTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void onlyReturnsFactsAndCandidatesWithVerifiablePageEvidence() throws Exception {
        DocumentService documents = mock(DocumentService.class);
        OpenAIResponsesClient openAi = mock(OpenAIResponsesClient.class);
        TruCodeCodeService truCode = mock(TruCodeCodeService.class);
        UUID documentId = UUID.randomUUID();
        when(documents.getExtractedPages(documentId)).thenReturn(List.of(
                new DocumentService.ExtractedPage(1, "Patient has acute bronchitis. No pneumonia documented.")));
        when(openAi.analyse(anyString(), anyString())).thenReturn(response("""
            {
              "summary":"Acute bronchitis is documented.",
              "facts":[
                {"factType":"diagnosis","text":"Acute bronchitis","polarity":"affirmed","temporality":"current",
                 "evidence":[{"pageNumber":1,"excerpt":"acute bronchitis"}]},
                {"factType":"diagnosis","text":"Pneumonia","polarity":"negated","temporality":"current",
                 "evidence":[{"pageNumber":9,"excerpt":"pneumonia"}]}
              ],
              "codeCandidates":[
                {"codeSystem":"ICD10CM","code":"J20.9","display":"Acute bronchitis, unspecified",
                 "rationale":"Documented diagnosis","codeSetRelease":"FY2026",
                 "evidence":[{"pageNumber":1,"excerpt":"acute bronchitis"}]},
                {"codeSystem":"ICD10CM","code":"J18.9","display":"Pneumonia",
                 "rationale":"No source evidence","codeSetRelease":"FY2026",
                 "evidence":[{"pageNumber":1,"excerpt":"not present in source"}]}
                ,{"codeSystem":"ICD10CM","code":"J20.8","display":"Acute bronchitis",
                 "rationale":"Mismatched release label","codeSetRelease":"FY2026-ALT",
                 "evidence":[{"pageNumber":1,"excerpt":"acute bronchitis"}]}
              ],
              "clarificationQuestions":[],
              "limitations":[],
              "requiresHumanReview":true
            }
            """));
        when(truCode.isEnabled()).thenReturn(true);
        when(truCode.getDescription("J20.9", "ICD10CM_DX", LocalDate.of(2026, 12, 1)))
                .thenReturn(Map.of("value", "J20.9", "short_description", "Acute bronchitis, unspecified"));

        ClinicalCodingAnalysisService service = new ClinicalCodingAnalysisService(documents, openAi, truCode);
        var result = service.analyse(documentId, "Suggest possible diagnosis codes",
                "ICD-10-CM FY2026", LocalDate.of(2026, 12, 1));

        assertEquals(1, result.facts().size());
        assertEquals(1, result.candidates().size());
        assertEquals("TRUCODE_REFERENCE_FOUND", result.candidates().get(0).truCodeStatus());
        assertTrue(result.requiresHumanReview());
        verify(truCode, times(1)).getDescription(anyString(), anyString(), any());
    }

    @Test
    void withholdsCandidatesWhenReleaseContextIsMissing() throws Exception {
        DocumentService documents = mock(DocumentService.class);
        OpenAIResponsesClient openAi = mock(OpenAIResponsesClient.class);
        TruCodeCodeService truCode = mock(TruCodeCodeService.class);
        UUID documentId = UUID.randomUUID();
        when(documents.getExtractedPages(documentId)).thenReturn(List.of(
                new DocumentService.ExtractedPage(1, "Acute bronchitis.")));
        when(openAi.analyse(anyString(), anyString())).thenReturn(response("""
            {"summary":"Summary","facts":[],"codeCandidates":[],"clarificationQuestions":[],
             "limitations":[],"requiresHumanReview":true}
            """));
        ClinicalCodingAnalysisService service = new ClinicalCodingAnalysisService(documents, openAi, truCode);
        var result = service.analyse(documentId, "Analyse", "", null);
        assertTrue(result.candidates().isEmpty());
        assertTrue(result.limitations().stream().anyMatch(s -> s.contains("release context")));
        verifyNoInteractions(truCode);
    }

    private OpenAIResponsesClient.AnalysisResponse response(String json) throws Exception {
        JsonNode node = mapper.readTree(json);
        return new OpenAIResponsesClient.AnalysisResponse("resp_test", "test-model", node, 10, 5);
    }
}
