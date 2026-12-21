package com.devraj2000.coding.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class AppUserDetailsService implements UserDetailsService {
    private final JdbcTemplate jdbc;

    public AppUserDetailsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        String email = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT u.password_hash, u.status, r.role_code
              FROM app_user u
              JOIN app_user_role ur ON ur.user_id = u.id
              JOIN app_role r ON r.id = ur.role_id
             WHERE lower(u.email) = ?
            """, email);
        if (rows.isEmpty() || rows.get(0).get("password_hash") == null) {
            throw new UsernameNotFoundException("Invalid email or password");
        }
        String passwordHash = rows.get(0).get("password_hash").toString();
        boolean active = "ACTIVE".equalsIgnoreCase(rows.get(0).get("status").toString());
        String[] authorities = rows.stream()
            .map(row -> "ROLE_" + row.get("role_code").toString())
            .distinct().toArray(String[]::new);
        return User.withUsername(email).password(passwordHash)
            .authorities(authorities).disabled(!active).build();
    }
}
