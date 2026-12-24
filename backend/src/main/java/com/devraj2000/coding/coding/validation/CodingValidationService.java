package com.devraj2000.coding.coding.validation;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/** Deterministic, release-specific validation. Missing reference data never becomes a pass. */
@Service
public class CodingValidationService {
 private final JdbcTemplate jdbc; private final CodeStructureValidator structure; private final CodeSetReleaseResolver releases;
 public CodingValidationService(JdbcTemplate jdbc,CodeStructureValidator structure,CodeSetReleaseResolver releases){this.jdbc=jdbc;this.structure=structure;this.releases=releases;}
 @Transactional(readOnly=true)
 public ValidationResult validate(ValidationRequest request){
  List<Finding> findings=new ArrayList<>();
  if(request==null||request.codeSystem()==null||request.serviceDate()==null||request.codes()==null||request.codes().isEmpty())
   return new ValidationResult("NOT_EVALUATED",null,List.of(new Finding("REQUEST_INCOMPLETE","NOT_EVALUATED","Provide code system, service date and codes.",null,null)),false,false,false);
  Set<String> codes=new LinkedHashSet<>();
  for(String raw:request.codes()){String code=structure.normalize(raw);if(!structure.isWellFormed(request.codeSystem(),code))
   findings.add(new Finding("CODE_FORMAT","ERROR","Malformed "+request.codeSystem()+" code structure.",code,null));else codes.add(code);}
  if(codes.isEmpty()||findings.stream().anyMatch(f->"ERROR".equals(f.severity())))
   return new ValidationResult("INVALID_STRUCTURE",null,findings,true,false,false);
  var resolved=releases.resolve(request.codeSystem(),request.serviceDate());
  if(resolved.isEmpty()){findings.add(new Finding("RELEASE_UNRESOLVED","NOT_EVALUATED","No single approved release covers the service date. Register authoritative release data; overlaps fail closed.",null,null));
   return new ValidationResult("NOT_EVALUATED",null,findings,true,false,false);}
  var release=resolved.get();
  List<String> marks=codes.stream().map(c->"?").toList(); List<Object> params=new ArrayList<>();params.add(release.id());params.addAll(codes);
  String codeSql="SELECT code,active FROM coding_reference_code WHERE release_id=? AND code IN ("+String.join(",",marks)+")";
  List<CatalogCode> catalogue=jdbc.query(codeSql,(rs,row)->new CatalogCode(rs.getString("code"),rs.getBoolean("active")),params.toArray());
  Set<String> found=new HashSet<>();
  for(CatalogCode entry:catalogue){found.add(entry.code());if(!entry.active())findings.add(new Finding("CODE_INACTIVE","ERROR","Code is inactive in this release.",entry.code(),null));}
  for(String code:codes)if(!found.contains(code))findings.add(new Finding("CODE_NOT_IN_RELEASE","ERROR","Code is absent from the approved catalogue for the resolved release.",code,null));
  List<Object> ruleParams=new ArrayList<>();ruleParams.add(release.id());ruleParams.addAll(codes);ruleParams.addAll(codes);
  String ruleSql="SELECT rule_type,code,related_code,required_code,sequence_before_code,compatibility_allowed,rule_text,source_reference FROM coding_rule WHERE release_id=? AND approved=TRUE AND (code IN ("+String.join(",",marks)+") OR related_code IN ("+String.join(",",marks)+"))";
  List<Rule> rules=jdbc.query(ruleSql,(rs,row)->new Rule(rs.getString("rule_type"),rs.getString("code"),rs.getString("related_code"),rs.getString("required_code"),rs.getString("sequence_before_code"),(Boolean)rs.getObject("compatibility_allowed"),rs.getString("rule_text"),rs.getString("source_reference")),ruleParams.toArray());
  Boolean rulePackExists=jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM coding_rule WHERE release_id=? AND approved=TRUE)",Boolean.class,release.id());
  boolean rulePackAvailable=Boolean.TRUE.equals(rulePackExists);
  if(!rulePackAvailable)findings.add(new Finding("RULE_PACK_UNAVAILABLE","NOT_EVALUATED","No approved rules are loaded for this release; rule-based checks were not evaluated.",null,null));
  evaluate(rules,codes,request.orderedCodes(),findings);
  boolean allCodesFound=codes.stream().allMatch(found::contains);
  boolean errors=findings.stream().anyMatch(f->"ERROR".equals(f.severity()));
  String status=!allCodesFound||!rulePackAvailable?"PARTIALLY_EVALUATED":errors?"FAILED":"PASSED_WITHIN_LOADED_RULES";
  return new ValidationResult(status,release,findings,true,true,rulePackAvailable);
 }
 private void evaluate(List<Rule> rules,Set<String> codes,List<String> ordered,List<Finding> findings){
  List<String> sequence=ordered==null?List.copyOf(codes):ordered.stream().map(structure::normalize).toList();
  for(Rule r:rules){boolean primary=codes.contains(r.code());boolean related=r.relatedCode()!=null&&codes.contains(r.relatedCode());String msg=r.ruleText();
   switch(r.ruleType()){
    case "EXCLUDES1"->{if(primary&&related)findings.add(finding(r,"ERROR",msg));}
    case "EXCLUDES2"->{if(primary&&related)findings.add(finding(r,"WARNING",msg+" Review whether conditions are unrelated and separately reportable."));}
    case "INCLUSION_NOTE"->{if(primary)findings.add(finding(r,"INFO",msg));}
    case "EXCLUSION_NOTE"->{if(primary)findings.add(finding(r,"WARNING",msg));}
    case "ADDITIONAL_CODE_REQUIRED"->{if(primary&&(r.requiredCode()==null||!codes.contains(r.requiredCode())))findings.add(finding(r,"ERROR",msg));}
    case "SEQUENCE_BEFORE"->{if(primary&&r.sequenceBeforeCode()!=null&&sequence.contains(r.sequenceBeforeCode())&&sequence.indexOf(r.code())>sequence.indexOf(r.sequenceBeforeCode()))findings.add(finding(r,"ERROR",msg));}
    case "DIAGNOSIS_PROCEDURE_COMPATIBILITY"->{if(primary&&related&&Boolean.FALSE.equals(r.compatibilityAllowed()))findings.add(finding(r,"ERROR",msg));}
    default->findings.add(finding(r,"NOT_EVALUATED","Unknown rule type; not evaluated."));
   }
  }
 }
 private Finding finding(Rule r,String severity,String msg){return new Finding(r.ruleType(),severity,msg,r.code(),r.sourceReference());}
 private record CatalogCode(String code,boolean active){}
 private record Rule(String ruleType,String code,String relatedCode,String requiredCode,String sequenceBeforeCode,Boolean compatibilityAllowed,String ruleText,String sourceReference){}
 public record ValidationRequest(CodeSystem codeSystem,java.time.LocalDate serviceDate,String encounterType,List<String> codes,List<String> orderedCodes){}
 public record Finding(String ruleId,String severity,String message,String affectedCode,String sourceReference){}
 public record ValidationResult(String status,CodeSetReleaseResolver.Release release,List<Finding> findings,boolean structureChecked,boolean releaseResolved,boolean rulePackAvailable){}
}
