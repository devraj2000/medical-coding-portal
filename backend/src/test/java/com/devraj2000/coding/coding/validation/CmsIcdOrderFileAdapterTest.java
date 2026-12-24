package com.devraj2000.coding.coding.validation;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class CmsIcdOrderFileAdapterTest {
    private final CmsIcdOrderFileAdapter adapter=new CmsIcdOrderFileAdapter(new CodeStructureValidator());

    @Test
    void importsOnlyValidIcd10CmRowsAndAddsDecimalAfterThirdCharacter() {
        String header=record("00001","E11","0","Category header","");
        String code=record("00002","E119","1","Type 2 diabetes","Type 2 diabetes mellitus without complications");
        String csv=new String(adapter.toNormalizedCsv(stream(header+"\n"+code),CodeSystem.ICD10CM,"FY2026"),StandardCharsets.UTF_8);
        assertTrue(csv.contains("\"E11.9\",true,,\"Type 2 diabetes\""));
        assertFalse(csv.contains("Category header"));
        assertTrue(csv.contains("CMS:ICD10CM:FY2026:ORDER:00002"));
        assertTrue(csv.contains("Type 2 diabetes mellitus without complications"));
    }

    @Test
    void importsIcd10PcsWithoutDecimal() {
        String code=record("00123","0W3P7ZZ","1","Control bleeding","Control bleeding in respiratory tract, via natural or artificial opening");
        String csv=new String(adapter.toNormalizedCsv(stream(code),CodeSystem.ICD10PCS,"FY2026"),StandardCharsets.UTF_8);
        assertTrue(csv.contains("\"0W3P7ZZ\",true,,"));
    }

    @Test
    void rejectsMalformedRecordAlignment() {
        assertThrows(IllegalArgumentException.class,()->adapter.toNormalizedCsv(
                stream("short"),CodeSystem.ICD10CM,"FY2026"));
    }

    private static ByteArrayInputStream stream(String value){
        return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
    }
    private static String record(String order,String code,String flag,String shortTitle,String longTitle){
        return String.format("%5s %7s %1s %1s %-60s %1s%s",order,"",flag,"",shortTitle,"",longTitle)
                .substring(0,5) + " " + String.format("%-7s",code) + " " + flag + " "
                + String.format("%-60s",shortTitle) + " " + longTitle;
    }
}
