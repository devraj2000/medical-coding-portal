package com.devraj2000.coding.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Component
public class SuperAdminBootstrap implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(SuperAdminBootstrap.class);
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.bootstrap.super-admin.email:}")
    private String email;
    @Value("${app.bootstrap.super-admin.password:}")
    private String password;

    public SuperAdminBootstrap(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            log.warn("Super Admin bootstrap skipped: configure APP_BOOTSTRAP_SUPER_ADMIN_EMAIL and APP_BOOTSTRAP_SUPER_ADMIN_PASSWORD securely.");
            return;
        }
        String normalizedEmail = email.trim().toLowerCase();
        Integer existing = jdbc.queryForObject(
            "SELECT count(*) FROM app_user WHERE lower(email) = ?", Integer.class, normalizedEmail);
        if (existing != null && existing > 0) {
            log.info("Configured Super Admin account already exists; no bootstrap changes made.");
            return;
        }
        if (password.length() < 14) {
            throw new IllegalStateException("Bootstrap Super Admin password must contain at least 14 characters.");
        }
        UUID userId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO app_user
              (id, tenant_id, external_subject, email, status, display_name, password_hash)
            VALUES (?, NULL, ?, ?, 'ACTIVE', ?, ?)
            """, userId, "local:" + normalizedEmail, normalizedEmail,
            "Platform Super Admin", passwordEncoder.encode(password));
        jdbc.update("""
            INSERT INTO app_user_role (user_id, role_id)
            SELECT ?, id FROM app_role WHERE role_code = 'SUPER_ADMIN'
            """, userId);
        log.info("Initial Super Admin account provisioned from deployment configuration.");
    }
}
