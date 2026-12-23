package com.devraj2000.coding.document;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Persists extraction state and page text inside one tenant-scoped transaction. */
@Service
public class DocumentExtractionTenantWorker {
    private final JdbcTemplate jdbc;

    public DocumentExtractionTenantWorker(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public List<ExtractionClaim> claim(UUID tenantId, int batchSize) {
        setTenant(tenantId);
        jdbc.update("""
            UPDATE coding_document
               SET extraction_status = CASE
                       WHEN extraction_attempts >= 3 THEN 'FAILED'
                       ELSE 'PENDING'
                   END,
                   extraction_error = 'Previous extraction worker lease expired',
                   extraction_lease_until = NULL,
                   extraction_started_at = NULL
             WHERE status = 'AVAILABLE'
               AND extraction_status = 'PROCESSING'
               AND extraction_lease_until < now()
            """);

        return jdbc.query("""
            WITH candidates AS (
                SELECT id
                  FROM coding_document
                 WHERE status = 'AVAILABLE'
                   AND extraction_status = 'PENDING'
                   AND extraction_attempts < 3
                 ORDER BY created_at
                 FOR UPDATE SKIP LOCKED
                 LIMIT ?
            )
            UPDATE coding_document d
               SET extraction_status = 'PROCESSING',
                   extraction_attempts = extraction_attempts + 1,
                   extraction_started_at = now(),
                   extraction_lease_until = now() + interval '10 minutes',
                   extraction_error = NULL
              FROM candidates c
             WHERE d.id = c.id
            RETURNING d.id, d.content_type, d.extraction_started_at
            """, (rs, row) -> new ExtractionClaim(
                rs.getObject("id", UUID.class),
                rs.getString("content_type"),
                rs.getTimestamp("extraction_started_at").toInstant()), batchSize);
    }

    @Transactional
    public void complete(UUID tenantId, ExtractionClaim claim,
                         DocumentTextExtractor.ExtractionResult result) {
        setTenant(tenantId);
        String status = result.status().name();
        int changed = jdbc.update("""
            UPDATE coding_document
               SET extracted_text = ?,
                   extraction_status = ?,
                   extraction_completed_at = now(),
                   extraction_error = NULL,
                   extraction_lease_until = NULL
             WHERE id = ?
               AND status = 'AVAILABLE'
               AND extraction_status = 'PROCESSING'
               AND extraction_started_at = ?
            """, result.text(), status, claim.documentId(),
            Timestamp.from(claim.startedAt()));
        if (changed != 1) return;

        if (!result.pages().isEmpty()) {
            jdbc.update("DELETE FROM document_page WHERE tenant_id = ? AND document_id = ?",
                tenantId, claim.documentId());
            for (int index = 0; index < result.pages().size(); index++) {
                jdbc.update("""
                    INSERT INTO document_page
                      (id, tenant_id, document_id, page_number, extracted_text, extraction_status)
                    VALUES (?, ?, ?, ?, ?, 'COMPLETED')
                    """, UUID.randomUUID(), tenantId, claim.documentId(),
                    index + 1, result.pages().get(index));
            }
        }
        audit(tenantId, claim.documentId(),
            "UNSUPPORTED".equals(status) ? "DOCUMENT_EXTRACTION_UNSUPPORTED" : "DOCUMENT_TEXT_EXTRACTED");
    }

    @Transactional
    public void failed(UUID tenantId, ExtractionClaim claim, String safeError) {
        setTenant(tenantId);
        int changed = jdbc.update("""
            UPDATE coding_document
               SET extraction_status = 'FAILED',
                   extraction_error = ?,
                   extraction_lease_until = NULL,
                   extraction_completed_at = now()
             WHERE id = ?
               AND status = 'AVAILABLE'
               AND extraction_status = 'PROCESSING'
               AND extraction_started_at = ?
            """, safeError, claim.documentId(), Timestamp.from(claim.startedAt()));
        if (changed == 1) {
            audit(tenantId, claim.documentId(), "DOCUMENT_EXTRACTION_FAILED");
        }
    }

    private void setTenant(UUID tenantId) {
        jdbc.queryForObject("SELECT set_config('app.tenant_id', ?, true)",
            String.class, tenantId.toString());
    }

    private void audit(UUID tenantId, UUID documentId, String eventType) {
        jdbc.update("""
            INSERT INTO document_audit_event
              (id, tenant_id, document_id, actor_user_id, actor_type, event_type)
            VALUES (?, ?, ?, NULL, 'SYSTEM', ?)
            """, UUID.randomUUID(), tenantId, documentId, eventType);
    }

    public record ExtractionClaim(UUID documentId, String contentType, Instant startedAt) {}
}
