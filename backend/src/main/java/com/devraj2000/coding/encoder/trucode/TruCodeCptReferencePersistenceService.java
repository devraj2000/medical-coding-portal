package com.devraj2000.coding.encoder.trucode;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Persists the minimum CPT reference returned by the documented TruCode
 * description endpoint. Persistence is deliberately opt-in and requires an
 * approved AMA-authorised release covering the service date.
 */
@Service
public class TruCodeCptReferencePersistenceService {
    private final TruCodeCodeService truCode;
    private final JdbcTemplate jdbc;
    private final boolean persistenceEnabled;

    public TruCodeCptReferencePersistenceService(TruCodeCodeService truCode, JdbcTemplate jdbc,
            @Value("${trucode.persistence.cpt-enabled:false}") boolean persistenceEnabled) {
        this.truCode = truCode;
        this.jdbc = jdbc;
        this.persistenceEnabled = persistenceEnabled;
    }

    @Transactional
    public Optional<CachedCptReference> lookupAndCache(String rawCode, LocalDate serviceDate) {
        if (rawCode == null || rawCode.isBlank()) throw new IllegalArgumentException("CPT code is required.");
        if (serviceDate == null) throw new IllegalArgumentException("Service date is required for CPT release resolution.");
        String code = rawCode.trim().toUpperCase(Locale.ROOT);
        Map<String, Object> response = truCode.getDescription(code, "CPT4", serviceDate);
        return cacheResponse(code, serviceDate, response);
    }

    @Transactional
    public Optional<CachedCptReference> cacheResponse(String rawCode, LocalDate serviceDate,
                                                       Map<String, Object> response) {
        if (rawCode == null || rawCode.isBlank() || serviceDate == null)
            throw new IllegalArgumentException("CPT code and service date are required.");
        String code = rawCode.trim().toUpperCase(Locale.ROOT);
        String returnedCode = value(response, "value");
        if (!code.equalsIgnoreCase(returnedCode)) {
            throw new IllegalStateException("TruCode returned a different CPT code; reference was not cached.");
        }
        String description = value(response, "short_description");
        if (description.isBlank()) description = value(response, "medium_description");
        if (description.isBlank()) description = value(response, "long_description");
        if (description.isBlank()) return Optional.empty();
        description = description.length() > 500 ? description.substring(0, 500) : description;

        if (!persistenceEnabled) {
            return Optional.of(new CachedCptReference(code, description, null, false));
        }

        UUID releaseId = jdbc.query("""
            SELECT id FROM coding_code_set_release
             WHERE code_system='CPT' AND approved=TRUE
               AND effective_from <= ? AND (effective_through IS NULL OR effective_through >= ?)
               AND licence_class IN ('LICENSED','CUSTOMER_LICENSED')
               AND upper(source_authority) LIKE '%AMA%'
             ORDER BY effective_from DESC LIMIT 1
            """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, serviceDate, serviceDate);
        if (releaseId == null) {
            throw new IllegalStateException("No approved AMA-authorised CPT release covers the service date; CPT persistence is blocked.");
        }

        jdbc.update("""
            INSERT INTO trucode_cpt_reference
              (release_id,code,short_description,source_system,source_endpoint,service_date,source_retrieved_at)
            VALUES (?,?,?,'TRUCODE','/Code/GetDescription',?,now())
            ON CONFLICT (release_id,code) DO UPDATE SET
              short_description=EXCLUDED.short_description,
              source_system=EXCLUDED.source_system,
              source_endpoint=EXCLUDED.source_endpoint,
              service_date=EXCLUDED.service_date,
              source_retrieved_at=now()
            """, releaseId, code, description, serviceDate);
        return Optional.of(new CachedCptReference(code, description, releaseId, true));
    }

    public boolean isPersistenceEnabled() { return persistenceEnabled; }

    private static String value(Map<String, Object> response, String key) {
        Object value = response == null ? null : response.get(key);
        return value == null ? "" : value.toString().trim();
    }

    public record CachedCptReference(String code, String description, UUID releaseId, boolean persisted) {}
}
