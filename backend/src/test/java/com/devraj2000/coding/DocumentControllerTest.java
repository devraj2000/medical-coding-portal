package com.devraj2000.coding;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

class DocumentControllerTest {

    @TempDir
    Path temporaryDirectory;

    private DocumentController controller;

    @BeforeEach
    void setUp() {
        controller = new DocumentController();
        controller.storage = temporaryDirectory.toString();
        controller.apiKey = "";
        controller.model = "test-model";
    }

    @Test
    void uploadsSupportedPngAndReturnsDocumentMetadata() throws Exception {
        byte[] png = Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/p7sAAAAASUVORK5CYII=");
        MockMultipartFile file = new MockMultipartFile(
                "file", "sample.png", "image/png", png);

        Map<String, Object> result = controller.upload(file);

        assertNotNull(result.get("id"));
        assertEquals("sample.png", result.get("filename"));
        assertEquals("OCR_REQUIRED", result.get("status"));
        assertTrue(Files.list(temporaryDirectory).findAny().isPresent());
        assertEquals("OCR_REQUIRED", controller.get(result.get("id").toString()).get("status"));
    }

    @Test
    void rejectsEmptyUpload() {
        MockMultipartFile file = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);

        assertThrows(IllegalArgumentException.class, () -> controller.upload(file));
    }

    @Test
    void rejectsUnsupportedFileType() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "not a medical document".getBytes());

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class, () -> controller.upload(file));
        assertTrue(error.getMessage().contains("Unsupported file type"));
    }

    @Test
    void returnsNotFoundForUnknownDocumentId() {
        assertThrows(java.util.NoSuchElementException.class,
                () -> controller.get("missing-document"));
    }
}
