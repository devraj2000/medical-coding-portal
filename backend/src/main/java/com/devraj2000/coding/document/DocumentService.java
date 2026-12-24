package com.devraj2000.coding.document;

import org.apache.tika.Tika;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@PreAuthorize("hasAnyRole('CODER', 'REVIEWER')")
public class DocumentService {
    private static final long MAX_BYTES = 25L * 1024 * 1024;
    private static final Set<String> ALLOWED_TYPES = Set.of(
        "application/pdf",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "image/png", "image/jpeg", "image/tiff"
    );

    private final JdbcTemplate jdbc;
    private final SecureDocumentStorage storage;
    private final Tika tika = new Tika();

    public DocumentService(JdbcTemplate jdbc, SecureDocumentStorage storage) {
        this.jdbc = jdbc;
        this.storage = storage;
    }

    public record DocumentMetadata(UUID id, String filename, String contentType,
                                   long byteSize, String sha256, String status,
                                   UUID encounterId, String scanError,
                                   String extractionStatus, String extractionError) {}
    public record EncounterOption(UUID id) {}
    public record ExtractedPage(int pageNumber, String text) {}
    public record TextRevision(int pageNumber, String previousText, String revisedText,
                               String reviewer, String reason, String createdAt) {}

    @Transactional
    public DocumentMetadata upload(UUID encounterId, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Choose a non-empty document.");
        }
        return upload(encounterId, file.getOriginalFilename(), file.getBytes());
    }

    @Transactional
    public DocumentMetadata upload(UUID encounterId, String originalFilename, byte[] bytes) throws IOException {
        if (encounterId == null) throw new IllegalArgumentException("An encounter is required.");
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw new IllegalArgumentException("File must be between 1 byte and 25 MB.");
        }

        TenantActor actor = establishTenantContext();
        EncounterScope encounter = jdbc.query("""
            SELECT e.tenant_id, e.facility_id
              FROM encounter e
             WHERE e.id = ?
            """, rs -> rs.next()
                ? new EncounterScope(rs.getObject("tenant_id", UUID.class),
                    rs.getObject("facility_id", UUID.class))
                : null, encounterId);

        if (encounter == null || !actor.tenantId().equals(encounter.tenantId())
                || encounter.facilityId() == null) {
            throw new SecurityException("Encounter access denied.");
        }

        Integer assignment = jdbc.queryForObject("""
            SELECT count(*)
              FROM user_facility uf
              JOIN facility f ON f.id = uf.facility_id
             WHERE uf.user_id = ? AND uf.facility_id = ? AND f.status = 'ACTIVE'
            """, Integer.class, actor.userId(), encounter.facilityId());
        if (assignment == null || assignment != 1) {
            throw new SecurityException("Encounter access denied.");
        }

        String detectedType = tika.detect(bytes);
        if (!ALLOWED_TYPES.contains(detectedType)) {
            throw new IllegalArgumentException("Unsupported document format.");
        }

        UUID documentId = UUID.randomUUID();
        String filename = safeFilename(originalFilename);
        String hash = HexFormat.of().formatHex(sha256(bytes));
        String storageKey = storage.store(documentId, bytes);

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    try { storage.delete(storageKey); }
                    catch (IOException ignored) { /* Reconcile orphaned encrypted objects operationally. */ }
                }
            }
        });

        jdbc.update("""
            INSERT INTO coding_document
              (id, tenant_id, encounter_id, facility_id, uploaded_by,
               filename, original_filename, content_type, storage_path,
               sha256, byte_size, status, extracted_text, quarantined_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'QUARANTINED', NULL, now())
            """, documentId, actor.tenantId(), encounterId, encounter.facilityId(),
            actor.userId(), filename, filename, detectedType, storageKey, hash, bytes.length);

        jdbc.update("""
            INSERT INTO document_audit_event
              (id, tenant_id, document_id, actor_user_id, event_type)
            VALUES (?, ?, ?, ?, 'DOCUMENT_UPLOADED_QUARANTINED')
            """, UUID.randomUUID(), actor.tenantId(), documentId, actor.userId());

        return new DocumentMetadata(documentId, filename, detectedType,
            bytes.length, hash, "QUARANTINED", encounterId, null, "PENDING", null);
    }

    @Transactional(readOnly = true)
    public List<EncounterOption> listAccessibleEncounters() {
        TenantActor actor = establishTenantContext();
        return jdbc.query("""
            SELECT DISTINCT e.id
              FROM encounter e
              JOIN user_facility uf ON uf.facility_id = e.facility_id
                                   AND uf.user_id = ?
              JOIN facility f ON f.id = e.facility_id AND f.status = 'ACTIVE'
             WHERE e.tenant_id = ?
             ORDER BY e.id DESC
            """, (rs, row) -> new EncounterOption(rs.getObject("id", UUID.class)),
            actor.userId(), actor.tenantId());
    }

    @Transactional(readOnly = true)
    public List<DocumentMetadata> listForCurrentUser() {
        TenantActor actor = establishTenantContext();
        return jdbc.query("""
            SELECT d.id, d.filename, d.content_type, d.byte_size, d.sha256,
                   d.status, d.encounter_id, d.scan_error,
                   d.extraction_status, d.extraction_error
              FROM coding_document d
              JOIN user_facility uf ON uf.facility_id = d.facility_id
                                   AND uf.user_id = ?
              JOIN facility f ON f.id = d.facility_id AND f.status = 'ACTIVE'
             WHERE d.tenant_id = ?
             ORDER BY d.created_at DESC
            """, (rs, row) -> new DocumentMetadata(
                rs.getObject("id", UUID.class),
                rs.getString("filename"),
                rs.getString("content_type"),
                rs.getLong("byte_size"),
                rs.getString("sha256"),
                rs.getString("status"),
                rs.getObject("encounter_id", UUID.class),
                rs.getString("scan_error"),
                rs.getString("extraction_status"),
                rs.getString("extraction_error")
            ), actor.userId(), actor.tenantId());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> get(UUID documentId) {
        TenantActor actor = establishTenantContext();
        return jdbc.query("""
            SELECT d.id, d.filename, d.content_type, d.byte_size, d.sha256,
                   d.status, d.encounter_id, d.created_at,
                   d.extraction_status, d.extraction_error
              FROM coding_document d
              JOIN user_facility uf ON uf.facility_id = d.facility_id
                                   AND uf.user_id = ?
              JOIN facility f ON f.id = d.facility_id AND f.status = 'ACTIVE'
             WHERE d.id = ?
            """, rs -> {
                if (!rs.next()) throw new java.util.NoSuchElementException("Document not found.");
                return Map.ofEntries(
                    Map.entry("id", rs.getObject("id", UUID.class).toString()),
                    Map.entry("filename", rs.getString("filename")),
                    Map.entry("contentType", rs.getString("content_type")),
                    Map.entry("byteSize", rs.getLong("byte_size")),
                    Map.entry("sha256", rs.getString("sha256")),
                    Map.entry("status", rs.getString("status")),
                    Map.entry("encounterId", rs.getObject("encounter_id", UUID.class).toString()),
                    Map.entry("createdAt", rs.getTimestamp("created_at").toInstant().toString()),
                    Map.entry("extractionStatus", rs.getString("extraction_status")),
                    Map.entry("extractionError", rs.getString("extraction_error") == null
                        ? "" : rs.getString("extraction_error"))
                );
            }, actor.userId(), documentId);
    }

    @Transactional(readOnly = true)
    public List<ExtractedPage> getExtractedPages(UUID documentId) {
        TenantActor actor = establishTenantContext();
        String extractedText = jdbc.query("""
            SELECT d.extracted_text
              FROM coding_document d
              JOIN user_facility uf ON uf.facility_id = d.facility_id
                                   AND uf.user_id = ?
              JOIN facility f ON f.id = d.facility_id AND f.status = 'ACTIVE'
             WHERE d.id = ?
               AND d.status = 'AVAILABLE'
               AND d.extraction_status = 'COMPLETED'
            """, rs -> rs.next() ? rs.getString(1) : null,
            actor.userId(), documentId);
        if (extractedText == null) {
            throw new java.util.NoSuchElementException("Extracted document text not found.");
        }
        List<ExtractedPage> pages = jdbc.query("""
            SELECT page_number, COALESCE(reviewed_text, extracted_text) AS display_text
              FROM document_page
             WHERE tenant_id = ? AND document_id = ?
             ORDER BY page_number
            """, (rs, row) -> new ExtractedPage(
                rs.getInt("page_number"), rs.getString("display_text")),
            actor.tenantId(), documentId);
        // DOCX extraction is document-level; PDF extraction preserves real page numbers.
        return pages.isEmpty() ? List.of(new ExtractedPage(1, extractedText)) : pages;
    }

    @Transactional(readOnly = true)
    public List<TextRevision> getTextRevisionHistory(UUID documentId) {
        TenantActor actor = establishTenantContext();
        Integer accessible = jdbc.queryForObject("""
            SELECT count(*)
              FROM coding_document d
              JOIN user_facility uf ON uf.facility_id = d.facility_id AND uf.user_id = ?
              JOIN facility f ON f.id = d.facility_id AND f.status = 'ACTIVE'
             WHERE d.id = ? AND d.tenant_id = ?
               AND d.status = 'AVAILABLE' AND d.extraction_status = 'COMPLETED'
            """, Integer.class, actor.userId(), documentId, actor.tenantId());
        if (accessible == null || accessible != 1) {
            throw new SecurityException("Document review access denied.");
        }
        return jdbc.query("""
            SELECT r.page_number, r.previous_text, r.revised_text,
                   u.email AS reviewer, r.revision_reason, r.created_at
              FROM document_text_revision r
              JOIN app_user u ON u.id = r.reviewer_id
             WHERE r.tenant_id = ? AND r.document_id = ?
             ORDER BY r.created_at DESC, r.page_number
            """, (rs, row) -> new TextRevision(
                rs.getInt("page_number"),
                rs.getString("previous_text"),
                rs.getString("revised_text"),
                rs.getString("reviewer"),
                rs.getString("revision_reason"),
                rs.getTimestamp("created_at").toInstant().toString()
            ), actor.tenantId(), documentId);
    }

    /**
     * Saves a human-reviewed page without overwriting machine extraction.
     * The revision and audit event are committed atomically in the caller transaction.
     */
    @Transactional
    public void saveReviewedPage(UUID documentId, int pageNumber, String revisedText, String reason) {
        if (documentId == null || pageNumber < 1) {
            throw new IllegalArgumentException("A valid document and page are required.");
        }
        if (revisedText == null || revisedText.isBlank() || revisedText.length() > 1_000_000) {
            throw new IllegalArgumentException("Reviewed text must contain 1–1,000,000 characters.");
        }
        TenantActor actor = establishTenantContext();
        Integer accessible = jdbc.queryForObject("""
            SELECT count(*)
              FROM coding_document d
              JOIN user_facility uf ON uf.facility_id = d.facility_id AND uf.user_id = ?
              JOIN facility f ON f.id = d.facility_id AND f.status = 'ACTIVE'
             WHERE d.id = ? AND d.tenant_id = ?
               AND d.status = 'AVAILABLE' AND d.extraction_status = 'COMPLETED'
            """, Integer.class, actor.userId(), documentId, actor.tenantId());
        if (accessible == null || accessible != 1) {
            throw new SecurityException("Document review access denied.");
        }

        String previous = jdbc.query("""
            SELECT COALESCE(reviewed_text, extracted_text)
              FROM document_page
             WHERE tenant_id = ? AND document_id = ? AND page_number = ?
            """, rs -> rs.next() ? rs.getString(1) : null,
            actor.tenantId(), documentId, pageNumber);
        if (previous == null && pageNumber == 1) {
            previous = jdbc.query("""
                SELECT extracted_text FROM coding_document
                 WHERE tenant_id = ? AND id = ?
                """, rs -> rs.next() ? rs.getString(1) : null,
                actor.tenantId(), documentId);
        }
        if (previous == null) {
            throw new IllegalArgumentException("The requested extracted page does not exist.");
        }

        jdbc.update("""
            INSERT INTO document_text_revision
              (id, tenant_id, document_id, page_number, previous_text,
               revised_text, reviewer_id, revision_reason)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """, UUID.randomUUID(), actor.tenantId(), documentId, pageNumber,
            previous, revisedText, actor.userId(), safeReviewReason(reason));

        jdbc.update("""
            INSERT INTO document_page
              (id, tenant_id, document_id, page_number, extracted_text,
               reviewed_text, reviewed_by, reviewed_at, extraction_status)
            VALUES (?, ?, ?, ?, ?, ?, ?, now(), 'COMPLETED')
            ON CONFLICT (document_id, page_number) DO UPDATE
               SET reviewed_text = EXCLUDED.reviewed_text,
                   reviewed_by = EXCLUDED.reviewed_by,
                   reviewed_at = EXCLUDED.reviewed_at
            """, UUID.randomUUID(), actor.tenantId(), documentId, pageNumber,
            previous, revisedText, actor.userId());

        jdbc.update("""
            INSERT INTO document_audit_event
              (id, tenant_id, document_id, actor_user_id, actor_type, event_type)
            VALUES (?, ?, ?, ?, 'USER', 'DOCUMENT_TEXT_CORRECTED')
            """, UUID.randomUUID(), actor.tenantId(), documentId, actor.userId());
    }

    private static String safeReviewReason(String reason) {
        if (reason == null || reason.isBlank()) return null;
        String normalized = reason.trim();
        return normalized.length() > 500 ? normalized.substring(0, 500) : normalized;
    }

    private TenantActor establishTenantContext() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new SecurityException("Authentication required.");
        }
        TenantActor actor = jdbc.query("""
            SELECT u.id, u.tenant_id
              FROM app_user u
             WHERE lower(u.email) = lower(?) AND u.status = 'ACTIVE'
            """, rs -> rs.next()
                ? new TenantActor(rs.getObject("id", UUID.class),
                    rs.getObject("tenant_id", UUID.class))
                : null, authentication.getName());
        if (actor == null || actor.tenantId() == null) {
            throw new SecurityException("Tenant-scoped user access required.");
        }
        jdbc.queryForObject("SELECT set_config('app.tenant_id', ?, true)",
            String.class, actor.tenantId().toString());
        return actor;
    }

    private static String safeFilename(String original) {
        String name = original == null ? "upload" : original
            .replaceAll("[\\\\/\\p{Cntrl}]", "_").trim();
        if (name.isBlank()) name = "upload";
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    private static byte[] sha256(byte[] bytes) {
        try { return MessageDigest.getInstance("SHA-256").digest(bytes); }
        catch (Exception ex) { throw new IllegalStateException("SHA-256 unavailable", ex); }
    }

    private record TenantActor(UUID userId, UUID tenantId) {}
    private record EncounterScope(UUID tenantId, UUID facilityId) {}
}
