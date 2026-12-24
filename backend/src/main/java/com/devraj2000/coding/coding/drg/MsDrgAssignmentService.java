package com.devraj2000.coding.coding.drg;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Persists versioned MS-DRG grouper results. This is intentionally provider-neutral:
 * a licensed TruCode grouper adapter can call recordResult once its documented
 * request/response contract is supplied and configured.
 */
@Service
public class MsDrgAssignmentService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public MsDrgAssignmentService(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Transactional
    public UUID recordResult(UUID tenantId, UUID userId, UUID encounterId, UUID analysisRunId,
            GrouperResult result) {
        if (tenantId == null || userId == null || encounterId == null || result == null)
            throw new IllegalArgumentException("Tenant, user, encounter and grouper result are required.");
        String drg = required(result.drgCode(), "MS-DRG code");
        if (!drg.matches("[0-9]{3}")) throw new IllegalArgumentException("MS-DRG code must contain exactly three digits.");
        String grouper = required(result.grouperName(), "Grouper name");
        String version = required(result.grouperVersion(), "Grouper version");
        String source = required(result.sourceReference(), "Grouper source reference");
        if (result.status() == null || !List.of("PROPOSED", "FINAL", "REJECTED").contains(result.status()))
            throw new IllegalArgumentException("Unsupported MS-DRG assignment status.");

        jdbc.queryForObject("SELECT set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
        jdbc.queryForObject("SELECT set_config('app.user_id', ?, true)", String.class, userId.toString());
        Integer actorExists = jdbc.queryForObject(
                "SELECT count(*) FROM app_user WHERE id=? AND tenant_id=? AND status='ACTIVE'",
                Integer.class, userId, tenantId);
        if (actorExists == null || actorExists != 1)
            throw new SecurityException("MS-DRG actor is outside the requested tenant or inactive.");
        Integer encounterExists = jdbc.queryForObject(
                "SELECT count(*) FROM encounter WHERE tenant_id=? AND id=?", Integer.class, tenantId, encounterId);
        if (encounterExists == null || encounterExists != 1)
            throw new SecurityException("Encounter is outside the requested tenant.");

        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO ms_drg_assignment (
              id,tenant_id,encounter_id,analysis_run_id,grouper_name,grouper_version,drg_code,
              drg_description,mdc_code,mdc_description,severity_of_illness,risk_of_mortality,
              relative_weight,geometric_mean_los,arithmetic_mean_los,principal_diagnosis,
              secondary_diagnoses,procedure_codes,grouper_input,grouper_output,status,
              source_reference,created_by
            ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?::jsonb,?::jsonb,?::jsonb,?,?,?)
            """, id, tenantId, encounterId, analysisRunId, grouper, version, drg,
                clean(result.drgDescription(), 500), clean(result.mdcCode(), 2),
                clean(result.mdcDescription(), 300), result.severityOfIllness(), result.riskOfMortality(),
                result.relativeWeight(), result.geometricMeanLos(), result.arithmeticMeanLos(),
                clean(result.principalDiagnosis(), 16), json(result.secondaryDiagnoses()),
                json(result.procedureCodes()), json(result.input()), json(result.output()),
                result.status(), source, userId);
        jdbc.update("""
            INSERT INTO ms_drg_assignment_event(tenant_id,assignment_id,actor_user_id,event_type,reason)
            VALUES (?,?,?,?,?)
            """, tenantId, id, userId,
                "FINAL".equals(result.status()) ? "FINALISED" : "REJECTED".equals(result.status()) ? "REJECTED" : "ASSIGNED",
                clean(result.auditReason(), 2000));
        return id;
    }

    public List<AssignmentSummary> history(UUID tenantId, UUID encounterId) {
        jdbc.queryForObject("SELECT set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
        return jdbc.query("""
            SELECT id,drg_code,drg_description,grouper_name,grouper_version,status,created_at
              FROM ms_drg_assignment
             WHERE tenant_id=? AND encounter_id=? ORDER BY created_at DESC
            """, (rs, row) -> new AssignmentSummary(rs.getObject("id", UUID.class),
                rs.getString("drg_code"), rs.getString("drg_description"), rs.getString("grouper_name"),
                rs.getString("grouper_version"), rs.getString("status"), rs.getTimestamp("created_at").toInstant()),
            tenantId, encounterId);
    }

    private String json(Object value) {
        try { return mapper.writeValueAsString(value == null ? List.of() : value); }
        catch (JsonProcessingException ex) { throw new IllegalArgumentException("Invalid MS-DRG grouper payload.", ex); }
    }
    private static String required(String value, String field) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(field + " is required.");
        return value.trim();
    }
    private static String clean(String value, int max) {
        if (value == null) return null;
        String clean = value.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ").trim();
        return clean.length() > max ? clean.substring(0, max) : clean;
    }

    public record GrouperResult(String grouperName, String grouperVersion, String drgCode,
            String drgDescription, String mdcCode, String mdcDescription,
            Integer severityOfIllness, Integer riskOfMortality, BigDecimal relativeWeight,
            BigDecimal geometricMeanLos, BigDecimal arithmeticMeanLos, String principalDiagnosis,
            List<String> secondaryDiagnoses, List<String> procedureCodes,
            Map<String, Object> input, Map<String, Object> output, String status,
            String sourceReference, String auditReason) {}
    public record AssignmentSummary(UUID id, String drgCode, String drgDescription,
            String grouperName, String grouperVersion, String status, java.time.Instant createdAt) {}
}
