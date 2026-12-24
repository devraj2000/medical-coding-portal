package com.devraj2000.coding.coding.validation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * Two-person, source-provenance import boundary. Source-specific CMS/AMA packages must
 * first be transformed into the documented UTF-8 CSV interchange schema. Nothing is
 * executable until a separate privileged user approves the staged batch.
 */
@Service
public class CodeSetImportService {
    private static final Set<String> RULE_TYPES = Set.of("EXCLUDES1", "EXCLUDES2", "INCLUSION_NOTE",
            "EXCLUSION_NOTE", "ADDITIONAL_CODE_REQUIRED", "SEQUENCE_BEFORE",
            "DIAGNOSIS_PROCEDURE_COMPATIBILITY");
    private final JdbcTemplate jdbc;
    private final CodeStructureValidator structure;
    private final CmsIcdOrderFileAdapter cmsIcdAdapter;
    private final CmsHcpcsArchiveAdapter cmsHcpcsAdapter;

    public CodeSetImportService(JdbcTemplate jdbc, CodeStructureValidator structure, CmsIcdOrderFileAdapter cmsIcdAdapter, CmsHcpcsArchiveAdapter cmsHcpcsAdapter) { this.jdbc = jdbc; this.structure = structure; this.cmsIcdAdapter = cmsIcdAdapter; this.cmsHcpcsAdapter = cmsHcpcsAdapter; }

