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
class TenantRelationshipHardeningPostgresTest {
    private static final String RUNTIME_PASSWORD = "tenant-hardening-test";
    private static final UUID TENANT_A = UUID.fromString("81000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_B = UUID.fromString("81000000-0000-4000-8000-000000000002");
    private static final UUID USER_A = UUID.fromString("82000000-0000-4000-8000-000000000001");
    private static final UUID USER_B = UUID.fromString("82000000-0000-4000-8000-000000000002");
    private static final UUID FACILITY_A = UUID.fromString("83000000-0000-4000-8000-000000000001");
    private static final UUID FACILITY_B = UUID.fromString("83000000-0000-4000-8000-000000000002");

    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("pgvector/pgvector:pg16")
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
        try (PreparedStatement user = admin.prepareStatement("""
                INSERT INTO app_user (id, tenant_id, external_subject, email, status)
                VALUES (?, ?, ?, ?, 'ACTIVE')
                """)) {
            user.setObject(1, USER_A); user.setObject(2, TENANT_A);
            user.setString(3, "subject-a"); user.setString(4, "a@example.test"); user.executeUpdate();
            user.setObject(1, USER_B); user.setObject(2, TENANT_B);
            user.setString(3, "subject-b"); user.setString(4, "b@example.test"); user.executeUpdate();
        }
        try (PreparedStatement facility = admin.prepareStatement("""
                INSERT INTO facility (id, tenant_id, name, status) VALUES (?, ?, ?, 'ACTIVE')
                """)) {
            facility.setObject(1, FACILITY_A); facility.setObject(2, TENANT_A);
            facility.setString(3, "Facility A"); facility.executeUpdate();
            facility.setObject(1, FACILITY_B); facility.setObject(2, TENANT_B);
            facility.setString(3, "Facility B"); facility.executeUpdate();
        }
        try (PreparedStatement assignment = admin.prepareStatement("""
                INSERT INTO user_facility (user_id, facility_id, tenant_id) VALUES (?, ?, ?)
                """)) {
            assignment.setObject(1, USER_A); assignment.setObject(2, FACILITY_A);
            assignment.setObject(3, TENANT_A); assignment.executeUpdate();
            assignment.setObject(1, USER_B); assignment.setObject(2, FACILITY_B);
            assignment.setObject(3, TENANT_B); assignment.executeUpdate();
        }
    }

    private Connection runtimeConnection() throws SQLException {
        return DriverManager.getConnection(postgres.getJdbcUrl(), "coding_runtime", RUNTIME_PASSWORD);
    }

    private static void setTenant(Connection connection, UUID tenantId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT set_config('app.tenant_id', ?, true)")) {
            statement.setString(1, tenantId.toString());
            statement.execute();
        }
    }

    @Test
    void facilityAssignmentsAreFilteredByTransactionLocalTenant() throws Exception {
        try (Connection runtime = runtimeConnection()) {
            runtime.setAutoCommit(false);
            setTenant(runtime, TENANT_A);
            try (Statement statement = runtime.createStatement();
                 ResultSet rows = statement.executeQuery("SELECT count(*) FROM user_facility")) {
                assertTrue(rows.next());
                assertEquals(1, rows.getInt(1));
            }
            runtime.commit();

            // The transaction-local tenant value is cleared before this pooled connection is reused.
            try (Statement statement = runtime.createStatement();
                 ResultSet rows = statement.executeQuery("SELECT count(*) FROM user_facility")) {
                assertTrue(rows.next());
                assertEquals(0, rows.getInt(1));
            }
        }
    }

    @Test
    void assignmentCannotJoinAUserToAnotherTenantsFacility() throws Exception {
        try (Connection runtime = runtimeConnection()) {
            runtime.setAutoCommit(false);
            setTenant(runtime, TENANT_A);
            try (PreparedStatement insert = runtime.prepareStatement("""
                    INSERT INTO user_facility (user_id, facility_id, tenant_id)
                    VALUES (?, ?, ?)
                    """)) {
                insert.setObject(1, USER_A);
                insert.setObject(2, FACILITY_B);
                insert.setObject(3, TENANT_A);
                SQLException denied = assertThrows(SQLException.class, insert::executeUpdate);
                assertEquals("23503", denied.getSQLState());
            } finally {
                runtime.rollback();
            }
        }
    }
}
