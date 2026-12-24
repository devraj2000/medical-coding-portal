package com.devraj2000.coding.coding.validation;

import org.springframework.stereotype.Component;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Reads the CMS quarterly Alpha-Numeric HCPCS archive.
 *
 * The archive is treated as an immutable source package. The ANWEB member is
 * preferred; supporting transaction/correction workbooks are not mistaken for
 * the active code catalogue. Header-driven exports and the CMS legacy fixed
 * width record layout are supported. CPT and CDT descriptor content is excluded
 * because those descriptions are separately copyrighted/licensed.
 */
@Component
public class CmsHcpcsArchiveAdapter {
    private static final int MAX_ARCHIVE_BYTES = 50 * 1024 * 1024;
    private static final int MAX_ENTRY_BYTES = 40 * 1024 * 1024;
    private static final Set<String> HEADER_CODE = Set.of("hcpcs_cd", "hcpcs_code", "code");
    private static final Set<String> HEADER_LONG = Set.of("hcpcs_long_desc_txt", "hcpcs_full_long_desc", "long_description");
    private static final Set<String> HEADER_SHORT = Set.of("hcpcs_shrt_desc_txt", "hcpcs_short_desc_text", "short_description");
    private static final Set<String> HEADER_RECORD = Set.of("hcpcs_rec_ident_cd", "record_type");
    private static final Set<String> HEADER_ACTION = Set.of("hcpcs_actn_cd", "action_code");
    private static final Set<String> HEADER_EFFECTIVE = Set.of("hcpcs_actn_efctv_dt", "effective_date");
    private static final Set<String> HEADER_TERMINATION = Set.of("hcpcs_term_dt", "termination_date", "hcpcs_term_date");

    public byte[] toNormalizedCsv(byte[] archive, String sourceName, LocalDate effectiveDate) {
        if (archive == null || archive.length == 0 || archive.length > MAX_ARCHIVE_BYTES)
            throw new IllegalArgumentException("CMS HCPCS ZIP must be between 1 byte and 50 MB.");
        byte[] anweb = extractAnweb(archive);
        String text = new String(anweb, StandardCharsets.UTF_8);
        List<CodeRow> codes = parseAnweb(text, sourceName, effectiveDate);
        if (codes.isEmpty()) throw new IllegalArgumentException("CMS HCPCS ANWEB member contained no supported Level II codes.");
        StringBuilder csv = new StringBuilder("code,active,billable,short_description,long_description,source_reference\n");
        for (CodeRow row : codes) {
            csv.append(csv(row.code())).append(',').append(row.active()).append(',')
               .append("true").append(',').append(csv(row.shortDescription())).append(',')
               .append(csv(row.longDescription())).append(',')
               .append(csv("CMS:HCPCS:" + sourceName + ":" + row.line())).append('\n');
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private byte[] extractAnweb(byte[] archive) {
        byte[] selected = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName().replace('\\\\', '/');
                String base = name.substring(name.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
                if (base.contains("anweb") && (base.endsWith(".txt") || base.endsWith(".csv") || base.endsWith(".dat"))) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int total = 0, read;
                    while ((read = zip.read(buffer)) != -1) {
                        total += read;
                        if (total > MAX_ENTRY_BYTES) throw new IllegalArgumentException("CMS HCPCS ANWEB member exceeds 40 MB.");
                        out.write(buffer, 0, read);
                    }
                    selected = out.toByteArray();
                    break;
                }
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("CMS HCPCS archive is not a readable ZIP package.", ex);
        }
        if (selected == null || selected.length == 0)
            throw new IllegalArgumentException("CMS HCPCS archive does not contain an ANWEB text/data member.");
        return selected;
    }

    private List<CodeRow> parseAnweb(String source, String sourceName, LocalDate effectiveDate) {
        String first = source.lines().filter(line -> !line.isBlank()).findFirst().orElse("");
        if (first.toLowerCase(Locale.ROOT).contains("hcpcs_cd") || first.toLowerCase(Locale.ROOT).contains("hcpcs_code"))
            return parseDelimited(source, effectiveDate);
        return parseFixedWidth(source);
    }

    private List<CodeRow> parseDelimited(String source, LocalDate effectiveDate) {
        List<List<String>> rows = parseDelimitedRows(source);
        if (rows.size() < 2) throw new IllegalArgumentException("CMS HCPCS ANWEB delimited member has no data rows.");
        Map<String,Integer> h = new HashMap<>();
        for (int i = 0; i < rows.get(0).size(); i++) h.put(normalizeHeader(rows.get(0).get(i)), i);
        int codeIndex = find(h, HEADER_CODE), longIndex = find(h, HEADER_LONG);
        if (codeIndex < 0 || longIndex < 0)
            throw new IllegalArgumentException("CMS HCPCS ANWEB header must include HCPCS_CD and HCPCS_LONG_DESC_TXT.");
        int shortIndex = find(h, HEADER_SHORT), recordIndex = find(h, HEADER_RECORD);
        int actionIndex = find(h, HEADER_ACTION), effectiveIndex = find(h, HEADER_EFFECTIVE);
        int terminationIndex = find(h, HEADER_TERMINATION);
        List<CodeRow> result = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            String code = cell(row, codeIndex).toUpperCase(Locale.ROOT);
            String record = cell(row, recordIndex);
            if (!supportedCode(code) || !recordAllowed(record)) continue;
            String longDescription = cell(row, longIndex);
            String shortDescription = cell(row, shortIndex);
            if (code.startsWith("D") && code.matches("D[0-9]{4}")) {
                longDescription = "";
                shortDescription = "";
            }
            boolean active = !isDeleted(cell(row, actionIndex)) && !hasTermination(cell(row, terminationIndex));
            if (!validDate(cell(row, effectiveIndex)) && effectiveIndex >= 0)
                throw new IllegalArgumentException("Invalid CMS HCPCS action effective date at ANWEB row " + (i + 1));
            result.add(new CodeRow(code, active, shortDescription, longDescription, i + 1));
        }
        return deduplicate(result);
    }

