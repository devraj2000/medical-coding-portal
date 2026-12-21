package com.devraj2000.coding.document;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/** Private filesystem storage. Callers supply generated UUID keys, never user paths. */
@Component
public class SecureDocumentStorage {
    private final Path root;

    public SecureDocumentStorage(@Value("${app.storage-dir}") String configuredRoot) throws IOException {
        Path configured = Path.of(configuredRoot).toAbsolutePath().normalize();
        Files.createDirectories(configured);
        this.root = configured.toRealPath();
    }

    public String store(UUID documentId, byte[] content) throws IOException {
        String key = documentId.toString();
        Path target = resolve(key);
        Path temporary = Files.createTempFile(root, ".upload-", ".part");
        try {
            Files.write(temporary, content);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporary, target);
            }
            return key;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public void delete(String storageKey) throws IOException {
        Files.deleteIfExists(resolve(storageKey));
    }

    private Path resolve(String key) {
        UUID.fromString(key); // Reject traversal, separators and arbitrary filenames.
        Path target = root.resolve(key).normalize();
        if (!target.getParent().equals(root)) {
            throw new IllegalArgumentException("Invalid storage key");
        }
        return target;
    }
}
