package com.devraj2000.coding.document;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.SecureRandom;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

/** AES-256-GCM encrypted private filesystem storage using generated UUID keys. */
@Component
public class SecureDocumentStorage {
    private static final byte[] MAGIC = new byte[]{'M', 'C', 'D', '1'};
    private static final int NONCE_LENGTH = 12;
    private final Path root;
    private final byte[] encryptionKey;
    private final SecureRandom random = new SecureRandom();

    public SecureDocumentStorage(
            @Value("${app.storage-dir}") String configuredRoot,
            @Value("${app.storage-encryption-key:}") String encodedKey) throws IOException {
        Path configured = Path.of(configuredRoot).toAbsolutePath().normalize();
        Files.createDirectories(configured);
        this.root = configured.toRealPath();
        this.encryptionKey = decodeKey(encodedKey);
        try {
            Files.setPosixFilePermissions(root, Set.of(
                PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.OWNER_EXECUTE));
        } catch (UnsupportedOperationException ignored) {
            // Windows uses the inherited NTFS ACL on the private storage directory.
        }
    }

    String store(UUID documentId, byte[] content) throws IOException {
        String key = documentId.toString();
        Path target = resolve(key);
        byte[] encrypted = encrypt(documentId, content);
        Path temporary = Files.createTempFile(root, ".upload-", ".part");
        try {
            Files.write(temporary, encrypted);
            try {
                Files.setPosixFilePermissions(temporary, Set.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
            } catch (UnsupportedOperationException ignored) {
                // Temporary files inherit the private directory's NTFS ACL on Windows.
            }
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

    byte[] read(UUID documentId) throws IOException {
        return decrypt(documentId, Files.readAllBytes(resolve(documentId.toString())));
    }

    void delete(String storageKey) throws IOException {
        Files.deleteIfExists(resolve(storageKey));
    }

    private byte[] encrypt(UUID documentId, byte[] plaintext) {
        try {
            byte[] nonce = new byte[NONCE_LENGTH];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(requireKey(), "AES"),
                new GCMParameterSpec(128, nonce));
            cipher.updateAAD(documentId.toString().getBytes(StandardCharsets.UTF_8));
            byte[] ciphertext = cipher.doFinal(plaintext);
            return ByteBuffer.allocate(MAGIC.length + nonce.length + ciphertext.length)
                .put(MAGIC).put(nonce).put(ciphertext).array();
        } catch (Exception ex) {
            throw new IllegalStateException("Document encryption failed.", ex);
        }
    }

    private byte[] decrypt(UUID documentId, byte[] stored) {
        try {
            if (stored.length < MAGIC.length + NONCE_LENGTH + 16) {
                throw new IllegalArgumentException("Invalid encrypted document.");
            }
            ByteBuffer buffer = ByteBuffer.wrap(stored);
            byte[] magic = new byte[MAGIC.length];
            buffer.get(magic);
            if (!java.util.Arrays.equals(MAGIC, magic)) {
                throw new IllegalArgumentException("Unsupported encrypted document format.");
            }
            byte[] nonce = new byte[NONCE_LENGTH];
            buffer.get(nonce);
            byte[] ciphertext = new byte[buffer.remaining()];
            buffer.get(ciphertext);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(requireKey(), "AES"),
                new GCMParameterSpec(128, nonce));
            cipher.updateAAD(documentId.toString().getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(ciphertext);
        } catch (Exception ex) {
            throw new IllegalStateException("Document decryption failed.", ex);
        }
    }

    private byte[] requireKey() {
        if (encryptionKey == null) {
            throw new IllegalStateException(
                "Set DOCUMENT_STORAGE_ENCRYPTION_KEY to a base64-encoded 32-byte key before accepting uploads.");
        }
        return encryptionKey;
    }

    private static byte[] decodeKey(String encoded) {
        if (encoded == null || encoded.isBlank()) return null;
        try {
            byte[] key = Base64.getDecoder().decode(encoded);
            if (key.length != 32) throw new IllegalArgumentException();
            return key;
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(
                "DOCUMENT_STORAGE_ENCRYPTION_KEY must be base64-encoded 32-byte AES-256 key.", ex);
        }
    }

    private Path resolve(String key) {
        UUID.fromString(key);
        Path target = root.resolve(key).normalize();
        if (!target.getParent().equals(root)) {
            throw new IllegalArgumentException("Invalid storage key");
        }
        return target;
    }
}