    /**
     * CMS legacy ANWEB records start with code(5), sequence(5), record id(1),
     * long description(80), short description(28). Record IDs 3/7 start a
     * procedure/modifier; 4/8 are continuation description lines.
     */
    private List<CodeRow> parseFixedWidth(String source) {
        List<CodeRow> result = new ArrayList<>();
        Map<String,MutableCode> current = new LinkedHashMap<>();
        int lineNumber = 0;
        for (String line : source.split("\\R")) {
            lineNumber++;
            if (line.length() < 119) continue;
            String code = line.substring(0, 5).trim().toUpperCase(Locale.ROOT);
            String record = line.substring(10, 11);
            String description = line.substring(11, Math.min(91, line.length())).trim();
            String shortDescription = line.substring(91, Math.min(119, line.length())).trim();
            if (("3".equals(record) || "7".equals(record)) && supportedCode(code)) {
                MutableCode item = new MutableCode(code, shortDescription, description, lineNumber);
                current.put(code, item);
            } else if (("4".equals(record) || "8".equals(record)) && current.containsKey(code) && !description.isBlank()) {
                current.get(code).longDescription = (current.get(code).longDescription + " " + description).trim();
            }
        }
        for (MutableCode item : current.values()) {
            String longDescription = item.code.startsWith("D") && item.code.matches("D[0-9]{4}") ? "" : item.longDescription;
            String shortDescription = longDescription.isEmpty() ? "" : item.shortDescription;
            result.add(new CodeRow(item.code, true, shortDescription, longDescription, item.line));
        }
        return result;
    }

    private static List<CodeRow> deduplicate(List<CodeRow> rows) {
        Map<String,CodeRow> unique = new LinkedHashMap<>();
        for (CodeRow row : rows) unique.putIfAbsent(row.code(), row);
        return List.copyOf(unique.values());
    }

    private static boolean supportedCode(String code) {
        return code.matches("[A-HJ-NP-V][0-9]{4}|[A-Z0-9]{2}");
    }
    private static boolean recordAllowed(String record) { return record.isBlank() || Set.of("3","7","").contains(record); }
    private static boolean isDeleted(String action) { return Set.of("D","DELETE","DISCONTINUED","T").contains(action.trim().toUpperCase(Locale.ROOT)); }
    private static LocalDate parseDate(String value) {\n        if (value == null || value.isBlank()) return null;\n        String digits = value.replaceAll("[^0-9]", "");\n        try { return LocalDate.parse(digits, DateTimeFormatter.BASIC_ISO_DATE); }\n        catch (DateTimeParseException ex) { throw new IllegalArgumentException("Invalid CMS HCPCS date: " + value); }\n    }
    private static boolean validDate(String value) {
        if (value == null || value.isBlank()) return true;
        String digits = value.replaceAll("[^0-9]", "");
        return digits.length() == 8 && !digits.startsWith("0000");
    }
    private static int find(Map<String,Integer> header, Set<String> names) {
        for (String name : names) if (header.containsKey(name)) return header.get(name);
        return -1;
    }
    private static String cell(List<String> row, int index) { return index < 0 || index >= row.size() ? "" : row.get(index).trim(); }
    private static String normalizeHeader(String value) { return value.replace("\uFEFF", "").trim().toLowerCase(Locale.ROOT); }
    private static String csv(String value) { return "\"" + (value == null ? "" : value.replace("\"", "\"\"")) + "\""; }

    private static List<List<String>> parseDelimitedRows(String input) {
        char delimiter = input.lines().filter(line -> !line.isBlank()).findFirst().orElse("").contains("\\t") ? '\\t' : ',';
        List<List<String>> rows = new ArrayList<>(); List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder(); boolean quoted = false;
        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (ch == '"') {
                if (quoted && i + 1 < input.length() && input.charAt(i + 1) == '"') { cell.append('"'); i++; }
                else quoted = !quoted;
            } else if ((ch == delimiter || ch == '\\n' || ch == '\\r') && !quoted) {
                row.add(cell.toString()); cell.setLength(0);
                if (ch == delimiter) continue;
                if (ch == '\\r' && i + 1 < input.length() && input.charAt(i + 1) == '\\n') i++;
                rows.add(row); row = new ArrayList<>();
            } else cell.append(ch);
        }
        if (quoted) throw new IllegalArgumentException("Malformed CMS HCPCS ANWEB delimited member.");
        if (cell.length() > 0 || !row.isEmpty()) { row.add(cell.toString()); rows.add(row); }
        return rows;
    }

    private record CodeRow(String code, boolean active, String shortDescription, String longDescription, int line) {}
    private static final class MutableCode {
        final String code, shortDescription; String longDescription; final int line;
        MutableCode(String code, String shortDescription, String longDescription, int line) {
            this.code = code; this.shortDescription = shortDescription; this.longDescription = longDescription; this.line = line;
        }
    }
}
