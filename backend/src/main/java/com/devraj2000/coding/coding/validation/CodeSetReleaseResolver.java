package com.devraj2000.coding.coding.validation;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
@Service
public class CodeSetReleaseResolver {
 private final JdbcTemplate jdbc;
 public CodeSetReleaseResolver(JdbcTemplate jdbc){this.jdbc=jdbc;}
 public Optional<Release> resolve(CodeSystem system,LocalDate serviceDate){
  if(system==null||serviceDate==null)return Optional.empty();
  List<Release> matches=jdbc.query("""
   SELECT id,code_system,release_label,effective_from,effective_through,source_authority,source_version,licence_class
   FROM coding_code_set_release WHERE code_system=? AND approved=TRUE AND effective_from<=?
   AND (effective_through IS NULL OR effective_through>=?) ORDER BY effective_from DESC
   """,(rs,row)->new Release(rs.getObject("id",UUID.class),CodeSystem.valueOf(rs.getString("code_system")),
    rs.getString("release_label"),rs.getDate("effective_from").toLocalDate(),
    rs.getDate("effective_through")==null?null:rs.getDate("effective_through").toLocalDate(),
    rs.getString("source_authority"),rs.getString("source_version"),rs.getString("licence_class")),
    system.name(),serviceDate,serviceDate);
  return matches.size()==1?Optional.of(matches.get(0)):Optional.empty();
 }
 public record Release(UUID id,CodeSystem codeSystem,String label,LocalDate effectiveFrom,
  LocalDate effectiveThrough,String sourceAuthority,String sourceVersion,String licenceClass){}
}
