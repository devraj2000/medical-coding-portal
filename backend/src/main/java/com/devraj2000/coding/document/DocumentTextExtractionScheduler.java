package com.devraj2000.coding.document;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Processes only AVAILABLE documents. The database claim is committed before
 * file parsing so expensive parsing never holds a row lock or DB transaction.
 */
@Component
@ConditionalOnProperty(name = "app.document-extraction.enabled", havingValue = "true", matchIfMissing = true)
public class DocumentTextExtractionScheduler {
    private static final Logger log = LoggerFactory.getLogger(DocumentTextExtractionScheduler.class);
    private static final String SAFE_FAILURE =
        "Text extraction failed. The file may be damaged or may require OCR.";

    private final JdbcTemplate jdbc;
    private final DocumentExtractionTenantWorker worker;
    private final SecureDocumentStorage storage;
    private final DocumentTextExtractor extractor;
    private final int batchSize;

    public DocumentTextExtractionScheduler(JdbcTemplate jdbc,
            DocumentExtractionTenantWorker worker,
            SecureDocumentStorage storage,
            DocumentTextExtractor extractor,
            @Value("${app.document-extraction.batch-size:5}") int batchSize) {
        this.jdbc = jdbc;
        this.worker = worker;
        this.storage = storage;
        this.extractor = extractor;
        this.batchSize = Math.max(1, Math.min(batchSize, 25));
    }

    @Scheduled(fixedDelayString = "${app.document-extraction.poll-interval-ms:7000}")
    public void extractAvailableDocuments() {
        List<UUID> tenants = jdbc.query("""
            SELECT id FROM tenant
             WHERE status = 'ACTIVE'
             ORDER BY id
             LIMIT 1000
            """, (rs, row) -> rs.getObject(1, UUID.class));
        for (UUID tenantId : tenants) {
            try {
                for (DocumentExtractionTenantWorker.ExtractionClaim claim :
                        worker.claim(tenantId, batchSize)) {
                    extractOne(tenantId, claim);
                }
            } catch (Exception ex) {
                log.warn("Document extraction batch failed for tenant {}", tenantId, ex);
            }
        }
    }

    private void extractOne(UUID tenantId, DocumentExtractionTenantWorker.ExtractionClaim claim) {
        try {
            byte[] content = storage.read(claim.documentId());
            DocumentTextExtractor.ExtractionResult result =
                extractor.extract(claim.contentType(), content);
            worker.complete(tenantId, claim, result);
        } catch (Exception ex) {
            // Never log or persist extracted content, document bytes, or parser payloads.
            log.warn("Text extraction failed for document {}", claim.documentId(), ex);
            try {
                worker.failed(tenantId, claim, SAFE_FAILURE);
            } catch (Exception persistenceFailure) {
                log.error("Unable to persist extraction failure for document {}",
                    claim.documentId(), persistenceFailure);
            }
        }
    }
}
