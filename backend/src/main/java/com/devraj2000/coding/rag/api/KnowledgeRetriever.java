package com.devraj2000.coding.rag.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Retrieves approved coding references after hard tenant/licence/date filters. */
public interface KnowledgeRetriever {
    List<RetrievedReference> retrieve(CodingResearchQuery query);

    record CodingResearchQuery(UUID tenantId, UUID encounterId, String query,
        String codeSystem, String codeSetVersion, String jurisdiction,
        LocalDate serviceDate) {}

    record RetrievedReference(String sourceId, String sourceVersion,
        String section, String text, String licenceClass,
        LocalDate effectiveFrom, LocalDate effectiveTo, double retrievalScore) {}
}
