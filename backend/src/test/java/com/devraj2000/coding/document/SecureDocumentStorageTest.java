package com.devraj2000.coding.document;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class SecureDocumentStorageTest {
    @TempDir Path directory;
    private SecureDocumentStorage storage() throws Exception {
        return new SecureDocumentStorage(directory.toString(),
            Base64.getEncoder().encodeToString(new byte[32]));
    }
    @Test
    void encryptsAtRestAndCanReadBackOriginalBytes() throws Exception {
        SecureDocumentStorage storage = storage();
        UUID id = UUID.randomUUID();
        byte[] content = "synthetic-test-document".getBytes();
        String key = storage.store(id, content);
        byte[] stored = Files.readAllBytes(directory.resolve(key));
        assertNotEquals(new String(content), new String(stored));
        assertArrayEquals(content, storage.read(id));
        storage.delete(key);
        assertFalse(Files.exists(directory.resolve(key)));
    }
    @Test
    void ciphertextCannotBeMovedToAnotherDocumentKey() throws Exception {
        SecureDocumentStorage storage = storage();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        storage.store(first, "first".getBytes());
        storage.store(second, "second".getBytes());
        byte[] firstCiphertext = Files.readAllBytes(directory.resolve(first.toString()));
        byte[] secondCiphertext = Files.readAllBytes(directory.resolve(second.toString()));
        Files.write(directory.resolve(first.toString()), secondCiphertext);
        Files.write(directory.resolve(second.toString()), firstCiphertext);
        assertThrows(IllegalStateException.class, () -> storage.read(first));
        assertThrows(IllegalStateException.class, () -> storage.read(second));
    }

    @Test
    void rejectsPathTraversalKeys() throws Exception {
        SecureDocumentStorage storage = storage();
        assertThrows(IllegalArgumentException.class,
            () -> storage.delete("../../outside-file"));
    }
    @Test
    void refusesUploadsWhenEncryptionKeyIsNotConfigured() throws Exception {
        SecureDocumentStorage storage = new SecureDocumentStorage(directory.toString(), "");
        assertThrows(IllegalStateException.class,
            () -> storage.store(UUID.randomUUID(), new byte[]{1}));
    }
}
