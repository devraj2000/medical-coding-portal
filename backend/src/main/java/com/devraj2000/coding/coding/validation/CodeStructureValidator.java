package com.devraj2000.coding.coding.validation;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
/** Syntax checks only; structural validity does not prove code existence or clinical appropriateness. */
@Component
public class CodeStructureValidator {
 private static final Pattern ICD10CM=Pattern.compile("[A-TV-Z][0-9][A-TV-Z0-9](?:\\.[A-TV-Z0-9]{1,4})?");
 private static final Pattern CPT=Pattern.compile("(?:[0-9]{5}|[0-9]{4}[A-Z])");
 private static final Pattern HCPCS=Pattern.compile("(?:[A-CE-FG-HJ-NP-V][0-9]{4}|[A-Z0-9]{2})");
 private static final Pattern ICD10PCS=Pattern.compile("[0-9A-HJ-NP-Z]{7}");
 public boolean isWellFormed(CodeSystem system,String rawCode){
  if(system==null||rawCode==null)return false;
  String code=normalize(rawCode); if(code.isEmpty()||code.length()>12)return false;
  return switch(system){case ICD10CM->ICD10CM.matcher(code).matches();case CPT->CPT.matcher(code).matches();case HCPCS->HCPCS.matcher(code).matches();case ICD10PCS->ICD10PCS.matcher(code).matches();};
 }
 public String normalize(String rawCode){return rawCode==null?"":rawCode.trim().toUpperCase(Locale.ROOT);}
}
