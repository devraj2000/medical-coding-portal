package com.devraj2000.coding.coding.validation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/** Runs release-aware validation on the codes explicitly accepted/edited by a coder. */
@Service
public class EncounterCodingValidationService {
    private final JdbcTemplate jdbc;
    private final CodingValidationService validator;

    public EncounterCodingValidationService(JdbcTemplate jdbc, CodingValidationService validator) {
        this.jdbc = jdbc;
        this.validator = validator;
    }

    @Transactional
    public List<UUID> validateAcceptedCodes(UUID tenantId, UUID userId, UUID analysisRunId) {
        Encounter encounter = jdbc.query("""
            SELECT r.encounter_id,e.service_date,e.encounter_type
              FROM clinical_analysis_run r
              JOIN encounter e ON e.id=r.encounter_id AND e.tenant_id=r.tenant_id
             WHERE r.id=? AND r.tenant_id=?
            """, rs -> rs.next() ? new Encounter(rs.getObject(1,UUID.class),
                rs.getDate(2)==null?null:rs.getDate(2).toLocalDate(),rs.getString(3)) : null,
                analysisRunId,tenantId);
        if (encounter == null) throw new SecurityException("Encounter validation scope not found.");
        List<AcceptedCode> accepted = jdbc.query("""
            SELECT c.code_system,
                   CASE WHEN latest.event_type='CANDIDATE_EDITED' THEN latest.revised_code ELSE c.code END AS code
              FROM clinical_analysis_candidate c
              JOIN LATERAL (
                SELECT event_type,revised_code FROM clinical_analysis_event
                 WHERE tenant_id=c.tenant_id AND candidate_id=c.id
                 ORDER BY created_at DESC,id DESC LIMIT 1
              ) latest ON latest.event_type IN ('CANDIDATE_ACCEPTED','CANDIDATE_EDITED')
             WHERE c.tenant_id=? AND c.analysis_run_id=?
             ORDER BY c.created_at,c.id
            """,(rs,row)->new AcceptedCode(rs.getString(1),rs.getString(2)),tenantId,analysisRunId);
        Map<CodeSystem,List<String>> grouped=new EnumMap<>(CodeSystem.class);
        for(AcceptedCode item:accepted){
            CodeSystem system=system(item.system());
            if(system!=null&&item.code()!=null&&!item.code().isBlank())
                grouped.computeIfAbsent(system,k->new ArrayList<>()).add(item.code());
        }
        List<UUID> ids=new ArrayList<>();
        if(encounter.serviceDate()==null){
            UUID id=saveRun(tenantId,userId,encounter,analysisRunId,null,"NOT_EVALUATED");
            saveFinding(id,"UNKNOWN",null,"SERVICE_DATE_MISSING","NOT_EVALUATED",
                "Encounter has no service date; release-aware validation was not evaluated.",null);
            ids.add(id);
            return List.copyOf(ids);
        }
        for(var entry:grouped.entrySet()){
            CodingValidationService.ValidationResult result=validator.validate(
                new CodingValidationService.ValidationRequest(entry.getKey(),encounter.serviceDate(),
                    encounter.type(),entry.getValue(),entry.getValue()));
            UUID id=saveRun(tenantId,userId,encounter,analysisRunId,encounter.serviceDate(),result.status());
            for(var finding:result.findings())
                saveFinding(id,entry.getKey().name(),finding.affectedCode(),finding.ruleId(),
                    finding.severity(),finding.message(),finding.sourceReference());
            ids.add(id);
        }
        return List.copyOf(ids);
    }

    private UUID saveRun(UUID tenant,UUID user,Encounter encounter,UUID source,LocalDate date,String status){
        UUID id=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO coding_validation_run(id,tenant_id,encounter_id,source_type,source_id,
              service_date,status,created_by)
            VALUES (?,?,?,'CLINICAL_ANALYSIS',?,?,?,?)
            """,id,tenant,encounter.id(),source,date==null?LocalDate.now():date,status,user);
        return id;
    }
    private void saveFinding(UUID run,String system,String code,String type,String severity,String message,String source){
        jdbc.update("""
            INSERT INTO coding_validation_finding(validation_run_id,code_system,code,
              finding_type,severity,message,source_reference) VALUES (?,?,?,?,?,?,?)
            """,run,system,code,type,severity,message,source);
    }
    private static CodeSystem system(String raw){
        if(raw==null)return null;
        return switch(raw.toUpperCase(Locale.ROOT).replace("-","").replace("_","")){
            case "ICD10CM","ICD10CMDX","ICD10CMPR"->CodeSystem.ICD10CM;
            case "ICD10PCS","ICD10PCSPR"->CodeSystem.ICD10PCS;
            case "CPT","CPT4"->CodeSystem.CPT;
            case "HCPCS","HCPCSLEVELII"->CodeSystem.HCPCS;
            default->null;
        };
    }
    private record Encounter(UUID id,LocalDate serviceDate,String type){}
    private record AcceptedCode(String system,String code){}
}
