package com.devraj2000.coding.coding.validation;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CodingValidationServiceIntegrationTest {

    @Test
    void evaluatesAllSourceBackedRuleTypesAndKeepsEvidenceReferences() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        CodeSetReleaseResolver resolver = mock(CodeSetReleaseResolver.class);
        var release = new CodeSetReleaseResolver.Release(UUID.randomUUID(), CodeSystem.ICD10CM,
                "FY2026", LocalDate.of(2025,10,1), null, "CMS/NCHS", "FY2026", "PUBLIC");
        when(resolver.resolve(CodeSystem.ICD10CM, LocalDate.of(2026,2,1))).thenReturn(Optional.of(release));
        when(jdbc.queryForObject(contains("SELECT EXISTS"), eq(Boolean.class), eq(release.id()))).thenReturn(true);

        doAnswer(invocation -> {
            String sql=invocation.getArgument(0);
            RowMapper<?> mapper=invocation.getArgument(1);
            List<?> result=new ArrayList<>();
            if(sql.contains("coding_reference_code")) {
                result=List.of(map(mapper, codeRow("A00.0",true),0),map(mapper,codeRow("A00.1",true),1));
            } else if(sql.contains("FROM coding_rule")) {
                List<ResultSet> rows=List.of(
                    ruleRow("EXCLUDES1","A00.0","A00.1",null,null,null,"Mutually exclusive","CMS:tabular:1"),
                    ruleRow("EXCLUDES2","A00.0","A00.1",null,null,null,"Review unrelated conditions","CMS:tabular:2"),
                    ruleRow("INCLUSION_NOTE","A00.0",null,null,null,null,"Includes note","CMS:tabular:3"),
                    ruleRow("EXCLUSION_NOTE","A00.0",null,null,null,null,"Exclusion note","CMS:tabular:4"),
                    ruleRow("ADDITIONAL_CODE_REQUIRED","A00.0",null,"A00.2",null,null,"Add organism code","CMS:tabular:5"),
                    ruleRow("SEQUENCE_BEFORE","A00.0",null,null,"A00.1",null,"Sequence first","CMS:guideline:6"),
                    ruleRow("DIAGNOSIS_PROCEDURE_COMPATIBILITY","A00.0","A00.1",null,null,false,"Incompatible pair","PAYER:matrix:7"));
                List<Object> mapped=new ArrayList<>();int i=0;for(ResultSet row:rows)mapped.add(map(mapper,row,i++));result=mapped;
            }
            return result;
        }).when(jdbc).query(anyString(),any(RowMapper.class),any(Object[].class));

        CodingValidationService service=new CodingValidationService(jdbc,new CodeStructureValidator(),resolver);
        var result=service.validate(new CodingValidationService.ValidationRequest(CodeSystem.ICD10CM,
                LocalDate.of(2026,2,1),"OUTPATIENT",List.of("A00.0","A00.1"),List.of("A00.1","A00.0")));

        assertEquals("FAILED",result.status());
        assertTrue(result.rulePackAvailable());
        assertTrue(result.findings().stream().anyMatch(f->f.ruleId().equals("EXCLUDES1")&&"ERROR".equals(f.severity())));
        assertTrue(result.findings().stream().anyMatch(f->f.ruleId().equals("EXCLUDES2")&&"WARNING".equals(f.severity())));
        assertTrue(result.findings().stream().anyMatch(f->f.ruleId().equals("INCLUSION_NOTE")&&"INFO".equals(f.severity())));
        assertTrue(result.findings().stream().anyMatch(f->f.ruleId().equals("EXCLUSION_NOTE")));
        assertTrue(result.findings().stream().anyMatch(f->f.ruleId().equals("ADDITIONAL_CODE_REQUIRED")));
        assertTrue(result.findings().stream().anyMatch(f->f.ruleId().equals("SEQUENCE_BEFORE")));
        assertTrue(result.findings().stream().anyMatch(f->f.ruleId().equals("DIAGNOSIS_PROCEDURE_COMPATIBILITY")));
        assertTrue(result.findings().stream().allMatch(f->f.sourceReference()==null || f.sourceReference().startsWith("CMS:") || f.sourceReference().startsWith("PAYER:")));
    }

    @Test
    void missingApprovedRulePackNeverPasses() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        CodeSetReleaseResolver resolver=mock(CodeSetReleaseResolver.class);
        var release=new CodeSetReleaseResolver.Release(UUID.randomUUID(),CodeSystem.ICD10CM,
                "FY2026",LocalDate.of(2025,10,1),null,"CMS/NCHS","FY2026","PUBLIC");
        when(resolver.resolve(eq(CodeSystem.ICD10CM),any())).thenReturn(Optional.of(release));
        when(jdbc.queryForObject(contains("SELECT EXISTS"),eq(Boolean.class),eq(release.id()))).thenReturn(false);
        when(jdbc.query(anyString(),any(RowMapper.class),any(Object[].class))).thenAnswer(inv->{
            String sql=inv.getArgument(0);RowMapper<?> mapper=inv.getArgument(1);
            if(sql.contains("coding_reference_code"))return List.of(map(mapper,codeRow("A00.0",true),0));
            return List.of();
        });
        var result=new CodingValidationService(jdbc,new CodeStructureValidator(),resolver).validate(
                new CodingValidationService.ValidationRequest(CodeSystem.ICD10CM,LocalDate.of(2026,2,1),
                        "OUTPATIENT",List.of("A00.0"),List.of("A00.0")));
        assertEquals("PARTIALLY_EVALUATED",result.status());
        assertFalse(result.rulePackAvailable());
        assertTrue(result.findings().stream().anyMatch(f->f.ruleId().equals("RULE_PACK_UNAVAILABLE")));
    }

    private static Object map(RowMapper<?> mapper,ResultSet rs,int row) throws Exception {
        return mapper.mapRow(rs,row);
    }
    private static ResultSet codeRow(String code,boolean active)throws Exception{
        ResultSet rs=mock(ResultSet.class);when(rs.getString("code")).thenReturn(code);when(rs.getBoolean("active")).thenReturn(active);return rs;
    }
    private static ResultSet ruleRow(String type,String code,String related,String required,String before,
                                     Boolean allowed,String text,String source)throws Exception{
        ResultSet rs=mock(ResultSet.class);
        when(rs.getString("rule_type")).thenReturn(type);when(rs.getString("code")).thenReturn(code);
        when(rs.getString("related_code")).thenReturn(related);when(rs.getString("required_code")).thenReturn(required);
        when(rs.getString("sequence_before_code")).thenReturn(before);when(rs.getObject("compatibility_allowed")).thenReturn(allowed);
        when(rs.getString("rule_text")).thenReturn(text);when(rs.getString("source_reference")).thenReturn(source);
        return rs;
    }
}
