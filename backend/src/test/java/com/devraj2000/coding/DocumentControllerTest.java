package com.devraj2000.coding;

import com.devraj2000.coding.document.DocumentService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class DocumentControllerTest {
    @Test
    void delegatesUploadWithEncounterScope() throws Exception {
        DocumentService service = mock(DocumentService.class);
        DocumentController controller = new DocumentController(service);
        UUID encounterId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile(
            "file", "sample.pdf", "application/pdf", new byte[]{1, 2, 3});
        DocumentService.DocumentMetadata expected = new DocumentService.DocumentMetadata(
            UUID.randomUUID(), "sample.pdf", "application/pdf", 3,
            "abc", "QUARANTINED", encounterId, null, "PENDING", null);
        when(service.upload(encounterId, file)).thenReturn(expected);

        assertEquals(expected, controller.upload(encounterId, file));
        verify(service).upload(encounterId, file);
    }
}
