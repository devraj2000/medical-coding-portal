package com.devraj2000.coding.document;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Extracts embedded text first and invokes configured Tesseract OCR only as a fallback. */
@Component
public class DocumentTextExtractor {
    private static final int MAX_PDF_PAGES = 1_000;
    private static final int MAX_EXTRACTED_CHARACTERS = 5_000_000;
    private static final String DOCX =
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private final Tika tika = new Tika();
    private final OcrEngine ocr;
    private final int ocrDpi;

    public interface OcrEngine {
        boolean enabled();
        String recognize(byte[] pngBytes) throws IOException;
    }

    public DocumentTextExtractor() {
        this(null, 200);
    }

    @Autowired
    public DocumentTextExtractor(OcrEngine ocr,
            @org.springframework.beans.factory.annotation.Value(
                "${app.document-extraction.ocr.dpi:200}") int ocrDpi) {
        this.ocr = ocr;
        this.ocrDpi = Math.max(100, Math.min(ocrDpi, 300));
    }

    public ExtractionResult extract(String contentType, byte[] content)
            throws IOException, TikaException {
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("Document content is empty.");
        }
        if ("application/pdf".equals(contentType)) return extractPdf(content);
        if (DOCX.equals(contentType)) {
            String text = normalize(tika.parseToString(new ByteArrayInputStream(content)));
            requireText(text);
            return new ExtractionResult(ExtractionStatus.COMPLETED, text, List.of());
        }
        if (isRasterImage(contentType)) return extractImage(content);
        return new ExtractionResult(ExtractionStatus.UNSUPPORTED, null, List.of());
    }

    private ExtractionResult extractImage(byte[] content) throws IOException {
        if (!ocrEnabled()) return new ExtractionResult(ExtractionStatus.UNSUPPORTED, null, List.of());

        List<String> pages = new ArrayList<>();
        StringBuilder combined = new StringBuilder();
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            if (input == null) throw new IOException("Image format could not be decoded.");
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Image format could not be decoded.");

            ImageReader reader = readers.next();
            try {
                reader.setInput(input, false, true);
                int frameCount = reader.getNumImages(true);
                if (frameCount < 1 || frameCount > MAX_PDF_PAGES) {
                    throw new IOException("Image frame count is outside the supported range.");
                }
                for (int frame = 0; frame < frameCount; frame++) {
                    BufferedImage image = reader.read(frame);
                    if (image == null) throw new IOException("An image frame could not be decoded.");
                    String pageText = normalize(ocr.recognize(toPng(image)));
                    if (pageText.isBlank()) {
                        throw new IOException("OCR did not produce readable text for every image frame.");
                    }
                    if (combined.length() + pageText.length() > MAX_EXTRACTED_CHARACTERS) {
                        throw new IOException("Extracted document text exceeds the allowed size.");
                    }
                    pages.add(pageText);
                    if (!combined.isEmpty()) combined.append('\\n');
                    combined.append(pageText);
                }
            } finally {
                reader.dispose();
            }
        }
        String text = combined.toString();
        requireText(text);
        return new ExtractionResult(ExtractionStatus.COMPLETED, text, List.copyOf(pages));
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
            PDFRenderer renderer = ocrEnabled() ? new PDFRenderer(document) : null;
            for (int page = 1; page <= pageCount; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String pageText = normalize(stripper.getText(document));
                if (pageText.isBlank()) {
                    if (!ocrEnabled()) {
                        throw new IOException("A page has no embedded text. OCR is required for this document.");
                    }
                    BufferedImage rendered = renderer.renderImageWithDPI(page - 1, ocrDpi);
                    pageText = normalize(ocr.recognize(toPng(rendered)));
                }
                if (pageText.isBlank()) {
                    throw new IOException("OCR did not produce readable text for every page.");
                }
                if (combined.length() + pageText.length() > MAX_EXTRACTED_CHARACTERS) {
                    throw new IOException("Extracted document text exceeds the allowed size.");
                }
                pages.add(pageText);
                if (!combined.isEmpty()) combined.append('\n');
                combined.append(pageText);
            }
        }
        String text = combined.toString();
        requireText(text);
        return new ExtractionResult(ExtractionStatus.COMPLETED, text, List.copyOf(pages));
    }

    private boolean ocrEnabled() {
        return ocr != null && ocr.enabled();
    }

    private static boolean isRasterImage(String contentType) {
        return "image/png".equals(contentType) || "image/jpeg".equals(contentType)
            || "image/tiff".equals(contentType);
    }

    private static byte[] toPng(BufferedImage image) throws IOException {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (!ImageIO.write(image, "png", output)) {
                throw new IOException("Unable to prepare image for OCR.");
            }
            return output.toByteArray();
        }
    }

    private static String normalize(String text) {
        if (text == null) return "";
        return text.replace("\u0000", "").replace("\r\n", "\n").replace('\r', '\n').trim();
    }

    private static void requireText(String text) throws IOException {
        if (text == null || text.isBlank()) {
            throw new IOException("No readable text was found. Verify the source document or OCR quality.");
        }
        if (text.length() > MAX_EXTRACTED_CHARACTERS) {
            throw new IOException("Extracted document text exceeds the allowed size.");
        }
    }

    public enum ExtractionStatus { COMPLETED, UNSUPPORTED }
    public record ExtractionResult(ExtractionStatus status, String text, List<String> pages) {}
}