    @Transactional
    public UUID createRelease(CodeSystem system, String label, java.time.LocalDate from,
                              java.time.LocalDate through, String authority, String version,
                              String licenceClass) {
        UUID actor = requireAdmin();
        if (system == null || from == null || through != null && through.isBefore(from))
            throw new IllegalArgumentException("A code system and valid effective-date range are required.");
        String safeLabel=safe(label,120), safeAuthority=safe(authority,160), safeVersion=safe(version,120);
        String licence=safe(licenceClass,40).toUpperCase(Locale.ROOT);
        if(safeLabel.isBlank()||safeAuthority.isBlank()||safeVersion.isBlank())
            throw new IllegalArgumentException("Release label, source authority and source version are required.");
        if(!Set.of("PUBLIC","LICENSED","CUSTOMER_LICENSED").contains(licence))
            throw new IllegalArgumentException("Unsupported source licence class.");
        if(system==CodeSystem.CPT && (!safeAuthority.toUpperCase(Locale.ROOT).contains("AMA")
                || !Set.of("LICENSED","CUSTOMER_LICENSED").contains(licence)))
            throw new SecurityException("CPT release metadata must identify AMA and an authorised licence.");
        UUID id=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO coding_code_set_release(id,code_system,release_label,effective_from,effective_through,
              source_authority,source_version,licence_class,approved,created_at)
            VALUES (?,?,?,?,?,?,?,?,FALSE,now())
            """,id,system.name(),safeLabel,from,through,safeAuthority,safeVersion,licence);
        return id;
    }

    @Transactional
    public UUID stageCodes(UUID releaseId, String filename, byte[] source) {
        return stage(releaseId, filename, source, "CODES", "UTF8_CSV", sha256(source));
    }

    @Transactional
    public UUID stageCmsIcdOrderFile(UUID releaseId, String filename, byte[] source, CodeSystem system, String version) {
        requireAdmin();
        if (source == null || source.length == 0 || source.length > 50_000_000) throw new IllegalArgumentException("CMS source file must be between 1 byte and 50 MB.");
        String releaseSystem = jdbc.queryForObject("SELECT code_system FROM coding_code_set_release WHERE id=?", String.class, releaseId);
        if (releaseSystem == null || !releaseSystem.equals(system.name())) throw new IllegalArgumentException("The CMS file code system must match the registered release.");
        byte[] normalized = cmsIcdAdapter.toNormalizedCsv(new java.io.ByteArrayInputStream(source), system, version);
        return stage(releaseId, filename, normalized, "CODES", "CMS_ICD_ORDER_FIXED_WIDTH", sha256(source));
    }

    @Transactional
    public UUID stageCmsHcpcsArchive(UUID releaseId, String filename, byte[] archive) {
        requireAdmin();
        if (archive == null || archive.length == 0 || archive.length > 50_000_000)
            throw new IllegalArgumentException("CMS HCPCS archive must be between 1 byte and 50 MB.");
        String releaseSystem = jdbc.queryForObject(
                "SELECT code_system FROM coding_code_set_release WHERE id=?", String.class, releaseId);
        if (!CodeSystem.HCPCS.name().equals(releaseSystem))
            throw new IllegalArgumentException("The CMS HCPCS archive requires an HCPCS release.");
        java.time.LocalDate effectiveDate = jdbc.queryForObject(
                "SELECT effective_from FROM coding_code_set_release WHERE id=?", java.time.LocalDate.class, releaseId);
        byte[] normalized = cmsHcpcsAdapter.toNormalizedCsv(archive, filename, effectiveDate);
        return stage(releaseId, filename, normalized, "CODES", "CMS_HCPCS_ANWEB_ZIP", sha256(archive));
    }

    @Transactional
    public UUID stageRules(UUID releaseId, String filename, byte[] source) {
        return stage(releaseId, filename, source, "RULES", "UTF8_CSV", sha256(source));
    }

    private UUID stage(UUID releaseId, String filename, byte[] source, String kind, String sourceFormat, String sourceChecksum) {
        UUID actor = requireAdmin();
        if (releaseId == null || source == null || source.length == 0 || source.length > 50_000_000)
            throw new IllegalArgumentException("Release and a non-empty source file up to 50 MB are required.");
        String safeName = safe(filename, 255);
        if (safeName.isBlank()) throw new IllegalArgumentException("Source filename is required.");
        String checksum = sourceChecksum;
        Release release = jdbc.query("SELECT code_system,licence_class,approved,source_authority FROM coding_code_set_release WHERE id=?",
                rs -> rs.next() ? new Release(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getString(4)) : null, releaseId);
        if (release == null || release.approved()) throw new IllegalStateException("Release is missing or already approved.");
        if ("CPT".equals(release.codeSystem()) && (!Set.of("LICENSED","CUSTOMER_LICENSED").contains(release.licenceClass()) || !release.sourceAuthority().toUpperCase(Locale.ROOT).contains("AMA")))
            throw new SecurityException("CPT imports require an AMA-authorised licensed source and AMA source authority.");
        List<List<String>> rows = parseCsv(new String(source, StandardCharsets.UTF_8));
        if (rows.size() < 2) throw new IllegalArgumentException("Source file must contain a header and at least one data row.");
        Map<String,Integer> header = header(rows.get(0));
        UUID batch = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO coding_import_batch(id,release_id,import_kind,source_filename,source_checksum,
              source_format,staged_count,status,created_by)
            VALUES (?,?,?,?,?,?,0,'STAGED',?)
            """, batch, releaseId, kind, safeName, checksum, sourceFormat, actor);
        int line = 1;
        for (List<String> row : rows.subList(1, rows.size())) {
            line++;
            if (row.stream().allMatch(String::isBlank)) continue;
            if ("CODES".equals(kind)) insertCode(batch, line, header, row);
            else insertRule(batch, line, header, row);
        }
        Integer count = jdbc.queryForObject("SELECT count(*) FROM " +
                ("CODES".equals(kind) ? "coding_import_code" : "coding_import_rule") + " WHERE batch_id=?",
                Integer.class, batch);
        if (count == null || count == 0) throw new IllegalArgumentException("No valid source rows were staged.");
        jdbc.update("UPDATE coding_import_batch SET staged_count=? WHERE id=?", count, batch);
        return batch;
    }

    @Transactional
    public void approveBatch(UUID batchId) {
        UUID actor = requireAdmin();
        Batch batch = jdbc.query("""
            SELECT b.release_id,b.import_kind,b.status,b.created_by,r.code_system
              FROM coding_import_batch b JOIN coding_code_set_release r ON r.id=b.release_id
             WHERE b.id=? FOR UPDATE
            """, rs -> rs.next() ? new Batch(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5)) : null, batchId);
        if (batch == null || !"STAGED".equals(batch.status()))
            throw new IllegalStateException("Only a staged import batch can be approved.");
        if (actor.equals(batch.createdBy()))
            throw new SecurityException("A different administrator must approve the source import.");
        if ("CODES".equals(batch.kind())) {
            jdbc.update("""
                INSERT INTO coding_reference_code(release_id,code,active,billable,short_description,long_description,source_reference)
                SELECT ?,code,active,billable,short_description,long_description,source_reference
                  FROM coding_import_code WHERE batch_id=?
                """, batch.releaseId(), batchId);
            jdbc.update("UPDATE coding_code_set_release SET approved=TRUE,approved_by=?,approved_at=now() WHERE id=?",
                    actor, batch.releaseId());
        } else {
            jdbc.update("""
                INSERT INTO coding_rule(release_id,rule_type,code,related_code,required_code,
                  sequence_before_code,compatibility_allowed,rule_text,source_reference,approved,approved_by,approved_at)
                SELECT ?,rule_type,code,related_code,required_code,sequence_before_code,
                  compatibility_allowed,rule_text,source_reference,TRUE,?,now()
                  FROM coding_import_rule WHERE batch_id=?
                """, batch.releaseId(), actor, batchId);
        }
        jdbc.update("UPDATE coding_import_batch SET status='APPROVED',approved_by=?,approved_at=now() WHERE id=?",
                actor, batchId);
    }

    private String releaseSystem(UUID batch) { return jdbc.queryForObject("SELECT r.code_system FROM coding_import_batch b JOIN coding_code_set_release r ON r.id=b.release_id WHERE b.id=?", String.class, batch); }

    private void insertCode(UUID batch, int line, Map<String,Integer> h, List<String> row) {
        String code = structure.normalize(required(h,row,"code"));
        if (!structure.isWellFormed(CodeSystem.valueOf(releaseSystem(batch)), code)) throw new IllegalArgumentException("Invalid code structure at row " + line);
        String source = required(h,row,"source_reference");
        jdbc.update("""
            INSERT INTO coding_import_code(batch_id,line_number,code,active,billable,short_description,long_description,source_reference)
            VALUES (?,?,?,?,?,?,?,?)
            """, batch,line,code,bool(h,row,"active",true),nullableBool(h,row,"billable"),
                optional(h,row,"short_description",500),optional(h,row,"long_description",4000),safe(source,500));
    }

    private void insertRule(UUID batch, int line, Map<String,Integer> h, List<String> row) {
        String type = required(h,row,"rule_type").toUpperCase(Locale.ROOT);
        if (!RULE_TYPES.contains(type)) throw new IllegalArgumentException("Unsupported rule type at row " + line);
        String code = required(h,row,"code");
        String source = required(h,row,"source_reference");
        String text = required(h,row,"rule_text");
        String related = optional(h,row,"related_code",16);
        String required = optional(h,row,"required_code",16);
        String before = optional(h,row,"sequence_before_code",16);
        Boolean compatible = nullableBool(h,row,"compatibility_allowed");
        if ("ADDITIONAL_CODE_REQUIRED".equals(type) && required == null)
            throw new IllegalArgumentException("required_code is mandatory at row " + line);
        if ("SEQUENCE_BEFORE".equals(type) && before == null)
            throw new IllegalArgumentException("sequence_before_code is mandatory at row " + line);
        if ("DIAGNOSIS_PROCEDURE_COMPATIBILITY".equals(type) && (related == null || compatible == null))
            throw new IllegalArgumentException("related_code and compatibility_allowed are mandatory at row " + line);
        jdbc.update("""
            INSERT INTO coding_import_rule(batch_id,line_number,rule_type,code,related_code,required_code,
              sequence_before_code,compatibility_allowed,rule_text,source_reference)
            VALUES (?,?,?,?,?,?,?,?,?,?)
            """,batch,line,type,code,related,required,before,compatible,safe(text,4000),safe(source,500));
    }

    private UUID requireAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null)
            throw new SecurityException("Authenticated administrator required.");
        boolean admin = auth.getAuthorities().stream().anyMatch(a ->
                Set.of("ROLE_SUPER_ADMIN","ROLE_SYSTEM_ADMIN").contains(a.getAuthority()));
        if (!admin) throw new SecurityException("Super administrator permission required for source imports.");
        UUID userId = jdbc.query("SELECT id FROM app_user WHERE lower(email)=lower(?) AND status='ACTIVE'",
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null, auth.getName());
        if (userId == null) throw new SecurityException("Active administrator account not found.");
        return userId;
    }

    private record Release(String codeSystem,String licenceClass,boolean approved,String sourceAuthority) {}
    private record Batch(UUID releaseId,String kind,String status,UUID createdBy,String codeSystem) {}
    private static String required(Map<String,Integer> h,List<String> r,String key) {
        String value=optional(h,r,key,4000);
        if(value==null)throw new IllegalArgumentException("Missing required source field: "+key);
        return value;
    }
    private static String optional(Map<String,Integer> h,List<String> r,String key,int max) {
        Integer index=h.get(key);
        if(index==null||index>=r.size())return null;
        String value=r.get(index).trim();
        if(value.isEmpty())return null;
        return safe(value,max);
    }
    private static boolean bool(Map<String,Integer> h,List<String> r,String key,boolean fallback) {
        Boolean value=nullableBool(h,r,key);return value==null?fallback:value;
    }
    private static Boolean nullableBool(Map<String,Integer> h,List<String> r,String key) {
        String value=optional(h,r,key,10);if(value==null)return null;
        if(Set.of("true","1","yes","y").contains(value.toLowerCase(Locale.ROOT)))return true;
        if(Set.of("false","0","no","n").contains(value.toLowerCase(Locale.ROOT)))return false;
        throw new IllegalArgumentException("Invalid boolean value for "+key);
    }
    private static Map<String,Integer> header(List<String> cells) {
        Map<String,Integer> result=new HashMap<>();
        for(int i=0;i<cells.size();i++)result.put(cells.get(i).trim().toLowerCase(Locale.ROOT),i);
        return result;
    }
    private static List<List<String>> parseCsv(String input) {
        List<List<String>> rows=new ArrayList<>();List<String> row=new ArrayList<>();
        StringBuilder cell=new StringBuilder();boolean quoted=false;
        for(int i=0;i<input.length();i++){
            char ch=input.charAt(i);
            if(ch=='"'){
                if(quoted&&i+1<input.length()&&input.charAt(i+1)=='"'){cell.append('"');i++;}
                else quoted=!quoted;
            } else if((ch==','||ch=='\n'||ch=='\r')&&!quoted){
                row.add(cell.toString());cell.setLength(0);
                if(ch==',')continue;
                if(ch=='\r'&&i+1<input.length()&&input.charAt(i+1)=='\n')i++;
                rows.add(row);row=new ArrayList<>();
            } else cell.append(ch);
        }
        if(quoted)throw new IllegalArgumentException("Malformed CSV: unterminated quoted field.");
        if(cell.length()>0||!row.isEmpty()){row.add(cell.toString());rows.add(row);}
        return rows;
    }
    private static String sha256(byte[] bytes) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(Exception ex){throw new IllegalStateException("SHA-256 unavailable",ex);}
    }
    private static String safe(String value,int max) {
        if(value==null)return "";
        String clean=value.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]"," ").trim();
        return clean.length()>max?clean.substring(0,max):clean;
    }
}
