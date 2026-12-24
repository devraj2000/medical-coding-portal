package com.devraj2000.coding.coding.drg;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Typed result returned by a licensed MS-DRG grouper. */
public record MsDrgGroupingResult(
        boolean successful,
        String drgCode,
        String drgDescription,
        String mdcCode,
        String mdcDescription,
        Integer severityOfIllness,
        Integer riskOfMortality,
        BigDecimal relativeWeight,
        BigDecimal geometricMeanLengthOfStay,
        BigDecimal arithmeticMeanLengthOfStay,
        String grouperName,
        String grouperVersion,
        String fiscalYear,
        List<String> warnings,
        Map<String, Object> rawInput,
        Map<String, Object> rawOutput,
        String sourceReference) {

    public MsDrgGroupingResult {
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        rawInput = rawInput == null ? Map.of() : Map.copyOf(rawInput);
        rawOutput = rawOutput == null ? Map.of() : Map.copyOf(rawOutput);
        if (successful && (drgCode == null || !drgCode.matches("[0-9]{3}"))) {
            throw new IllegalArgumentException("A successful MS-DRG result must contain a three-digit DRG code.");
        }
        if (successful && (grouperName == null || grouperName.isBlank()
                || grouperVersion == null || grouperVersion.isBlank())) {
            throw new IllegalArgumentException("A successful MS-DRG result must include grouper provenance.");
        }
    }
}
