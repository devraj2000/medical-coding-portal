package com.devraj2000.coding.document;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Claims and completes scan work within a single tenant's RLS context.
 * Network scanning is deliberately performed outside database transactions.
 */
@Service
public class DocumentScanTenantWorker {
    private final JdbcTemplate jdbc;
    private final int batchSize;

    public DocumentScanTenantWorker(JdbcTemplate jdbc,
            @Value("\${app.malware-scan.batch-size:5}") int batchSize) {
        this.jdbc = jdbc;
        this.batchSize = Math.max(1, Math.min(batchSize, 25));
    }

    @Transactional
    public List<ScanClaim> claim(UUID tenantId) {
        setTenant(tenantId);

        // Recover work abandoned by a crashed worker. Exhausted attempts fail closed.
        jdbc.update("""
            UPDATE coding_document
               SET status = CASE WHEN scan_attempts >= 3 THEN 'SCAN_FAILED' ELSE 'QUARANTINED' END,
                   scan_error = 'Previous scan worker lease expired',
                   scan_lease_until = NULL,
                   next_scan_at = now()
             WHERE status = 'SCANNING'
               AND scan_lease_until < now()
            """);

        return jdbc.query("""
            WITH candidates AS (
                SELECT id
                  FROM coding_document
                 WHERE status = 'QUARANTINED'
                   AND scan_attempts < 3
                   AND (next_scan_at IS NULL OR next_scan_at <= now())
                 ORDER BY created_at
                 FOR UPDATE SKIP LOCKED
                 LIMIT ?
            )
            UPDATE coding_document d
               SET status = 'SCANNING',
                   scan_attempts = scan_attempts + 1,
                   scan_started_at = now(),
                   scan_lease_until = now() + interval '10 minutes',
                   scan_error = NULL
              FROM candidates c
             WHERE d.id = c.id
            RETURNING d.id, d.scan_started_at
            """, (rs, row) -> new ScanClaim(
                rs.getObject("id", UUID.class),
                rs.getTimestamp("scan_started_at").toInstant()), batchSize);
    }

    @Transactional
    public void complete(UUID tenantId, ScanClaim claim, ClamAvMalwareScanner.ScanResult result) {
        setTenant(tenantId);
        String status = result.clean() ? "AVAILABLE" : "REJECTED";
        String event = result.clean() ? "MALWARE_SCAN_CLEAN" : "MALWARE_SCAN_INFECTED";
        int changed = jdbc.update("""
            UPDATE coding_document
               SET status = ?,
                   scanned_at = now(),
                   scan_engine = 'ClamAV',
                   scan_signature = ?,
                   scan_error = NULL,
                   scan_lease_until = NULL,
                   next_scan_at = NULL
             WHERE id = ? AND status = 'SCANNING' AND scan_started_at = ?
            """, status, result.signature(), claim.documentId(),
            Timestamp.from(claim.startedAt()));
        if (changed == 1) {
            audit(tenantId, claim.documentId(), event);
        }
    }

    @Transactional
    public void failed(UUID tenantId, ScanClaim claim) {
        setTenant(tenantId);
        int changed = jdbc.update("""
            UPDATE coding_document
               SET status = CASE WHEN scan_attempts >= 3 THEN 'SCAN_FAILED' ELSE 'QUARANTINED' END,
                   scan_engine = 'ClamAV',
                   scan_error = 'Malware scanner unavailable or scan could not be completed',
                   scan_lease_until = NULL,
                   next_scan_at = CASE
                       WHEN scan_attempts >= 3 THEN NULL
                       ELSE now() + (power(2, scan_attempts)::int * interval '1 minute')
                   END
             WHERE id = ? AND status = 'SCANNING' AND scan_started_at = ?
            """, claim.documentId(), Timestamp.from(claim.startedAt()));
        if (changed == 1) {
            audit(tenantId, claim.documentId(), "MALWARE_SCAN_ERROR");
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

    public record ScanClaim(UUID documentId, Instant startedAt) {}
}
