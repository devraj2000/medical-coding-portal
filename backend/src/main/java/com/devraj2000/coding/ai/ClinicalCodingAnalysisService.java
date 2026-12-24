package com.devraj2000.coding.ai;

import com.devraj2000.coding.document.DocumentService;
import com.devraj2000.coding.encoder.trucode.TruCodeCodeService;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.tokenizer.JTokkitTokenCountEstimator;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Orchestrates document-grounded clinical analysis. Document access is delegated
 * to DocumentService, which rechecks the current authenticated user's tenant/facility.
 * TruCode is used only for its documented read-only description lookup.
 */
@Service
public class ClinicalCodingAnalysisService {
    private static final int MAX_PAGES = 1_000;
    private static final int MAX_EVIDENCE_CHARACTERS = 30_000;

    private final DocumentService documents;
    private final OpenAIResponsesClient openAi;
    private final TruCodeCodeService truCode;
    private final JTokkitTokenCountEstimator tokenEstimator = new JTokkitTokenCountEstimator();
    private ClinicalKnowledgeRagService ragService;

    @Autowired
    public ClinicalCodingAnalysisService(
            DocumentService documents,
            OpenAIResponsesClient openAi,
            TruCodeCodeService truCode) {
        this.documents = documents;
        this.openAi = openAi;
        this.truCode = truCode;
    }

    @Autowired(required = false)
    void setRagService(ClinicalKnowledgeRagService ragService) {
        this.ragService = ragService;
    }

    public boolean isEnabled() {
        return openAi.isConfigured();
    }

    public AnalysisResult analyse(UUID documentId, String question,
                                  String releaseContext, LocalDate serviceDate) {
        if (documentId == null) throw new IllegalArgumentException("Select a document.");
        List<DocumentService.ExtractedPage> pages = documents.getExtractedPages(documentId);
        if (pages == null || pages.isEmpty() || pages.size() > MAX_PAGES) {
            throw new IllegalArgumentException("The selected document has no supported extracted pages.");
        }

        Map<Integer, String> pageText = new HashMap<>();
        StringBuilder evidence = new StringBuilder();
        for (DocumentService.ExtractedPage page : pages) {
            if (page.text() == null || page.text().isBlank()) continue;
            pageText.put(page.pageNumber(), page.text());
            String block = "PAGE " + page.pageNumber() + ":\n" + page.text() + "\n\n";
            if (evidence.length() + block.length() > MAX_EVIDENCE_CHARACTERS) {
                throw new IllegalArgumentException("Selected document exceeds the AI analysis context limit.");
            }
            evidence.append(block);
        }
        if (evidence.isEmpty()) throw new IllegalArgumentException("No readable page text is available.");

        String release = releaseContext == null ? "" : releaseContext.trim();
        String enrichedQuestion = (question == null || question.isBlank()
                ? "Extract clinically relevant facts and possible code candidates."
                : question.trim())
                + "\nService date: " + (serviceDate == null ? "not supplied" : serviceDate)
                + "\nCode-set release context supplied by coder: "
                + (release.isBlank() ? "not supplied; do not propose code candidates" : release)
                + "\nDo not infer a release or treat a release label as proof of code validity.";

        String ragContext = ragService == null ? "" : ragService.retrieve(enrichedQuestion, serviceDate);
        String selectedEvidence = selectRelevantEvidence(pages, enrichedQuestion);
        String combinedContext = selectedEvidence;
        if (!ragContext.isBlank()) {
            combinedContext += "\n\nLICENSED CODING REFERENCE CONTEXT (reference only; not patient evidence):\n"
                    + truncateByTokens(ragContext, 1_000);
        }
        OpenAIResponsesClient.AnalysisResponse response = openAi.analyse(combinedContext, enrichedQuestion);
        JsonNode analysis = response.analysis();

        List<ClinicalFact> facts = new ArrayList<>();
        for (JsonNode fact : analysis.path("facts")) {
            List<Evidence> references = validatedEvidence(fact.path("evidence"), pageText);
            if (!references.isEmpty()) {
                facts.add(new ClinicalFact(
                        safeText(fact.path("factType").asText(), 40),
                        safeText(fact.path("text").asText(), 1_000),
                        safeText(fact.path("polarity").asText(), 20),
                        safeText(fact.path("temporality").asText(), 20),
                        references));
            }
        }

        List<String> limitations = textList(analysis.path("limitations"), 20);
        List<CodeCandidate> candidates = new ArrayList<>();
        if (release.isBlank() || serviceDate == null) {
            limitations.add("Code suggestions were withheld because both service date and applicable code-set release context are required.");
        } else {
            for (JsonNode candidate : analysis.path("codeCandidates")) {
                String system = candidate.path("codeSystem").asText("");
                String code = safeText(candidate.path("code").asText(), 40);
                String candidateRelease = safeText(candidate.path("codeSetRelease").asText(), 120);
                if (candidateRelease.isBlank()) continue;
                List<Evidence> references = validatedEvidence(candidate.path("evidence"), pageText);
                if (!supportedCodeSystem(system) || code.isBlank() || references.isEmpty()
                        || !releaseContainsExactEntry(release, candidateRelease)) continue;
                ReferenceResult reference = lookupTruCode(system, code, serviceDate);
                candidates.add(new CodeCandidate(
                        system, code,
                        safeText(candidate.path("display").asText(), 500),
                        safeText(candidate.path("rationale").asText(), 2_000),
                        candidateRelease,
                        references, reference.status(), reference.shortDescription()));
            }
        }

        List<String> questions = textList(analysis.path("clarificationQuestions"), 20);
        return new AnalysisResult(
                response.responseId(), response.model(), safeText(analysis.path("summary").asText(), 4_000),
                List.copyOf(facts), List.copyOf(candidates), List.copyOf(questions),
                List.copyOf(limitations), response.inputTokens(), response.outputTokens(),
                response.estimatedInputTokens(), response.temperature(), true);
    }

