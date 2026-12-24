package com.devraj2000.coding.coding.validation;

import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Native reader for CMS quarterly Alpha-Numeric HCPCS ZIP packages. */
@Component
public class CmsHcpcsArchiveAdapter {
    private static final int MAX_ARCHIVE_BYTES = 50 * 1024 * 1024;
    private static final int MAX_ENTRY_BYTES = 40 * 1024 * 1024;
    private static final Set<String> CODE_HEADERS = Set.of("hcpcs_cd", "hcpcs_code", "code");
    private static final Set<String> LONG_HEADERS = Set.of("hcpcs_long_desc_txt", "hcpcs_full_long_desc", "long_description");
    private static final Set<String> SHORT_HEADERS = Set.of("hcpcs_shrt_desc_txt", "hcpcs_short_desc_text", "short_description");
    private static final Set<String> RECORD_HEADERS = Set.of("hcpcs_rec_ident_cd", "record_type");
    private static final Set<String> ACTION_HEADERS = Set.of("hcpcs_actn_cd", "action_code");
    private static final Set<String> EFFECTIVE_HEADERS = Set.of("hcpcs_actn_efctv_dt", "effective_date");
    private static final Set<String> TERMINATION_HEADERS = Set.of("hcpcs_term_dt", "termination_date", "hcpcs_term_date");

    public byte[] toNormalizedCsv(byte[] archive, String sourceName, LocalDate releaseDate) {
        if (archive == null || archive.length == 0 || archive.length > MAX_ARCHIVE_BYTES)
            throw new IllegalArgumentException("CMS HCPCS ZIP must be between 1 byte and 50 MB.");
        Objects.requireNonNull(releaseDate, "HCPCS release effective date is required.");
        String anweb = new String(extractAnweb(archive), StandardCharsets.UTF_8);
        List<CodeRow> codes = parseAnweb(anweb, releaseDate);
        if (codes.isEmpty()) throw new IllegalArgumentException("CMS HCPCS ANWEB member contained no supported Level II codes.");

        StringBuilder csv = new StringBuilder("code,active,billable,short_description,long_description,source_reference\n");
        for (CodeRow row : codes) {
            csv.append(csv(row.code())).append(',').append(row.active()).append(",true,")
               .append(csv(row.shortDescription())).append(',').append(csv(row.longDescription())).append(',')
               .append(csv("CMS:HCPCS:" + sourceName + ":" + row.line())).append('\n');
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private byte[] extractAnweb(byte[] archive) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName().replace('\\', '/');
                String base = name.substring(name.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
                if (!base.contains("anweb") || !(base.endsWith(".txt") || base.endsWith(".csv") || base.endsWith(".dat")))
                    continue;
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int total = 0, read;
                while ((read = zip.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_ENTRY_BYTES) throw new IllegalArgumentException("CMS HCPCS ANWEB member exceeds 40 MB.");
                    out.write(buffer, 0, read);
                }
                if (out.size() == 0) throw new IllegalArgumentException("CMS HCPCS ANWEB member is empty.");
                return out.toByteArray();
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("CMS HCPCS archive is not a readable ZIP package.", ex);
        }
        throw new IllegalArgumentException("CMS HCPCS archive does not contain an ANWEB text/data member.");
    }

    private List<CodeRow> parseAnweb(String source, LocalDate releaseDate) {
        String first = source.lines().filter(line -> !line.isBlank()).findFirst().orElse("");
        if (first.toLowerCase(Locale.ROOT).contains("hcpcs_cd") || first.toLowerCase(Locale.ROOT).contains("hcpcs_code"))
            return parseDelimited(source, releaseDate);
        return parseFixedWidth(source);
    }

    private List<CodeRow> parseDelimited(String source, LocalDate releaseDate) {
        List<List<String>> rows = parseDelimitedRows(source);
        if (rows.size() < 2) throw new IllegalArgumentException("CMS HCPCS ANWEB delimited member has no data rows.");
        Map<String,Integer> headers = new HashMap<>();
        for (int i = 0; i < rows.get(0).size(); i++)
            headers.put(normalizeHeader(rows.get(0).get(i)), i);

        int codeIndex = find(headers, CODE_HEADERS), longIndex = find(headers, LONG_HEADERS);
        if (codeIndex < 0 || longIndex < 0)
            throw new IllegalArgumentException("CMS HCPCS ANWEB header must include HCPCS_CD and HCPCS_LONG_DESC_TXT.");
        int shortIndex = find(headers, SHORT_HEADERS), recordIndex = find(headers, RECORD_HEADERS);
        int actionIndex = find(headers, ACTION_HEADERS), effectiveIndex = find(headers, EFFECTIVE_HEADERS);
        int terminationIndex = find(headers, TERMINATION_HEADERS);

        Map<String,CodeRow> unique = new LinkedHashMap<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            String code = cell(row, codeIndex).toUpperCase(Locale.ROOT);
            if (!supportedCode(code) || isAdaDentalCode(code) || !recordAllowed(cell(row, recordIndex))) continue;
            String actionDate = cell(row, effectiveIndex);
            String terminationDate = cell(row, terminationIndex);
            LocalDate effective = parseDate(actionDate, i + 1);
            LocalDate termination = parseDate(terminationDate, i + 1);
            boolean actionEffective = effective == null || !effective.isAfter(releaseDate);
            boolean deletionAction = isDeleted(cell(row, actionIndex));
            // A future-dated deletion does not deactivate a code before its effective date.
            boolean active = (deletionAction ? !actionEffective : actionEffective)
                    && (termination == null || !termination.isBefore(releaseDate));

            String longDescription = cell(row, longIndex);
            String shortDescription = cell(row, shortIndex);
            unique.putIfAbsent(code, new CodeRow(code, active, shortDescription, longDescription, i + 1));
        }
        return List.copyOf(unique.values());
    }

