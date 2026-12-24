package com.devraj2000.coding.coding.validation;

import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Parses CMS ICD-10-CM/PCS Order File fixed-width records.
 * Layout: order(1-5), blank(6), code(7-13), blank(14), valid flag(15),
 * blank(16), short title(17-76), blank(77), long title(78+).
 * Only valid-code records (flag 1) are imported; header records (flag 0) are excluded.
 */
@Component
public class CmsIcdOrderFileAdapter {
    private final CodeStructureValidator structure;

    public CmsIcdOrderFileAdapter(CodeStructureValidator structure) {
        this.structure = structure;
    }

    public byte[] toNormalizedCsv(InputStream input, CodeSystem system, String releaseVersion) {
        if (input == null || (system != CodeSystem.ICD10CM && system != CodeSystem.ICD10PCS))
            throw new IllegalArgumentException("A CMS ICD-10-CM or ICD-10-PCS order file is required.");
        String version = safe(releaseVersion);
        if (version.isBlank()) throw new IllegalArgumentException("CMS release version is required.");
        List<String> output = new ArrayList<>();
        output.add("code,active,billable,short_description,long_description,source_reference");
        int lineNumber = 0;
        int validCodes = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (line.isBlank()) continue;
                if (line.length() < 77 || line.length() > 400)
                    throw new IllegalArgumentException("Unexpected CMS order-file record length at line " + lineNumber);
                String order = line.substring(0, 5).trim();
                String code = line.substring(6, 13).trim().toUpperCase(java.util.Locale.ROOT);
                String validFlag = line.substring(14, 15);
                if (!order.matches("[0-9]{1,5}") || !line.substring(5,6).isBlank()
                        || !line.substring(13,14).isBlank() || !line.substring(15,16).isBlank()
                        || !line.substring(76,77).isBlank())
                    throw new IllegalArgumentException("CMS order-file column alignment error at line " + lineNumber);
                if ("0".equals(validFlag)) continue; // Category/header row, not a reportable code.
                if (!"1".equals(validFlag))
                    throw new IllegalArgumentException("Unknown CMS valid-code flag at line " + lineNumber);
                if (system == CodeSystem.ICD10CM && code.length() > 3)
                    code = code.substring(0,3) + "." + code.substring(3);
                if (!structure.isWellFormed(system, code))
                    throw new IllegalArgumentException("Malformed valid code in CMS order file at line " + lineNumber);
                String shortTitle = line.substring(16,76).trim();
                String source = "CMS:" + system.name() + ":" + version + ":ORDER:" + order;
                String longTitle = line.substring(77).trim();
                output.add(csv(code) + ",true,," + csv(shortTitle) + "," + csv(longTitle) + "," + csv(source));
                validCodes++;
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("Unable to read CMS order file.", ex);
        }
        if (validCodes == 0) throw new IllegalArgumentException("CMS order file contains no valid code records.");
        return String.join("\n", output).getBytes(StandardCharsets.UTF_8);
    }

    private static String csv(String value) {
        String safe = value == null ? "" : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    private static String safe(String value) {
        return value == null ? "" : value.replaceAll("[\\p{Cntrl}]", "").trim();
    }
}
