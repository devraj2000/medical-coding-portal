package com.devraj2000.coding.coding.validation;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
class CodeStructureValidatorTest {
 private final CodeStructureValidator validator=new CodeStructureValidator();
 @Test void acceptsRepresentativeShapes(){assertTrue(validator.isWellFormed(CodeSystem.ICD10CM,"E11.9"));assertTrue(validator.isWellFormed(CodeSystem.CPT,"99213"));assertTrue(validator.isWellFormed(CodeSystem.HCPCS,"J0120"));assertTrue(validator.isWellFormed(CodeSystem.ICD10PCS,"0W3P7ZZ"));}
 @Test void rejectsMalformedValues(){assertFalse(validator.isWellFormed(CodeSystem.ICD10CM,"11.9"));assertFalse(validator.isWellFormed(CodeSystem.CPT,"9921"));assertFalse(validator.isWellFormed(CodeSystem.HCPCS,"12345"));assertFalse(validator.isWellFormed(CodeSystem.ICD10PCS,"0W3P7Z"));assertFalse(validator.isWellFormed(CodeSystem.ICD10CM," "));}
 @Test void acceptsCmsLevelTwoModifiersAndExcludesUnlicensedDentalCodes(){assertTrue(validator.isWellFormed(CodeSystem.HCPCS,"A0428"));assertTrue(validator.isWellFormed(CodeSystem.HCPCS,"B1"));assertFalse(validator.isWellFormed(CodeSystem.HCPCS,"D0120"));}\n @Test void normalizesCaseAndWhitespace(){assertEquals("E11.9",validator.normalize(" e11.9 "));}
}