    /**
     * Legacy CMS ANWEB records: code(5), sequence(5), record ID(1),
     * long description(80), short description(28). IDs 3/7 start records;
     * 4/8 continue a long description.
     */
    private List<CodeRow> parseFixedWidth(String source) {
        Map<String,MutableCode> records = new LinkedHashMap<>();
        int lineNumber = 0;
        for (String line : source.split("\\R")) {
            lineNumber++;
            if (line.length() < 119) continue;
            String code = line.substring(0, 5).trim().toUpperCase(Locale.ROOT);
            String record = line.substring(10, 11);
            String description = line.substring(11, Math.min(91, line.length())).trim();
            String shortDescription = line.substring(91, Math.min(119, line.length())).trim();
            if (("3".equals(record) || "7".equals(record)) && supportedCode(code) && !isAdaDentalCode(code)) {
                records.put(code, new MutableCode(code, shortDescription, description, lineNumber));
            } else if (("4".equals(record) || "8".equals(record)) && records.containsKey(code) && !description.isBlank()) {
                MutableCode current = records.get(code);
                current.longDescription = (current.longDescription + " " + description).trim();
            }
        }
        List<CodeRow> result = new ArrayList<>();
        for (MutableCode row : records.values()) {
            result.add(new CodeRow(row.code, true, row.shortDescription, row.longDescription, row.line));
        }
        return List.copyOf(result);
    }

    private static boolean supportedCode(String code) {
        return code.matches("[A-HJ-NP-V][0-9]{4}|[A-Z0-9]{2}");
    }
    private static boolean isAdaDentalCode(String code) {
        return code.matches("D[0-9]{4}");
    }
    private static boolean recordAllowed(String record) {
        return record.isBlank() || "3".equals(record) || "7".equals(record);
    }
    private static boolean isDeleted(String action) {
        return Set.of("D", "DELETE", "DISCONTINUED", "T").contains(action.trim().toUpperCase(Locale.ROOT));
    }
    private static LocalDate parseDate(String value, int row) {
        if (value == null || value.isBlank()) return null;
        String digits = value.replaceAll("[^0-9]", "");
        if (digits.length() != 8 || digits.startsWith("0000"))
            throw new IllegalArgumentException("Invalid CMS HCPCS effective/termination date at ANWEB row " + row);
        try {
            return LocalDate.parse(digits, DateTimeFormatter.BASIC_ISO_DATE);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Invalid CMS HCPCS effective/termination date at ANWEB row " + row, ex);
        }
    }
    private static int find(Map<String,Integer> headers, Set<String> aliases) {
        for (String alias : aliases) if (headers.containsKey(alias)) return headers.get(alias);
        return -1;
    }
    private static String cell(List<String> row, int index) {
        return index < 0 || index >= row.size() ? "" : row.get(index).trim();
    }
    private static String normalizeHeader(String value) {
        return value.replace("\uFEFF", "").trim().toLowerCase(Locale.ROOT);
    }
    private static String csv(String value) {
        return "\"" + (value == null ? "" : value.replace("\"", "\"\"")) + "\"";
    }
    private static List<List<String>> parseDelimitedRows(String input) {
        String first = input.lines().filter(line -> !line.isBlank()).findFirst().orElse("");
        char delimiter = first.contains("\t") ? '\t' : ',';
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (ch == '"') {
                if (quoted && i + 1 < input.length() && input.charAt(i + 1) == '"') {
                    cell.append('"'); i++;
                } else quoted = !quoted;
            } else if ((ch == delimiter || ch == '\n' || ch == '\r') && !quoted) {
                row.add(cell.toString()); cell.setLength(0);
                if (ch == delimiter) continue;
                if (ch == '\r' && i + 1 < input.length() && input.charAt(i + 1) == '\n') i++;
                rows.add(row); row = new ArrayList<>();
            } else cell.append(ch);
        }
        if (quoted) throw new IllegalArgumentException("Malformed CMS HCPCS ANWEB delimited member.");
        if (cell.length() > 0 || !row.isEmpty()) { row.add(cell.toString()); rows.add(row); }
        return rows;
    }

    private record CodeRow(String code, boolean active, String shortDescription, String longDescription, int line) {}
    private static final class MutableCode {
        final String code, shortDescription;
        String longDescription;
        final int line;
        MutableCode(String code, String shortDescription, String longDescription, int line) {
            this.code = code; this.shortDescription = shortDescription; this.longDescription = longDescription; this.line = line;
        }
    }
}
