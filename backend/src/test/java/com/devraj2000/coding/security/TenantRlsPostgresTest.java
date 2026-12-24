package com.devraj2000.coding.security;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class TenantRlsPostgresTest {
    private static final String RUNTIME_PASSWORD = "runtime-test-password";
    private static final UUID TENANT_A = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_B = UUID.fromString("10000000-0000-4000-8000-000000000002");
    private static final UUID USER_A = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final UUID USER_B = UUID.fromString("20000000-0000-4000-8000-000000000002");
    private static final UUID FACILITY_A = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final UUID FACILITY_B = UUID.fromString("30000000-0000-4000-8000-000000000002");
    private static final UUID ENCOUNTER_A = UUID.fromString("40000000-0000-4000-8000-000000000001");
    private static final UUID ENCOUNTER_B = UUID.fromString("40000000-0000-4000-8000-000000000002");
    private static final UUID DOC_A = UUID.fromString("50000000-0000-4000-8000-000000000001");
    private static final UUID DOC_B = UUID.fromString("50000000-0000-4000-8000-000000000002");

    @Container
    static final PostgreSQLContainer<?> postgres =
        new PostgreSQLContainer<>("pgvector/pgvector:pg16")
            .withDatabaseName("medical_coding")
            .withUsername("migration_owner")
            .withPassword("migration-password");

    @BeforeAll
    static void migrateAndSeed() throws Exception {
        Flyway.configure()
            .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
            .locations("classpath:db/migration")
            .load().migrate();

        try (Connection admin = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             Statement statement = admin.createStatement()) {
            statement.execute("CREATE ROLE coding_runtime LOGIN PASSWORD '" + RUNTIME_PASSWORD
                + "' NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOBYPASSRLS");
            statement.execute("GRANT CONNECT ON DATABASE medical_coding TO coding_runtime");
            statement.execute("GRANT USAGE ON SCHEMA public TO coding_runtime");
            statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO coding_runtime");
            seed(admin);
        }
    }

    private static void seed(Connection admin) throws SQLException {
        try (PreparedStatement tenant = admin.prepareStatement(
                "INSERT INTO tenant (id, name, status) VALUES (?, ?, 'ACTIVE')")) {
            tenant.setObject(1, TENANT_A); tenant.setString(2, "Tenant A"); tenant.executeUpdate();
            tenant.setObject(1, TENANT_B); tenant.setString(2, "Tenant B"); tenant.executeUpdate();
        }
        try (PreparedStatement facility = admin.prepareStatement(
                "INSERT INTO facility (id, tenant_id, name, status) VALUES (?, ?, ?, 'ACTIVE')")) {
            facility.setObject(1, FACILITY_A); facility.setObject(2, TENANT_A); facility.setString(3, "Facility A"); facility.executeUpdate();
            facility.setObject(1, FACILITY_B); facility.setObject(2, TENANT_B); facility.setString(3, "Facility B"); facility.executeUpdate();
        }
        try (PreparedStatement user = admin.prepareStatement("""
                INSERT INTO app_user (id, tenant_id, external_subject, email, status)
                VALUES (?, ?, ?, ?, 'ACTIVE')
                """)) {
            user.setObject(1, USER_A); user.setObject(2, TENANT_A); user.setString(3, "a"); user.setString(4, "a@example.test"); user.executeUpdate();
            user.setObject(1, USER_B); user.setObject(2, TENANT_B); user.setString(3, "b"); user.setString(4, "b@example.test"); user.executeUpdate();
        }
        try (PreparedStatement encounter = admin.prepareStatement("""
                INSERT INTO encounter (id, tenant_id, patient_ref, encounter_type, status, facility_id)
                VALUES (?, ?, ?, 'OUTPATIENT', 'OPEN', ?)
                """)) {
            encounter.setObject(1, ENCOUNTER_A); encounter.setObject(2, TENANT_A); encounter.setString(3, "synthetic-a"); encounter.setObject(4, FACILITY_A); encounter.executeUpdate();
            encounter.setObject(1, ENCOUNTER_B); encounter.setObject(2, TENANT_B); encounter.setString(3, "synthetic-b"); encounter.setObject(4, FACILITY_B); encounter.executeUpdate();
        }
        try (PreparedStatement document = admin.prepareStatement("""
                INSERT INTO coding_document
                  (id, tenant_id, encounter_id, facility_id, uploaded_by, filename,
                   original_filename, content_type, storage_path, sha256, byte_size,
                   status, quarantined_at)
                VALUES (?, ?, ?, ?, ?, 'synthetic.pdf', 'synthetic.pdf',
                        'application/pdf', ?, ?, 10, 'QUARANTINED', now())
                """)) {
            document.setObject(1, DOC_A); document.setObject(2, TENANT_A); document.setObject(3, ENCOUNTER_A);
            document.setObject(4, FACILITY_A); document.setObject(5, USER_A); document.setString(6, DOC_A.toString());
            document.setString(7, "a".repeat(64)); document.executeUpdate();
            document.setObject(1, DOC_B); document.setObject(2, TENANT_B); document.setObject(3, ENCOUNTER_B);
            document.setObject(4, FACILITY_B); document.setObject(5, USER_B); document.setString(6, DOC_B.toString());
            document.setString(7, "b".repeat(64)); document.executeUpdate();
        }
    }

    private Connection runtimeConnection() throws SQLException {
        return DriverManager.getConnection(postgres.getJdbcUrl(), "coding_runtime", RUNTIME_PASSWORD);
    }

    private void setTenant(Connection connection, UUID tenantId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT set_config('app.tenant_id', ?, true)")) {
            statement.setString(1, tenantId.toString());
            statement.execute();
        }
    }

    private int documentCount(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT count(*) FROM coding_document")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    @Test
    void tenantContextFiltersRowsAndResetsAtTransactionEnd() throws Exception {
        try (Connection runtime = runtimeConnection()) {
            runtime.setAutoCommit(false);
            setTenant(runtime, TENANT_A);
            assertEquals(1, documentCount(runtime));
            runtime.commit();

            // set_config(..., true) is transaction-local; a pooled connection cannot leak tenant A.
            assertEquals(0, documentCount(runtime));
            runtime.rollback();
        }
    }

    @Test
    void tenantCannotInsertAnotherTenantsDocument() throws Exception {
        try (Connection runtime = runtimeConnection()) {
            runtime.setAutoCommit(false);
            setTenant(runtime, TENANT_A);
            try (PreparedStatement insert = runtime.prepareStatement("""
                    INSERT INTO coding_document
                      (id, tenant_id, encounter_id, facility_id, uploaded_by, filename,
                       content_type, storage_path, sha256, status)
                    VALUES (?, ?, ?, ?, ?, 'forbidden.pdf', 'application/pdf', ?, ?, 'QUARANTINED')
                    """)) {
                insert.setObject(1, UUID.randomUUID());
                insert.setObject(2, TENANT_B);
                insert.setObject(3, ENCOUNTER_B);
                insert.setObject(4, FACILITY_B);
                insert.setObject(5, USER_B);
                insert.setString(6, UUID.randomUUID().toString());
                insert.setString(7, "c".repeat(64));
                SQLException denied = assertThrows(SQLException.class, insert::executeUpdate);
                assertEquals("42501", denied.getSQLState());
            } finally {
                runtime.rollback();
            }
        }
    }

    @Test
    void databaseRejectsDirectQuarantineToAvailableTransition() throws Exception {
        try (Connection runtime = runtimeConnection()) {
            runtime.setAutoCommit(false);
            setTenant(runtime, TENANT_A);
            SQLException denied;
            try (PreparedStatement update = runtime.prepareStatement(
                    "UPDATE coding_document SET status = 'AVAILABLE' WHERE id = ?")) {
                update.setObject(1, DOC_A);
                denied = assertThrows(SQLException.class, update::executeUpdate);
            }
            assertEquals("23514", denied.getSQLState());
            runtime.rollback();
        }
    }

    @Test
    void databaseAllowsAvailableOnlyAfterRecordedCleanScanTransition() throws Exception {
        try (Connection runtime = runtimeConnection()) {
            runtime.setAutoCommit(false);
            setTenant(runtime, TENANT_A);
            try (PreparedStatement claim = runtime.prepareStatement("""
                    UPDATE coding_document
                       SET status = 'SCANNING',
                           scan_attempts = 1,
                           scan_started_at = now(),
                           scan_lease_until = now() + interval '10 minutes'
                     WHERE id = ?
                    """)) {
                claim.setObject(1, DOC_A);
                assertEquals(1, claim.executeUpdate());
            }
            try (PreparedStatement release = runtime.prepareStatement("""
                    UPDATE coding_document
                       SET status = 'AVAILABLE',
                           scanned_at = now(),
                           scan_engine = 'ClamAV',
                           scan_lease_until = NULL
                     WHERE id = ?
                    """)) {
                release.setObject(1, DOC_A);
                assertEquals(1, release.executeUpdate());
            }
            runtime.commit();
        }
    }

    @Test
    void documentTextRevisionHistoryIsTenantIsolatedAndAppendOnly() throws Exception {
        UUID revisionId = UUID.randomUUID();
        try (Connection admin = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             PreparedStatement page = admin.prepareStatement("""
                INSERT INTO document_page
                  (id, tenant_id, document_id, page_number, extracted_text, extraction_status)
                VALUES (?, ?, ?, 1, 'machine text', 'COMPLETED')
                ON CONFLICT (document_id, page_number) DO UPDATE
                   SET extracted_text = EXCLUDED.extracted_text,
                       extraction_status = EXCLUDED.extraction_status
                """);
             PreparedStatement revision = admin.prepareStatement("""
                INSERT INTO document_text_revision
                  (id, tenant_id, document_id, page_number, previous_text,
                   revised_text, reviewer_id, revision_reason)
                VALUES (?, ?, ?, 1, 'machine text', 'reviewed text', ?, 'Corrected OCR')
                """)) {
            page.setObject(1, UUID.randomUUID());
            page.setObject(2, TENANT_A);
            page.setObject(3, DOC_A);
            page.executeUpdate();
            revision.setObject(1, revisionId);
            revision.setObject(2, TENANT_A);
            revision.setObject(3, DOC_A);
            revision.setObject(4, USER_A);
            revision.executeUpdate();
        }

        try (Connection runtime = runtimeConnection()) {
            runtime.setAutoCommit(false);
            setTenant(runtime, TENANT_B);
            try (PreparedStatement select = runtime.prepareStatement(
                    "SELECT count(*) FROM document_text_revision WHERE id = ?")) {
                select.setObject(1, revisionId);
                try (ResultSet rs = select.executeQuery()) {
                    rs.next();
                    assertEquals(0, rs.getInt(1), "Tenant B must not see Tenant A's revision");
                }
            }
            runtime.commit();

            runtime.setAutoCommit(false);
            setTenant(runtime, TENANT_A);
            try (PreparedStatement update = runtime.prepareStatement(
                    "UPDATE document_text_revision SET revised_text = 'tampered' WHERE id = ?")) {
                update.setObject(1, revisionId);
                SQLException immutable = assertThrows(SQLException.class, update::executeUpdate);
                assertEquals("P0001", immutable.getSQLState(),
                    "Revision history must reject updates even for the owning tenant");
            }
            runtime.rollback();
        }
    }

    @Test
    void m43TablesHaveForcedTenantIsolationAndImmutableDecisionEvents() throws Exception {
        try (Connection admin = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             PreparedStatement policies = admin.prepareStatement("""
                SELECT count(*)
                  FROM pg_class
                 WHERE relname IN ('clinical_analysis_run', 'clinical_analysis_candidate',
                                   'clinical_analysis_event', 'vector_store')
                   AND relrowsecurity = TRUE AND relforcerowsecurity = TRUE
                """);
             ResultSet rs = policies.executeQuery()) {
            assertTrue(rs.next());
            assertEquals(4, rs.getInt(1), "All M4.3 persistence and vector tables must FORCE row-level security");
        }
        try (Connection admin = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             PreparedStatement trigger = admin.prepareStatement("""
                SELECT count(*) FROM pg_trigger
                 WHERE tgname IN ('trg_clinical_analysis_event_append_only',
                                  'trg_clinical_analysis_event_actor',
                                  'trg_clinical_analysis_candidate_immutable',
                                  'trg_clinical_analysis_run_payload_immutable')
                   AND NOT tgisinternal
                """);
             ResultSet rs = trigger.executeQuery()) {
            assertTrue(rs.next());
            assertEquals(4, rs.getInt(1), "Analysis payloads, candidates and decision events must be immutable");
        }
    }

    @Test
    void m43AnalysisPayloadCandidatesAndEventsAreProtected() throws Exception {
        UUID runId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        try (Connection admin = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())) {
            admin.setAutoCommit(false);
            try (PreparedStatement actor = admin.prepareStatement("SELECT set_config('app.user_id', ?, true)")) {
                actor.setString(1, USER_A.toString());
                actor.execute();
            }
            try (PreparedStatement run = admin.prepareStatement("""
                    INSERT INTO clinical_analysis_run
                      (id, tenant_id, document_id, encounter_id, requested_by,
                       model_version, prompt_version, schema_version, temperature, summary)
                    VALUES (?, ?, ?, ?, ?, 'test-model', 'test-prompt', 'test-schema', 0.1, 'Synthetic summary')
                    """)) {
                run.setObject(1, runId); run.setObject(2, TENANT_A); run.setObject(3, DOC_A);
                run.setObject(4, ENCOUNTER_A); run.setObject(5, USER_A);
                assertEquals(1, run.executeUpdate());
            }
            try (PreparedStatement candidate = admin.prepareStatement("""
                    INSERT INTO clinical_analysis_candidate
                      (id, tenant_id, analysis_run_id, code_system, code, display,
                       rationale, code_set_release, evidence, trucode_status)
                    VALUES (?, ?, ?, 'ICD10CM', 'J20.9', 'Synthetic code',
                            'Synthetic rationale', 'FY2026', '[]'::jsonb, 'TRUCODE_UNAVAILABLE')
                    """)) {
                candidate.setObject(1, candidateId); candidate.setObject(2, TENANT_A); candidate.setObject(3, runId);
                assertEquals(1, candidate.executeUpdate());
            }
            try (PreparedStatement event = admin.prepareStatement("""
                    INSERT INTO clinical_analysis_event
                      (id, tenant_id, analysis_run_id, actor_user_id, event_type, reason)
                    VALUES (?, ?, ?, ?, 'ANALYSIS_CREATED', 'Synthetic test event')
                    """)) {
                event.setObject(1, UUID.randomUUID()); event.setObject(2, TENANT_A);
                event.setObject(3, runId); event.setObject(4, USER_A);
                assertEquals(1, event.executeUpdate());
            }
            admin.commit();

            try (PreparedStatement updateCandidate = admin.prepareStatement(
                    "UPDATE clinical_analysis_candidate SET code = 'J18.9' WHERE id = ?")) {
                updateCandidate.setObject(1, candidateId);
                assertEquals("P0001", assertThrows(SQLException.class, updateCandidate::executeUpdate).getSQLState());
                admin.rollback();
            }
            try (PreparedStatement updatePayload = admin.prepareStatement(
                    "UPDATE clinical_analysis_run SET summary = 'tampered' WHERE id = ?")) {
                updatePayload.setObject(1, runId);
                assertEquals("P0001", assertThrows(SQLException.class, updatePayload::executeUpdate).getSQLState());
                admin.rollback();
            }
            try (PreparedStatement updateEvent = admin.prepareStatement(
                    "UPDATE clinical_analysis_event SET reason = 'tampered' WHERE analysis_run_id = ?")) {
                updateEvent.setObject(1, runId);
                assertEquals("P0001", assertThrows(SQLException.class, updateEvent::executeUpdate).getSQLState());
                admin.rollback();
            }
            try (PreparedStatement closeRun = admin.prepareStatement(
                    "UPDATE clinical_analysis_run SET status = 'APPROVED' WHERE id = ?")) {
                closeRun.setObject(1, runId);
                assertEquals(1, closeRun.executeUpdate(), "Only workflow status may change on a persisted run");
            }
            admin.commit();
            admin.setAutoCommit(false);
            try (PreparedStatement actor = admin.prepareStatement("SELECT set_config('app.user_id', ?, true)")) {
                actor.setString(1, USER_A.toString());
                actor.execute();
            }
            try (PreparedStatement spoofed = admin.prepareStatement("""
                    INSERT INTO clinical_analysis_event
                      (id, tenant_id, analysis_run_id, actor_user_id, event_type)
                    VALUES (?, ?, ?, ?, 'ANALYSIS_CREATED')
                    """)) {
                spoofed.setObject(1, UUID.randomUUID()); spoofed.setObject(2, TENANT_A);
                spoofed.setObject(3, runId); spoofed.setObject(4, USER_B);
                assertEquals("P0001", assertThrows(SQLException.class, spoofed::executeUpdate).getSQLState());
            }
            admin.rollback();
        }
    }

    @Test
    void extractionQueueClaimsOnlyCleanDocumentsWithinTenantAndPersistsPages() throws Exception {
        UUID extractionDocumentId = UUID.randomUUID();
        try (Connection admin = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             PreparedStatement seedDocument = admin.prepareStatement("""
                INSERT INTO coding_document
                  (id, tenant_id, encounter_id, facility_id, uploaded_by, filename,
                   original_filename, content_type, storage_path, sha256, byte_size,
                   status, quarantined_at)
                VALUES (?, ?, ?, ?, ?, 'queue-test.pdf', 'queue-test.pdf',
                        'application/pdf', ?, ?, 10, 'QUARANTINED', now())
                """)) {
            seedDocument.setObject(1, extractionDocumentId);
            seedDocument.setObject(2, TENANT_A);
            seedDocument.setObject(3, ENCOUNTER_A);
            seedDocument.setObject(4, FACILITY_A);
            seedDocument.setObject(5, USER_A);
            seedDocument.setString(6, extractionDocumentId.toString());
            seedDocument.setString(7, "f".repeat(64));
            seedDocument.executeUpdate();
        }
        try (Connection runtime = runtimeConnection()) {
            runtime.setAutoCommit(false);
            setTenant(runtime, TENANT_A);
            try (PreparedStatement scanning = runtime.prepareStatement("""
                    UPDATE coding_document
                       SET status = 'SCANNING', scan_attempts = 1,
                           scan_started_at = now(),
                           scan_lease_until = now() + interval '10 minutes'
                     WHERE id = ?
                    """)) {
                scanning.setObject(1, extractionDocumentId);
                assertEquals(1, scanning.executeUpdate());
            }
            try (PreparedStatement release = runtime.prepareStatement("""
                    UPDATE coding_document
                       SET status = 'AVAILABLE', scanned_at = now(),
                           scan_engine = 'ClamAV', scan_lease_until = NULL
                     WHERE id = ?
                    """)) {
                release.setObject(1, extractionDocumentId);
                assertEquals(1, release.executeUpdate());
            }

            UUID claimedId;
            try (PreparedStatement claim = runtime.prepareStatement("""
                    WITH candidates AS (
                        SELECT id FROM coding_document
                         WHERE id = ?
                           AND status = 'AVAILABLE'
                           AND extraction_status = 'PENDING'
                           AND extraction_attempts < 3
                         ORDER BY created_at
                         FOR UPDATE SKIP LOCKED
                         LIMIT 5
                    )
                    UPDATE coding_document d
                       SET extraction_status = 'PROCESSING',
                           extraction_attempts = extraction_attempts + 1,
                           extraction_started_at = now(),
                           extraction_lease_until = now() + interval '10 minutes'
                      FROM candidates c
                     WHERE d.id = c.id
                    RETURNING d.id
                    """)) {
                claim.setObject(1, extractionDocumentId);
                try (ResultSet rs = claim.executeQuery()) {
                assertTrue(rs.next(), "A clean tenant document should be claimable");
                claimedId = rs.getObject(1, UUID.class);
                assertEquals(extractionDocumentId, claimedId);
                assertFalse(rs.next(), "Only the isolated fixture is eligible for this claim");
                }
            }

            try (PreparedStatement complete = runtime.prepareStatement("""
                    UPDATE coding_document
                       SET extracted_text = 'Synthetic extracted clinical text',
                           extraction_status = 'COMPLETED',
                           extraction_completed_at = now(),
                           extraction_lease_until = NULL
                     WHERE id = ? AND status = 'AVAILABLE'
                       AND extraction_status = 'PROCESSING'
                    """)) {
                complete.setObject(1, claimedId);
                assertEquals(1, complete.executeUpdate());
            }
            try (PreparedStatement page = runtime.prepareStatement("""
                    INSERT INTO document_page
                      (id, tenant_id, document_id, page_number, extracted_text, extraction_status)
                    VALUES (?, ?, ?, 1, 'Synthetic extracted clinical text', 'COMPLETED')
                    """)) {
                page.setObject(1, UUID.randomUUID());
                page.setObject(2, TENANT_A);
                page.setObject(3, claimedId);
                assertEquals(1, page.executeUpdate());
            }
            runtime.commit();
        }

        try (Connection tenantB = runtimeConnection()) {
            tenantB.setAutoCommit(false);
            setTenant(tenantB, TENANT_B);
            try (PreparedStatement hidden = tenantB.prepareStatement(
                    "SELECT count(*) FROM coding_document WHERE id = ?")) {
                hidden.setObject(1, extractionDocumentId);
                try (ResultSet rs = hidden.executeQuery()) {
                    rs.next();
                    assertEquals(0, rs.getInt(1),
                        "Tenant B must not claim or read Tenant A's extracted document");
                }
            }
            tenantB.rollback();
        }
    }
}
