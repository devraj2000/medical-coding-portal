package com.devraj2000.coding.coding.drg;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MsDrgGroupingContractTest {

    @Test
    void requestDefensivelyCopiesCollectionsAndDefaultsNullCollections() {
        var diagnoses = new java.util.ArrayList<MsDrgGroupingRequest.Diagnosis>();
        diagnoses.add(new MsDrgGroupingRequest.Diagnosis("E11.9", "Y"));
        var procedures = new java.util.ArrayList<>(List.of("0JH60WZ"));
        var request = new MsDrgGroupingRequest(UUID.randomUUID(), LocalDate.parse("2026-10-01"),
                "I21.4", "Y", "R07.9", diagnoses, procedures, 65, "M", "01", "123456");

        diagnoses.clear();
        procedures.clear();

        assertEquals(1, request.secondaryDiagnoses().size());
        assertEquals(1, request.icd10PcsProcedures().size());

        var empty = new MsDrgGroupingRequest(UUID.randomUUID(), LocalDate.now(),
                "I21.4", "Y", null, null, null, null, null, null, null);
        assertTrue(empty.secondaryDiagnoses().isEmpty());
        assertTrue(empty.icd10PcsProcedures().isEmpty());
    }

    @Test
    void successfulResultRequiresValidDrgAndGrouperProvenance() {
        assertThrows(IllegalArgumentException.class, () -> new MsDrgGroupingResult(
                true, "99", "Invalid", "01", "MDC", 1, 1,
                null, null, null, "CMS", "V44", "2026",
                List.of(), Map.of(), Map.of(), "cms-release"));

        assertThrows(IllegalArgumentException.class, () -> new MsDrgGroupingResult(
                true, "470", "Valid format", "05", "MDC", 1, 1,
                null, null, null, "CMS", "", "2026",
                List.of(), Map.of(), Map.of(), "cms-release"));
    }

    @Test
    void resultDefaultsNullableCollectionsToImmutableEmptyValues() {
        var result = new MsDrgGroupingResult(false, null, null, null, null,
                null, null, null, null, null, null, null, null,
                null, null, null, null);

        assertEquals(List.of(), result.warnings());
        assertEquals(Map.of(), result.rawInput());
        assertEquals(Map.of(), result.rawOutput());
    }
}
