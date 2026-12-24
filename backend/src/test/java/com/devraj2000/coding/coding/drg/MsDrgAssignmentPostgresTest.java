package com.devraj2000.coding.coding.drg;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class MsDrgAssignmentPostgresTest {
    private static final UUID TENANT = UUID.fromString("71000000-0000-4000-8000-000000000001");
    private static final UUID USER = UUID.fromString("72000000-0000-4000-8000-000000000001");
    private static final UUID FACILITY = UUID.fromString("73000000-0000-4000-8000-000000000001");
    private static final UUID ENCOUNTER = UUID.fromString("74000000-0000-4000-8000-000000000001");

    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("pgvector/pgvector:pg16")
            .withDatabaseName("medical_coding")
            .withUsername("migration_owner")
            .withPassword("migration-password");

    private static JdbcTemplate jdbc;
    private static TransactionTemplate transactions;
    private static MsDrgAssignmentService service;

    @BeforeAll
    static void migrateAndSeed() {
        Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration").load().migrate();
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        service = new MsDrgAssignmentService(jdbc, new ObjectMapper());

        jdbc.update("INSERT INTO tenant(id,name,status) VALUES (?,?,'ACTIVE')", TENANT, "DRG Test Tenant");
        jdbc.update("INSERT INTO facility(id,tenant_id,name,status) VALUES (?,?,?,'ACTIVE')",
                FACILITY, TENANT, "DRG Test Facility");
        jdbc.update("""
                INSERT INTO app_user(id,tenant_id,external_subject,email,status)
                VALUES (?,?,? ,?,'ACTIVE')
                """, USER, TENANT, "drg-test-user", "drg-test@example.test");
        jdbc.update("""
                INSERT INTO encounter(id,tenant_id,patient_ref,encounter_type,status,facility_id)
                VALUES (?,?,?,'INPATIENT','OPEN',?)
                """, ENCOUNTER, TENANT, "synthetic-inpatient", FACILITY);
    }

    @Test
    void persistsVersionedGrouperResultAndAuditEventInPostgres() {
        UUID assignmentId = transactions.execute(status -> service.recordResult(TENANT, USER, ENCOUNTER, null,
                new MsDrgAssignmentService.GrouperResult(
                        "CMS MS-DRG Grouper", "44.0", "470", "Major hip and knee joint replacement",
                        "08", "Musculoskeletal system", 1, 1, new BigDecimal("1.234500"),
                        new BigDecimal("2.100"), new BigDecimal("3.400"), "M16.11",
                        List.of("I10"), List.of("0SR90JZ"),
                        Map.of("dischargeDate", "2026-10-15", "age", 67),
                        Map.of("drg", "470", "grouperVersion", "44.0"),
                        "PROPOSED", "CMS:MS-DRG:V44.0", "synthetic integration test")));

        assertNotNull(assignmentId);
        Integer assignmentCount = transactions.execute(status -> {
            jdbc.queryForObject("SELECT set_config('app.tenant_id', ?, true)", String.class, TENANT.toString());
            return jdbc.queryForObject("SELECT count(*) FROM ms_drg_assignment WHERE id=? AND drg_code='470'",
                    Integer.class, assignmentId);
        });
        Integer eventCount = transactions.execute(status -> {
            jdbc.queryForObject("SELECT set_config('app.tenant_id', ?, true)", String.class, TENANT.toString());
            return jdbc.queryForObject("SELECT count(*) FROM ms_drg_assignment_event WHERE assignment_id=? AND event_type='ASSIGNED'",
                    Integer.class, assignmentId);
        });
        assertEquals(1, assignmentCount);
        assertEquals(1, eventCount);
    }

    @Test
    void rejectsMalformedGrouperOutputBeforeWritingToPostgres() {
        assertThrows(IllegalArgumentException.class, () -> transactions.execute(status ->
                service.recordResult(TENANT, USER, ENCOUNTER, null,
                        new MsDrgAssignmentService.GrouperResult(
                                "CMS MS-DRG Grouper", "44.0", "47X", "Invalid",
                                null, null, null, null, null, null, null, "M16.11",
                                List.of(), List.of(), Map.of(), Map.of(), "PROPOSED",
                                "CMS:MS-DRG:V44.0", null))));
    }
}