    private String selectRelevantEvidence(List<DocumentService.ExtractedPage> pages, String query) {
        List<String> terms = java.util.Arrays.stream(query.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
                .filter(term -> term.length() > 2)
                .filter(term -> !java.util.Set.of("the", "and", "for", "with", "from", "suggest", "extract",
                        "clinical", "clinically", "document", "possible", "candidate", "code", "codes").contains(term))
                .distinct().toList();
        List<DocumentService.ExtractedPage> ranked = pages.stream()
                .filter(page -> page.text() != null && !page.text().isBlank())
                .sorted(java.util.Comparator.<DocumentService.ExtractedPage>comparingInt(page -> {
                    String text = page.text().toLowerCase(Locale.ROOT);
                    return (int) terms.stream().filter(text::contains).count();
                }).reversed().thenComparingInt(DocumentService.ExtractedPage::pageNumber))
                .toList();
        StringBuilder selected = new StringBuilder();
        int budget = 4_600;
        for (DocumentService.ExtractedPage page : ranked) {
            String text = page.text().trim();
            String block = "PAGE " + page.pageNumber() + ":\n" + text + "\n\n";
            int current = tokenEstimator.estimate(selected.toString());
            int blockTokens = tokenEstimator.estimate(block);
            if (current + blockTokens <= budget) {
                selected.append(block);
                continue;
            }
            int remaining = budget - current;
            if (remaining < 100) break;
            int chars = Math.min(text.length(), Math.max(250, remaining * 3));
            String excerpt = text.substring(0, Math.min(chars, text.length()));
            while (chars > 200 && tokenEstimator.estimate("PAGE " + page.pageNumber() + ":\n" + excerpt) > remaining) {
                chars = Math.max(200, chars - 100);
                excerpt = text.substring(0, Math.min(chars, text.length()));
            }
            if (!excerpt.isBlank()) selected.append("PAGE ").append(page.pageNumber()).append(":\n")
                    .append(excerpt).append("\n\n");
            break;
        }
        if (selected.isEmpty()) throw new IllegalArgumentException("No document evidence fits the configured token budget.");
        return selected.toString();
    }

    private String truncateByTokens(String text, int maxTokens) {
        if (tokenEstimator.estimate(text) <= maxTokens) return text;
        int chars = Math.min(text.length(), maxTokens * 3);
        String shortened = text.substring(0, chars);
        while (chars > 0 && tokenEstimator.estimate(shortened) > maxTokens) {
            chars = Math.max(0, chars - 250);
            shortened = text.substring(0, chars);
        }
        return shortened;
    }

    private ReferenceResult lookupTruCode(String system, String code, LocalDate serviceDate) {
        if (!truCode.isEnabled()) return new ReferenceResult("TRUCODE_UNAVAILABLE", "");
        String type = switch (system) {
            case "ICD10CM" -> "ICD10CM_DX";
            case "CPT" -> "CPT4";
            case "HCPCS" -> "HCPCS";
            default -> null;
        };
        if (type == null) return new ReferenceResult("TRUCODE_UNSUPPORTED_TYPE", "");
        try {
            Map<String, Object> result = truCode.getDescription(code, type, serviceDate);
            if (result == null || result.isEmpty()) return new ReferenceResult("TRUCODE_NO_REFERENCE", "");
            String returnedCode = String.valueOf(result.getOrDefault("value", ""));
            if (!code.equalsIgnoreCase(returnedCode)) {
                return new ReferenceResult("TRUCODE_CODE_MISMATCH", "");
            }
            Object description = result.get("short_description");
            return new ReferenceResult("TRUCODE_REFERENCE_FOUND",
                    description == null ? "" : safeText(description.toString(), 500));
        } catch (RuntimeException ex) {
            // Do not leak vendor response bodies or auth details into the UI.
            return new ReferenceResult("TRUCODE_UNAVAILABLE", "");
        }
    }

    private List<Evidence> validatedEvidence(JsonNode array, Map<Integer, String> pageText) {
        List<Evidence> valid = new ArrayList<>();
        if (!array.isArray()) return valid;
        for (JsonNode item : array) {
            int page = item.path("pageNumber").asInt(-1);
            String excerpt = safeText(item.path("excerpt").asText(), 500);
            String source = pageText.get(page);
            if (page > 0 && source != null && !excerpt.isBlank()
                    && normalize(source).contains(normalize(excerpt))) {
                valid.add(new Evidence(page, excerpt));
            }
        }
        return valid;
    }

    private static boolean releaseContainsExactEntry(String suppliedContext, String candidateRelease) {
        String expected = normalize(candidateRelease);
        if (expected.isBlank()) return false;
        return java.util.Arrays.stream(suppliedContext.split("[;,]"))
                .map(ClinicalCodingAnalysisService::normalize)
                .anyMatch(entry -> entry.equals(expected) || entry.endsWith(" " + expected));
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    private static String safeText(String value, int max) {
        if (value == null) return "";
        String normalized = value.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ").trim();
        return normalized.length() > max ? normalized.substring(0, max) : normalized;
    }

    private static List<String> textList(JsonNode node, int maxItems) {
        List<String> values = new ArrayList<>();
        if (node.isArray()) {
            Iterator<JsonNode> iterator = node.elements();
            while (iterator.hasNext() && values.size() < maxItems) {
                String value = safeText(iterator.next().asText(), 500);
                if (!value.isBlank()) values.add(value);
            }
        }
        return values;
    }

    private static boolean supportedCodeSystem(String system) {
        return "ICD10CM".equals(system) || "CPT".equals(system) || "HCPCS".equals(system);
    }

    private record ReferenceResult(String status, String shortDescription) {}
    public record Evidence(int pageNumber, String excerpt) {}
    public record ClinicalFact(String factType, String text, String polarity,
                               String temporality, List<Evidence> evidence) {}
    public record CodeCandidate(String codeSystem, String code, String display,
                                String rationale, String codeSetRelease,
                                List<Evidence> evidence, String truCodeStatus,
                                String truCodeDescription) {}
    public record AnalysisResult(String responseId, String model, String summary,
                                 List<ClinicalFact> facts, List<CodeCandidate> candidates,
                                 List<String> clarificationQuestions, List<String> limitations,
                                 int inputTokens, int outputTokens, boolean requiresHumanReview) {}
}
