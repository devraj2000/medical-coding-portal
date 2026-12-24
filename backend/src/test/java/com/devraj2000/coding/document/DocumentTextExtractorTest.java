package com.devraj2000.coding.document;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicInteger;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriter;
import javax.imageio.IIOImage;
import javax.imageio.stream.ImageOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class DocumentTextExtractorTest {
    private final DocumentTextExtractor extractor = new DocumentTextExtractor();

    @Test
    void extractsPdfTextAndPreservesPageBoundaries() throws Exception {
        byte[] pdf = pdfWithPages("Clinical history", "Assessment and plan");
        DocumentTextExtractor.ExtractionResult result = extractor.extract("application/pdf", pdf);

        assertEquals(DocumentTextExtractor.ExtractionStatus.COMPLETED, result.status());
        assertEquals(2, result.pages().size());
        assertTrue(result.pages().get(0).contains("Clinical history"));
        assertTrue(result.pages().get(1).contains("Assessment and plan"));
        assertTrue(result.text().contains("Clinical history"));
        assertTrue(result.text().contains("Assessment and plan"));
    }

    @Test
    void doesNotClaimImagesWereOcrProcessed() throws Exception {
        DocumentTextExtractor.ExtractionResult result =
            extractor.extract("image/png", new byte[]{1, 2, 3});

        assertEquals(DocumentTextExtractor.ExtractionStatus.UNSUPPORTED, result.status());
        assertNull(result.text());
        assertTrue(result.pages().isEmpty());
    }

    @Test
    void rejectsImageOnlyPdfUntilOcrIsConfigured() throws Exception {
        byte[] pdf = pdfWithPages("", "");
        assertThrows(java.io.IOException.class,
            () -> extractor.extract("application/pdf", pdf));
    }


    @Test
    void usesConfiguredOcrForRasterImages() throws Exception {
        DocumentTextExtractor.OcrEngine fakeOcr = new DocumentTextExtractor.OcrEngine() {
            @Override public boolean enabled() { return true; }
            @Override public String recognize(byte[] pngBytes) { return "Patient history from OCR"; }
        };
        DocumentTextExtractor withOcr = new DocumentTextExtractor(fakeOcr, 200);
        DocumentTextExtractor.ExtractionResult result =
            withOcr.extract("image/png", pngImage());

        assertEquals(DocumentTextExtractor.ExtractionStatus.COMPLETED, result.status());
        assertTrue(result.text().contains("Patient history"));
        assertEquals(1, result.pages().size());
    }

    @Test
    void extractsEveryFrameFromMultiPageTiff() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        DocumentTextExtractor.OcrEngine fakeOcr = new DocumentTextExtractor.OcrEngine() {
            @Override public boolean enabled() { return true; }
            @Override public String recognize(byte[] pngBytes) {
                return "TIFF frame " + calls.incrementAndGet();
            }
        };
        DocumentTextExtractor withOcr = new DocumentTextExtractor(fakeOcr, 200);
        DocumentTextExtractor.ExtractionResult result =
            withOcr.extract("image/tiff", multiFrameTiff(3));

        assertEquals(DocumentTextExtractor.ExtractionStatus.COMPLETED, result.status());
        assertEquals(3, result.pages().size());
        assertEquals(3, calls.get());
        assertTrue(result.pages().get(0).contains("frame 1"));
        assertTrue(result.pages().get(2).contains("frame 3"));
    }

    @Test
    void usesOcrForImageOnlyPdfPages() throws Exception {
        DocumentTextExtractor.OcrEngine fakeOcr = new DocumentTextExtractor.OcrEngine() {
            @Override public boolean enabled() { return true; }
            @Override public String recognize(byte[] pngBytes) { return "Scanned assessment"; }
        };
        DocumentTextExtractor withOcr = new DocumentTextExtractor(fakeOcr, 150);
        DocumentTextExtractor.ExtractionResult result =
            withOcr.extract("application/pdf", pdfWithPages("", ""));

        assertEquals(DocumentTextExtractor.ExtractionStatus.COMPLETED, result.status());
        assertEquals(2, result.pages().size());
        assertTrue(result.pages().get(0).contains("Scanned assessment"));
        assertTrue(result.pages().get(1).contains("Scanned assessment"));
    }

    private static byte[] multiFrameTiff(int frameCount) throws Exception {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("TIFF");
        if (!writers.hasNext()) throw new IllegalStateException("JDK TIFF writer is unavailable.");
        ImageWriter writer = writers.next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
                writer.setOutput(output);
                writer.prepareWriteSequence(null);
                for (int i = 0; i < frameCount; i++) {
                    BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
                    writer.writeToSequence(new IIOImage(image, null, null), writer.getDefaultWriteParam());
                }
                writer.endWriteSequence();
            }
            return bytes.toByteArray();
        } finally {
            writer.dispose();
        }
    }

    private static byte[] pngImage() throws Exception {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }

    private static byte[] pdfWithPages(String... pageTexts) throws Exception {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (String text : pageTexts) {
                PDPage page = new PDPage();
                document.addPage(page);
                if (!text.isBlank()) {
                    try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                        stream.beginText();
                        stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        stream.newLineAtOffset(50, 700);
                        stream.showText(text);
                        stream.endText();
                    }
                }
            }
            document.save(output);
            return output.toByteArray();
        }
    }
}
