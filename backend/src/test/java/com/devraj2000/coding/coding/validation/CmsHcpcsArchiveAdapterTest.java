package com.devraj2000.coding.coding.validation;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class CmsHcpcsArchiveAdapterTest {
    private final CmsHcpcsArchiveAdapter adapter = new CmsHcpcsArchiveAdapter();

    @Test
    void readsCmsAnwebCsvAndAppliesReleaseDatesAndActionStatus() throws Exception {
        String anweb = """
                HCPCS_CD,HCPCS_REC_IDENT_CD,HCPCS_ACTN_CD,HCPCS_ACTN_EFCTV_DT,HCPCS_TERM_DT,HCPCS_LONG_DESC_TXT,HCPCS_SHRT_DESC_TXT
                A0428,3,N,20270101,,Basic life support,Ambulance BLS
                A0429,3,D,20270101,,Advanced life support,Ambulance ALS
                A0430,3,N,20270401,,Future service,Future code
                A0431,3,D,20270401,,Future deletion,Future deleted
                B1,7,N,20270101,,New modifier,Modifier B1
                D0120,3,N,20270101,,Dental description,Dental short
                """;
        byte[] csv = adapter.toNormalizedCsv(zip("HCPC2027_JAN_ANWEB.txt", anweb),
                "hcpc2027_jan_anweb_v3.zip", LocalDate.of(2027, 1, 1));
        String normalized = new String(csv, StandardCharsets.UTF_8);

        assertTrue(normalized.contains("\"A0428\",true,true,\"Ambulance BLS\",\"Basic life support\""));
        assertTrue(normalized.contains("\"A0429\",false"));
        assertTrue(normalized.contains("\"A0430\",false"));
        assertTrue(normalized.contains("\"A0431\",true"));
        assertTrue(normalized.contains("\"B1\",true"));
        assertFalse(normalized.contains("D0120"));
        assertTrue(normalized.contains("CMS:HCPCS:hcpc2027_jan_anweb_v3.zip"));
    }

    @Test
    void readsLegacyFixedWidthAnwebRecordAndContinuation() throws Exception {
        String first = String.format("%-5s%-5s%s%-80s%-28s", "A0428", "00100", "3",
                "Basic life support, emergency transport", "Ambulance BLS");
        String continuation = String.format("%-5s%-5s%s%-80s%-28s", "A0428", "00100", "4",
                "additional long description text", "");
        byte[] csv = adapter.toNormalizedCsv(zip("HCPC2027_JAN_ANWEB.txt", first + "\n" + continuation),
                "hcpcs.zip", LocalDate.of(2027, 1, 1));
        String normalized = new String(csv, StandardCharsets.UTF_8);

        assertTrue(normalized.contains("\"A0428\",true"));
        assertTrue(normalized.contains("Basic life support, emergency transport additional long description text"));
    }

    @Test
    void rejectsArchiveWithoutAnwebMember() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> adapter.toNormalizedCsv(
                zip("HCPCS_TXN_REPORT.txt", "not the code catalogue"), "wrong.zip", LocalDate.of(2027, 1, 1)));
    }

    private static byte[] zip(String name, String content) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(content.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }
}
