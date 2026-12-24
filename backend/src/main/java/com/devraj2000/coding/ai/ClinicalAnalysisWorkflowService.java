package com.devraj2000.coding.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Persists analysis output and appends every human action as a separate audit event. */
@Service
public class ClinicalAnalysisWorkflowService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final ClinicalCodingAnalysisService analysisService;
    private final com.devraj2000.coding.coding.validation.EncounterCodingValidationService encounterValidation;
    private final TransactionTemplate transactionTemplate;

    public ClinicalAnalysisWorkflowService(JdbcTemplate jdbc, ObjectMapper mapper,
                                           ClinicalCodingAnalysisService analysisService,
                                           com.devraj2000.coding.coding.validation.EncounterCodingValidationService encounterValidation,
                                           PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.analysisService = analysisService;
        this.encounterValidation = encounterValidation;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public WorkflowResult analyseAndPersist(UUID documentId, String question,
                                            String releaseContext, LocalDate serviceDate) {
        ClinicalCodingAnalysisService.AnalysisResult analysis =
                analysisService.analyse(documentId, question, releaseContext, serviceDate);
        return transactionTemplate.execute(status -> {
        Actor actor = establishActor();
        DocumentScope scope = jdbc.query("""
            SELECT d.encounter_id
              FROM coding_document d
              JOIN user_facility uf ON uf.facility_id = d.facility_id AND uf.user_id = ?
              JOIN facility f ON f.id = d.facility_id AND f.status = 'ACTIVE'
             WHERE d.id = ? AND d.tenant_id = ?
               AND d.status = 'AVAILABLE' AND d.extraction_status = 'COMPLETED'
            """, rs -> rs.next() ? new DocumentScope(rs.getObject(1, UUID.class)) : null,
                actor.userId(), documentId, actor.tenantId());
        if (scope == null || scope.encounterId() == null) {
            throw new SecurityException("Document access denied for analysis persistence.");
        }

        UUID runId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO clinical_analysis_run (
              id, tenant_id, document_id, encounter_id, requested_by,
              model_version, provider_response_id, prompt_version, schema_version,
              service_date, release_context, coder_question, temperature,
              estimated_input_tokens, actual_input_tokens, actual_output_tokens,
              summary, facts, clarification_questions, limitations, status
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb,
                      ?::jsonb, ?::jsonb, 'AWAITING_CODER_REVIEW')
            """, runId, actor.tenantId(), documentId, scope.encounterId(), actor.userId(),
                safe(analysis.model(), 120), safe(analysis.responseId(), 160),
                ClinicalAnalysisPromptVersion.PROMPT_VERSION,
                ClinicalAnalysisPromptVersion.SCHEMA_VERSION,
                serviceDate, safe(releaseContext, 500), safe(question, 2_000),
                analysis.temperature(), analysis.estimatedInputTokens(),
                analysis.inputTokens(), analysis.outputTokens(), analysis.summary(),
                json(analysis.facts()), json(analysis.clarificationQuestions()), json(analysis.limitations()));

        List<UUID> candidateIds = new ArrayList<>();
        for (ClinicalCodingAnalysisService.CodeCandidate candidate : analysis.candidates()) {
            UUID candidateId = UUID.randomUUID();
            jdbc.update("""
                INSERT INTO clinical_analysis_candidate (
                  id, tenant_id, analysis_run_id, code_system, code, display,
                  rationale, code_set_release, evidence, trucode_status, trucode_description
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)
                """, candidateId, actor.tenantId(), runId, safe(candidate.codeSystem(), 30),
                    safe(candidate.code(), 40), safe(candidate.display(), 2_000),
                    safe(candidate.rationale(), 2_000), safe(candidate.codeSetRelease(), 120),
                    json(candidate.evidence()), safe(candidate.truCodeStatus(), 40),
                    safe(candidate.truCodeDescription(), 500));
            candidateIds.add(candidateId);
        }

        if (candidateIds.isEmpty()) {
            jdbc.update("UPDATE clinical_analysis_run SET status = 'AWAITING_REVIEWER' WHERE id = ? AND tenant_id = ?",
                    runId, actor.tenantId());
        }
        appendEvent(actor, runId, null, "ANALYSIS_CREATED", null, null,
                "Analysis persisted; human coding review is required.");
        return new WorkflowResult(runId, analysis, List.copyOf(candidateIds));
        });
    }

    @Transactional
    public void recordCandidateDecision(UUID candidateId, Decision decision,
                                        String revisedCode, String reason) {
        if (candidateId == null || decision == null) throw new IllegalArgumentException("Candidate and decision are required.");
        Actor actor = establishActor();
        requireCodingRole(actor.authentication());
        CandidateScope candidate = jdbc.query("""
            SELECT c.analysis_run_id, c.code, r.status
              FROM clinical_analysis_candidate c
              JOIN clinical_analysis_run r
                ON r.id = c.analysis_run_id AND r.tenant_id = c.tenant_id
              JOIN coding_document d ON d.id = r.document_id AND d.tenant_id = r.tenant_id
              JOIN user_facility uf ON uf.facility_id = d.facility_id AND uf.user_id = ?
              JOIN facility f ON f.id = d.facility_id AND f.status = 'ACTIVE'
             WHERE c.id = ? AND c.tenant_id = ?
            """, rs -> rs.next() ? new CandidateScope(
                    rs.getObject("analysis_run_id", UUID.class), rs.getString("code"), rs.getString("status")) : null,
                actor.userId(), candidateId, actor.tenantId());
        if (candidate == null) throw new SecurityException("Candidate access denied.");
        if ("APPROVED".equals(candidate.runStatus()) || "REJECTED".equals(candidate.runStatus())) {
            throw new IllegalStateException("A reviewed analysis is closed to further coder decisions.");
        }

        String newCode = safe(revisedCode, 40);
        if (decision == Decision.EDITED && newCode.isBlank()) {
            throw new IllegalArgumentException("A revised code is required for an edit.");
        }
        String eventType = switch (decision) {
            case ACCEPTED -> "CANDIDATE_ACCEPTED";
            case REJECTED -> "CANDIDATE_REJECTED";
            case EDITED -> "CANDIDATE_EDITED";
            case CLARIFICATION_REQUESTED -> "CLARIFICATION_REQUESTED";
        };
        appendEvent(actor, candidate.runId(), candidateId, eventType,
                candidate.code(), decision == Decision.EDITED ? newCode : null, safe(reason, 2_000));
        refreshRunReviewState(actor.tenantId(), candidate.runId());
        if (decision == Decision.ACCEPTED || decision == Decision.EDITED) {
            encounterValidation.validateAcceptedCodes(actor.tenantId(), actor.userId(), candidate.runId());
        }
    }

    @Transactional
    public void reviewRun(UUID runId, boolean approved, String reason) {
        if (runId == null) throw new IllegalArgumentException("Analysis run is required.");
        Actor actor = establishActor();
        requireReviewerRole(actor.authentication());
        RunScope run = jdbc.query("""
            SELECT r.requested_by, r.status
              FROM clinical_analysis_run r
              JOIN coding_document d ON d.id = r.document_id AND d.tenant_id = r.tenant_id
              JOIN user_facility uf ON uf.facility_id = d.facility_id AND uf.user_id = ?
              JOIN facility f ON f.id = d.facility_id AND f.status = 'ACTIVE'
             WHERE r.id = ? AND r.tenant_id = ?
            """, rs -> rs.next() ? new RunScope(rs.getObject(1, UUID.class), rs.getString(2)) : null,
                actor.userId(), runId, actor.tenantId());
        if (run == null) throw new SecurityException("Reviewer access denied.");
        if (!"AWAITING_REVIEWER".equals(run.status())) {
            throw new IllegalStateException("The analysis is not ready for reviewer approval.");
        }
        if (run.requestedBy().equals(actor.userId())) {
            throw new SecurityException("A different reviewer must approve this analysis.");
        }
        if (approved) {
            Integer incomplete = jdbc.queryForObject("""
                SELECT count(*) FROM clinical_analysis_candidate c
                 WHERE c.tenant_id = ? AND c.analysis_run_id = ?
                   AND NOT EXISTS (
                     SELECT 1 FROM clinical_analysis_event e
                      WHERE e.tenant_id = c.tenant_id AND e.candidate_id = c.id
                        AND e.event_type IN ('CANDIDATE_ACCEPTED','CANDIDATE_REJECTED','CANDIDATE_EDITED')
                        AND e.created_at = (
                          SELECT max(latest.created_at) FROM clinical_analysis_event latest
                           WHERE latest.tenant_id = c.tenant_id AND latest.candidate_id = c.id
                        )
                   )
                """, Integer.class, actor.tenantId(), runId);
            if (incomplete != null && incomplete > 0) {
                throw new IllegalStateException("Every candidate needs a final coder decision before reviewer approval.");
            }
        }
        appendEvent(actor, runId, null, approved ? "REVIEW_APPROVED" : "REVIEW_REJECTED",
                null, null, safe(reason, 2_000));
        jdbc.update("UPDATE clinical_analysis_run SET status = ? WHERE id = ? AND tenant_id = ?",
                approved ? "APPROVED" : "REJECTED", runId, actor.tenantId());
    }

    public boolean canReview() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && hasAnyRole(auth, "ROLE_REVIEWER");
    }

    private void refreshRunReviewState(UUID tenantId, UUID runId) {
        Integer pending = jdbc.queryForObject("""
            SELECT count(*) FROM clinical_analysis_candidate c
             WHERE c.tenant_id = ? AND c.analysis_run_id = ?
               AND NOT EXISTS (
                 SELECT 1 FROM clinical_analysis_event e
                  WHERE e.tenant_id = c.tenant_id AND e.candidate_id = c.id
                    AND e.event_type IN ('CANDIDATE_ACCEPTED','CANDIDATE_REJECTED','CANDIDATE_EDITED')
                    AND e.created_at = (
                      SELECT max(latest.created_at) FROM clinical_analysis_event latest
                       WHERE latest.tenant_id = c.tenant_id AND latest.candidate_id = c.id
                    )
               )
            """, Integer.class, tenantId, runId);
        if (pending != null && pending == 0) {
            jdbc.update("""
                UPDATE clinical_analysis_run SET status = 'AWAITING_REVIEWER'
                 WHERE id = ? AND tenant_id = ? AND status = 'AWAITING_CODER_REVIEW'
                """, runId, tenantId);
        }
    }

    private void appendEvent(Actor actor, UUID runId, UUID candidateId, String eventType,
                             String previousCode, String revisedCode, String reason) {
        jdbc.update("""
            INSERT INTO clinical_analysis_event
              (id, tenant_id, analysis_run_id, candidate_id, actor_user_id,
               event_type, previous_code, revised_code, reason)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, UUID.randomUUID(), actor.tenantId(), runId, candidateId, actor.userId(),
                eventType, previousCode, revisedCode, reason);
    }

    private Actor establishActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) throw new SecurityException("Authentication required.");
        Actor actor = jdbc.query("""
            SELECT id, tenant_id FROM app_user
             WHERE lower(email) = lower(?) AND status = 'ACTIVE' AND tenant_id IS NOT NULL
            """, rs -> rs.next() ? new Actor(rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class), auth) : null, auth.getName());
        if (actor == null) throw new SecurityException("Tenant-scoped user access required.");
        jdbc.queryForObject("SELECT set_config('app.tenant_id', ?, true)", String.class, actor.tenantId().toString());
        jdbc.queryForObject("SELECT set_config('app.user_id', ?, true)", String.class, actor.userId().toString());
        return actor;
    }

    private static void requireCodingRole(Authentication auth) {
        if (!hasAnyRole(auth, "ROLE_CODER", "ROLE_REVIEWER")) {
            throw new SecurityException("Coding permission required.");
        }
    }

    private static void requireReviewerRole(Authentication auth) {
        if (!hasAnyRole(auth, "ROLE_REVIEWER", "ROLE_SUPER_ADMIN")) {
            throw new SecurityException("Reviewer permission required.");
        }
    }

    private static boolean hasAnyRole(Authentication auth, String... roles) {
        return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .anyMatch(authority -> java.util.Arrays.asList(roles).contains(authority));
    }

    private String json(Object value) {
        try { return mapper.writeValueAsString(value); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Unable to persist analysis output.", ex); }
    }

    private static String safe(String value, int max) {
        if (value == null) return "";
        String clean = value.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ").trim();
        return clean.length() > max ? clean.substring(0, max) : clean;
    }

    public enum Decision { ACCEPTED, REJECTED, EDITED, CLARIFICATION_REQUESTED }
    public record WorkflowResult(UUID runId, ClinicalCodingAnalysisService.AnalysisResult analysis,
                                 List<UUID> candidateIds) {}
    private record Actor(UUID userId, UUID tenantId, Authentication authentication) {}
    private record DocumentScope(UUID encounterId) {}
    private record CandidateScope(UUID runId, String code, String runStatus) {}
    private record RunScope(UUID requestedBy, String status) {}
}
