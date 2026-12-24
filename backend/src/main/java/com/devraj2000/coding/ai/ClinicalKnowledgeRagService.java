package com.devraj2000.coding.ai;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tenant-isolated, licence-aware RAG over approved knowledge chunks.
 * Patient documents are never embedded by this service; only knowledge sources
 * explicitly marked permitted_indexing=true are sent to the embedding provider.
 */
@Service
@ConditionalOnProperty(name = "app.rag.enabled", havingValue = "true")
public class ClinicalKnowledgeRagService {
    private static final int MAX_INDEX_BATCH = 8;
    private static final int MAX_CONTEXT_CHARS = 6_000;

    private final JdbcTemplate jdbc;
    private final VectorStore vectorStore;
    private final int topK;
    private final double similarityThreshold;

    public ClinicalKnowledgeRagService(
            JdbcTemplate jdbc,
            VectorStore vectorStore,
            @Value("${app.rag.vector-top-k:8}") int topK,
            @Value("${app.rag.similarity-threshold:0.62}") double similarityThreshold) {
        this.jdbc = jdbc;
        this.vectorStore = vectorStore;
        this.topK = Math.max(1, Math.min(topK, 12));
        this.similarityThreshold = Math.max(0.1, Math.min(similarityThreshold, 0.95));
    }

    @Transactional
    public String retrieve(String query, LocalDate serviceDate) {
        if (query == null || query.isBlank() || serviceDate == null) return "";
        UUID tenantId = establishTenantContext();
        LocalDate effectiveDate = serviceDate;

        List<KnowledgeChunk> candidates = jdbc.query("""
            SELECT kc.id, kc.source_id, left(kc.chunk_text, 1600) AS chunk_text, kc.section,
                   ks.source_version, ks.source_type, ks.jurisdiction,
                   ks.code_system, ks.licence_class, ks.checksum,
                   ks.effective_from, ks.effective_to
              FROM knowledge_chunk kc
              JOIN knowledge_source ks ON ks.id = kc.source_id
             WHERE ks.status = 'ACTIVE'
               AND ks.permitted_indexing = TRUE
               AND ks.source_version IS NOT NULL AND btrim(ks.source_version) <> ''
               AND ks.licence_class IS NOT NULL AND btrim(ks.licence_class) <> ''
               AND ks.effective_from IS NOT NULL AND ks.effective_from <= ?
               AND (ks.effective_to IS NULL OR ks.effective_to >= ?)
               AND (upper(ks.jurisdiction) LIKE 'US%' OR upper(ks.jurisdiction) IN ('USA', 'UNITED STATES', 'UNITED_STATES'))
               AND kc.search_vector @@ plainto_tsquery('english', ?)
             ORDER BY ts_rank(kc.search_vector, plainto_tsquery('english', ?)) DESC
             LIMIT ?
            """, (rs, row) -> new KnowledgeChunk(
                rs.getObject("id", UUID.class),
                rs.getObject("source_id", UUID.class),
                rs.getString("chunk_text"),
                rs.getString("section"),
                rs.getString("source_version"),
                rs.getString("source_type"),
                rs.getString("jurisdiction"),
                rs.getString("code_system"),
                rs.getString("licence_class"),
                rs.getString("checksum"),
                rs.getObject("effective_from", LocalDate.class),
                rs.getObject("effective_to", LocalDate.class)),
            effectiveDate, effectiveDate, query, query, MAX_INDEX_BATCH);

        List<Document> missing = new ArrayList<>();
        for (KnowledgeChunk chunk : candidates) {
            Integer exists = jdbc.queryForObject("""
                SELECT count(*) FROM vector_store
                 WHERE metadata ->> 'tenant_id' = ?
                   AND metadata ->> 'chunk_id' = ?
                   AND metadata ->> 'source_checksum' = ?
                """, Integer.class, tenantId.toString(), chunk.id().toString(), chunk.checksum());
            if (exists == null || exists == 0) {
                Map<String, Object> metadata = new HashMap<>();
                metadata.put("tenant_id", tenantId.toString());
                metadata.put("chunk_id", chunk.id().toString());
                metadata.put("source_id", chunk.sourceId().toString());
                metadata.put("source_version", chunk.sourceVersion());
                metadata.put("source_type", chunk.sourceType());
                metadata.put("jurisdiction", chunk.jurisdiction());
                metadata.put("code_system", chunk.codeSystem() == null ? "GENERAL" : chunk.codeSystem());
                metadata.put("licence_class", chunk.licenceClass());
                metadata.put("source_checksum", chunk.checksum());
                metadata.put("permitted_indexing", true);
                metadata.put("effective_from", chunk.effectiveFrom() == null ? "" : chunk.effectiveFrom().toString());
                metadata.put("effective_to", chunk.effectiveTo() == null ? "" : chunk.effectiveTo().toString());
                missing.add(new Document(chunk.chunkText(), metadata));
            }
        }
        if (!missing.isEmpty()) vectorStore.add(missing);

        String filter = "tenant_id == '" + tenantId + "'";
        List<Document> matches = vectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(topK)
                .similarityThreshold(similarityThreshold)
                .filterExpression(filter)
                .build());

