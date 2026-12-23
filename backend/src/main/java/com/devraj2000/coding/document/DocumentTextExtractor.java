package com.devraj2000.coding.document;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Extracts text only. OCR is intentionally not simulated: image-only records
 * are marked UNSUPPORTED until an approved OCR provider is configured.
 */
@Component
public class DocumentTextExtractor {
    private static final int MAX_PDF_PAGES = 1_000;
    private static final int MAX_EXTRACTED_CHARACTERS = 5_000_000;
    private static final String DOCX =
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private final Tika tika = new Tika();

    public ExtractionResult extract(String contentType, byte[] content)
            throws IOException, TikaException {
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("Document content is empty.");
        }
        if ("application/pdf".equals(contentType)) {
            return extractPdf(content);
        }
        if (DOCX.equals(contentType)) {
            String text = tika.parseToString(new ByteArrayInputStream(content));
            String normalized = normalize(text);
            requireText(normalized);
            return new ExtractionResult(ExtractionStatus.COMPLETED, normalized, List.of());
        }
        return new ExtractionResult(ExtractionStatus.UNSUPPORTED, null, List.of());
    }

    private ExtractionResult extractPdf(byte[] content) throws IOException {
        List<String> pages = new ArrayList<>();
        StringBuilder combined = new StringBuilder();
        try (PDDocument document = Loader.loadPDF(content)) {
            int pageCount = document.getNumberOfPages();
            if (pageCount < 1 || pageCount > MAX_PDF_PAGES) {
                throw new IOException("PDF page count is outside the supported range.");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            for (int page = 1; page <= pageCount; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String pageText = normalize(stripper.getText(document));
                if (combined.length() + pageText.length() > MAX_EXTRACTED_CHARACTERS) {
                    throw new IOException("Extracted document text exceeds the allowed size.");
                }
                pages.add(pageText);
                if (!pageText.isBlank()) {
                    if (!combined.isEmpty()) combined.append('\n');
                    combined.append(pageText);
                }
            }
        }
        String text = combined.toString();
        requireText(text);
        return new ExtractionResult(ExtractionStatus.COMPLETED, text, List.copyOf(pages));
    }

    private static String normalize(String text) {
        if (text == null) return "";
        return text.replace("\u0000", "").replace("\r\n", "\n").replace('\r', '\n').trim();
    }

    private static void requireText(String text) throws IOException {
        if (text == null || text.isBlank()) {
            throw new IOException("No embedded text was found. OCR is required for this document.");
        }
        if (text.length() > MAX_EXTRACTED_CHARACTERS) {
            throw new IOException("Extracted document text exceeds the allowed size.");
        }
    }

    public enum ExtractionStatus { COMPLETED, UNSUPPORTED }

    public record ExtractionResult(ExtractionStatus status, String text, List<String> pages) {}
}
