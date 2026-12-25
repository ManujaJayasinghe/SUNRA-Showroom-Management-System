package com.sunra.showroom.invoice.storage;

import com.sunra.showroom.invoice.exception.DocumentStorageException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Stores generated documents as files under app.documents.storage-dir.
 *
 * The database only keeps the path relative to that folder (document.file_path),
 * so the folder can be moved without touching the data. Every path is checked to
 * stay inside the folder, and files are never overwritten: a stored file is what
 * its SHA-256 in the document table describes.
 */
@Slf4j
@Component
public class DocumentStorage {

    private static final HexFormat HEX = HexFormat.of();

    private final Path root;

    public DocumentStorage(@Value("${app.documents.storage-dir:storage/documents}") String storageDir) {
        this.root = Paths.get(storageDir).toAbsolutePath().normalize();
        log.info("Document storage folder: {}", root);
    }

    public Path getRoot() {
        return root;
    }

    /**
     * Writes a new file. Fails if the file already exists (CREATE_NEW), so an
     * existing document can never be replaced. The data is flushed to disk
     * before returning; a half-written file is removed.
     */
    public void store(String relativePath, byte[] content) {
        Path target = resolve(relativePath);
        try {
            Files.createDirectories(target.getParent());
        } catch (IOException e) {
            throw new DocumentStorageException("Could not create document folder", e);
        }

        try (FileChannel channel = FileChannel.open(target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            ByteBuffer buffer = ByteBuffer.wrap(content);
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            channel.force(true);
        } catch (FileAlreadyExistsException e) {
            throw new DocumentStorageException("A document already exists at " + relativePath, e);
        } catch (IOException e) {
            deleteQuietly(relativePath);
            throw new DocumentStorageException("Could not write document " + relativePath, e);
        }
    }

    public boolean exists(String relativePath) {
        return Files.isRegularFile(resolve(relativePath));
    }

    public byte[] read(String relativePath) {
        try {
            return Files.readAllBytes(resolve(relativePath));
        } catch (IOException e) {
            throw new DocumentStorageException("Could not read document " + relativePath, e);
        }
    }

    public long size(String relativePath) {
        try {
            return Files.size(resolve(relativePath));
        } catch (IOException e) {
            throw new DocumentStorageException("Could not read document " + relativePath, e);
        }
    }

    /** SHA-256 of a stored file, read in chunks. */
    public String sha256Hex(String relativePath) {
        MessageDigest digest = newSha256();
        try (InputStream in = Files.newInputStream(resolve(relativePath))) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                digest.update(buf, 0, n);
            }
        } catch (IOException e) {
            throw new DocumentStorageException("Could not read document " + relativePath, e);
        }
        return HEX.formatHex(digest.digest());
    }

    public void deleteQuietly(String relativePath) {
        try {
            Files.deleteIfExists(resolve(relativePath));
        } catch (IOException | RuntimeException e) {
            log.warn("Could not delete document file {}", relativePath, e);
        }
    }

    /**
     * Turns a stored relative path into a path inside the storage folder.
     * Rejects absolute paths and anything that would leave the folder (../).
     */
    public Path resolve(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new DocumentStorageException("Document path is empty");
        }
        if (relativePath.startsWith("/") || relativePath.contains("\\") || relativePath.contains("..")) {
            throw new DocumentStorageException("Invalid document path");
        }
        Path resolved = root.resolve(relativePath).normalize();
        if (!resolved.startsWith(root) || resolved.equals(root)) {
            throw new DocumentStorageException("Invalid document path");
        }
        return resolved;
    }

    /** Lowercase hex SHA-256, the format stored in document.checksum_sha256. */
    public static String sha256Hex(byte[] content) {
        return HEX.formatHex(newSha256().digest(content));
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
