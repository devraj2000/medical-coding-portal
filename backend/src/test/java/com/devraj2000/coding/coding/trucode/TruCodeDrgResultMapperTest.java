package com.devraj2000.coding.coding.trucode;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TruCodeDrgResultMapperTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void mapsCmsMsDrgAndPricingProvenance() throws Exception {
        var response = mapper.readTree("""
            {"drg_calculation_results":{"drg_calculation_result":[{
              "primary":true,
              "grouping_result":{"drg":"871","drg_description":"Septicemia",
                "mdc":"18","mdc_description":"Infectious diseases",
                "grouper_type":"CMS","grouper_version":"40.1"},
              "pricing_result":{"pricer_type":"CMS","drg_weight":1.9572,
                "amlos":6.6,"gmlos":5.0,"drg_reimbursement":13730.74,
                "cost_outlier":false}
            }]}}
            """);
        var result = TruCodeDrgResultMapper.map(response).getFirst();
        assertEquals("871", result.drg());
        assertEquals("18", result.mdc());
        assertEquals("40.1", result.grouperVersion());
        assertEquals("13730.74", result.reimbursement().toPlainString());
        assertTrue(result.groupable());
        assertTrue(result.primary());
        assertNotNull(result.rawResult());
    }

    @Test
    void treatsUngroupable999AsNotGroupable() throws Exception {
        var response = mapper.readTree("""
            {"drg_calculation_results":{"drg_calculation_result":[{
              "grouping_result":{"drg":"999","drg_description":"Ungroupable","mdc":"0"}
            }]}}
            """);
        var result = TruCodeDrgResultMapper.map(response).getFirst();
        assertFalse(result.groupable());
    }

    @Test
    void rejectsResponseWithoutCalculationRows() throws Exception {
        var response = mapper.readTree("{\"drg_calculation_results\":{}}");
        assertThrows(IllegalStateException.class, () -> TruCodeDrgResultMapper.map(response));
    }
}