        StringBuilder context = new StringBuilder();
        for (Document match : matches) {
            String chunkId = String.valueOf(match.getMetadata().getOrDefault("chunk_id", ""));
            String checksum = String.valueOf(match.getMetadata().getOrDefault("source_checksum", ""));
            if (!isStillPermitted(chunkId, checksum, effectiveDate)) continue;
            String text = match.getText() == null ? "" : match.getText().trim();
            if (text.isBlank()) continue;
            String source = "SOURCE " + match.getMetadata().getOrDefault("source_type", "REFERENCE")
                    + " v" + match.getMetadata().getOrDefault("source_version", "unknown")
                    + " / " + match.getMetadata().getOrDefault("jurisdiction", "unspecified")
                    + " / " + match.getMetadata().getOrDefault("code_system", "GENERAL") + ": ";
            int remaining = MAX_CONTEXT_CHARS - context.length();
            if (remaining <= source.length() + 50) break;
            if (text.length() > remaining - source.length()) text = text.substring(0, remaining - source.length());
            context.append(source).append(text).append("\n\n");
        }
        return context.toString().trim();
    }

    private boolean isStillPermitted(String chunkId, String checksum, LocalDate serviceDate) {
        try {
            UUID id = UUID.fromString(chunkId);
            Integer count = jdbc.queryForObject("""
                SELECT count(*)
                  FROM knowledge_chunk kc
                  JOIN knowledge_source ks ON ks.id = kc.source_id
                 WHERE kc.id = ?
                   AND ks.status = 'ACTIVE'
                   AND ks.permitted_indexing = TRUE
                   AND ks.source_version IS NOT NULL AND btrim(ks.source_version) <> ''
                   AND ks.licence_class IS NOT NULL AND btrim(ks.licence_class) <> ''
                   AND ks.effective_from IS NOT NULL AND ks.effective_from <= ?
                   AND (ks.effective_to IS NULL OR ks.effective_to >= ?)
                   AND upper(ks.jurisdiction) IN ('US', 'USA')
                   AND ks.checksum = ?
                """, Integer.class, id, serviceDate, serviceDate, checksum);
            return count != null && count == 1;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private UUID establishTenantContext() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new SecurityException("Authentication required for knowledge retrieval.");
        }
        UUID tenantId = jdbc.query("""
            SELECT tenant_id FROM app_user
             WHERE lower(email) = lower(?) AND status = 'ACTIVE' AND tenant_id IS NOT NULL
            """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, authentication.getName());
        if (tenantId == null) throw new SecurityException("Tenant-scoped access required.");
        jdbc.queryForObject("SELECT set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
        return tenantId;
    }

    private record KnowledgeChunk(UUID id, UUID sourceId, String chunkText, String section,
                                  String sourceVersion, String sourceType, String jurisdiction,
                                  String codeSystem, String licenceClass, String checksum,
                                  LocalDate effectiveFrom, LocalDate effectiveTo) {}
}
