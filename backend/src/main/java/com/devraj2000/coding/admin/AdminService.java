package com.devraj2000.coding.admin;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class AdminService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;

    public AdminService(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
    }

    public record UserRow(UUID id, String displayName, String email, String status,
                          String role, String organisation) {}
    public record OrganisationRow(UUID id, String name, String status) {}
    public record FacilityRow(UUID id, String name, String organisation) {}
    public record AuditRow(String actor, String action, String targetType,
                           String targetId, String details, String createdAt) {}

    public List<UserRow> users() {
        return jdbc.query("""
            SELECT u.id, u.display_name, u.email, u.status,
                   COALESCE(string_agg(DISTINCT r.role_code, ', '), 'NO_ROLE') AS role,
                   COALESCE(t.name, 'Platform') AS organisation
              FROM app_user u
              LEFT JOIN app_user_role ur ON ur.user_id = u.id
              LEFT JOIN app_role r ON r.id = ur.role_id
              LEFT JOIN tenant t ON t.id = u.tenant_id
             GROUP BY u.id, u.display_name, u.email, u.status, t.name
             ORDER BY lower(u.email)
            """, (rs, n) -> new UserRow(rs.getObject("id", UUID.class),
                rs.getString("display_name"), rs.getString("email"), rs.getString("status"),
                rs.getString("role"), rs.getString("organisation")));
    }

    public List<OrganisationRow> organisations() {
        return jdbc.query("SELECT id, name, status FROM tenant ORDER BY lower(name)",
            (rs, n) -> new OrganisationRow(rs.getObject("id", UUID.class),
                rs.getString("name"), rs.getString("status")));
    }

    public List<FacilityRow> facilities() {
        return jdbc.query("""
            SELECT f.id, f.name, t.name AS organisation
              FROM facility f JOIN tenant t ON t.id = f.tenant_id
             ORDER BY lower(t.name), lower(f.name)
            """, (rs, n) -> new FacilityRow(rs.getObject("id", UUID.class),
                rs.getString("name"), rs.getString("organisation")));
    }

    public List<AuditRow> auditLogs() {
        return jdbc.query("""
            SELECT actor_email, action, target_type, target_id, details,
                   to_char(created_at AT TIME ZONE 'UTC', 'YYYY-MM-DD HH24:MI:SS') || ' UTC' AS created
              FROM audit_log ORDER BY created_at DESC LIMIT 250
            """, (rs, n) -> new AuditRow(rs.getString("actor_email"), rs.getString("action"),
                rs.getString("target_type"), rs.getString("target_id"),
                rs.getString("details"), rs.getString("created")));
    }

    public Map<String, Long> dashboardCounts() {
        return Map.of(
            "users", count("SELECT count(*) FROM app_user"),
            "activeUsers", count("SELECT count(*) FROM app_user WHERE status = 'ACTIVE'"),
            "organisations", count("SELECT count(*) FROM tenant"),
            "facilities", count("SELECT count(*) FROM facility"),
            "auditEvents", count("SELECT count(*) FROM audit_log")
        );
    }

    private long count(String sql) {
        Long value = jdbc.queryForObject(sql, Long.class);
        return value == null ? 0L : value;
    }

    @Transactional
    public void createUser(String displayName, String email, String rawPassword,
                           String roleCode, UUID tenantId) {
        String normalizedEmail = requireText(email, "Email").toLowerCase();
        String normalizedName = requireText(displayName, "Display name");
        String role = requireText(roleCode, "Role");
        if (rawPassword == null || rawPassword.length() < 14) {
            throw new IllegalArgumentException("Password must contain at least 14 characters.");
        }
        if ("SUPER_ADMIN".equals(role) && tenantId != null) {
            throw new IllegalArgumentException("Super Admin is a platform-level role and cannot be assigned to an organisation.");
        }
        if (!"SUPER_ADMIN".equals(role) && tenantId == null) {
            throw new IllegalArgumentException("Select an organisation for this user.");
        }
        Integer roleExists = jdbc.queryForObject(
            "SELECT count(*) FROM app_role WHERE role_code = ?", Integer.class, role);
        if (roleExists == null || roleExists == 0) throw new IllegalArgumentException("Unknown role.");
        UUID userId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO app_user
              (id, tenant_id, external_subject, email, status, display_name, password_hash)
            VALUES (?, ?, ?, ?, 'ACTIVE', ?, ?)
            """, userId, tenantId, "local:" + normalizedEmail, normalizedEmail,
            normalizedName, passwordEncoder.encode(rawPassword));
        jdbc.update("""
            INSERT INTO app_user_role (user_id, role_id)
            SELECT ?, id FROM app_role WHERE role_code = ?
            """, userId, role);
        audit("USER_CREATED", "APP_USER", userId.toString(), "role=" + role);
    }

    @Transactional
    public void setUserStatus(UUID userId, String newStatus) {
        if (!List.of("ACTIVE", "DISABLED").contains(newStatus)) {
            throw new IllegalArgumentException("Unsupported user status.");
        }
        Integer isSuperAdmin = jdbc.queryForObject("""
            SELECT count(*) FROM app_user_role ur
              JOIN app_role r ON r.id = ur.role_id
             WHERE ur.user_id = ? AND r.role_code = 'SUPER_ADMIN'
            """, Integer.class, userId);
        if (Integer.valueOf(1).equals(isSuperAdmin) && "DISABLED".equals(newStatus)) {
            Integer activeAdmins = jdbc.queryForObject("""
                SELECT count(DISTINCT u.id) FROM app_user u
                  JOIN app_user_role ur ON ur.user_id = u.id
                  JOIN app_role r ON r.id = ur.role_id
                 WHERE r.role_code = 'SUPER_ADMIN' AND u.status = 'ACTIVE'
                """, Integer.class);
            if (activeAdmins != null && activeAdmins <= 1) {
                throw new IllegalStateException("The last active Super Admin cannot be disabled.");
            }
        }
        jdbc.update("UPDATE app_user SET status = ? WHERE id = ?", newStatus, userId);
        audit("USER_STATUS_CHANGED", "APP_USER", userId.toString(), "status=" + newStatus);
    }

    @Transactional
    public UUID createOrganisation(String name) {
        String cleanName = requireText(name, "Organisation name");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO tenant (id, name, status) VALUES (?, ?, 'ACTIVE')", id, cleanName);
        audit("ORGANISATION_CREATED", "TENANT", id.toString(), "name=" + cleanName);
        return id;
    }

    @Transactional
    public void createFacility(UUID tenantId, String name) {
        if (tenantId == null) throw new IllegalArgumentException("Select an organisation.");
        String cleanName = requireText(name, "Facility name");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO facility (id, tenant_id, name, status) VALUES (?, ?, ?, 'ACTIVE')",
            id, tenantId, cleanName);
        audit("FACILITY_CREATED", "FACILITY", id.toString(), "name=" + cleanName);
    }

    private void audit(String action, String targetType, String targetId, String details) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String actor = auth == null ? "system" : auth.getName();
        jdbc.update("""
            INSERT INTO audit_log (id, actor_email, action, target_type, target_id, details)
            VALUES (?, ?, ?, ?, ?, ?)
            """, UUID.randomUUID(), actor, action, targetType, targetId, details);
    }

    private String requireText(String value, String field) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(field + " is required.");
        return value.trim();
    }
}
