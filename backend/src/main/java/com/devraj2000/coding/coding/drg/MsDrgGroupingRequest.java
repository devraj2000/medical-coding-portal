package com.devraj2000.coding.coding.drg;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * CMS-style inpatient grouping input. Diagnosis POA indicators are paired
 * with their diagnosis codes to prevent positional mismatches.
 */
public record MsDrgGroupingRequest(
        UUID encounterId,
        LocalDate dischargeDate,
        String principalDiagnosis,
        String principalDiagnosisPoa,
        String admittingDiagnosis,
        List<Diagnosis> secondaryDiagnoses,
        List<String> icd10PcsProcedures,
        Integer age,
        String sex,
        String dischargeStatus,
        String hospitalProviderNumber) {

    public MsDrgGroupingRequest {
        secondaryDiagnoses = secondaryDiagnoses == null ? List.of() : List.copyOf(secondaryDiagnoses);
        icd10PcsProcedures = icd10PcsProcedures == null ? List.of() : List.copyOf(icd10PcsProcedures);
    }

    public record Diagnosis(String code, String presentOnAdmission) { }
}
