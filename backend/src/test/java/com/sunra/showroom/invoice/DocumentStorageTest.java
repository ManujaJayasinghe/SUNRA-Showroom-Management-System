package com.sunra.showroom.invoice;

import com.sunra.showroom.invoice.exception.DocumentStorageException;
import com.sunra.showroom.invoice.storage.DocumentStorage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentStorageTest {

    @TempDir
    Path tmp;

    @Test
    @DisplayName("SHA-256 is lowercase hex and matches the standard test vector for 'abc'")
    void sha256KnownVector() {
        assertThat(DocumentStorage.sha256Hex("abc".getBytes(StandardCharsets.US_ASCII)))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    @DisplayName("Stores a file inside the folder, and file hash equals in-memory hash")
    void storeAndHash() throws Exception {
        DocumentStorage storage = new DocumentStorage(tmp.toString());
        byte[] content = "%PDF-test".getBytes(StandardCharsets.US_ASCII);

        storage.store("invoices/2026/INV-2026-000001.pdf", content);

        Path file = tmp.resolve("invoices/2026/INV-2026-000001.pdf");
        assertThat(Files.readAllBytes(file)).isEqualTo(content);
        assertThat(storage.sha256Hex("invoices/2026/INV-2026-000001.pdf"))
                .isEqualTo(DocumentStorage.sha256Hex(content));
        assertThat(storage.size("invoices/2026/INV-2026-000001.pdf")).isEqualTo(content.length);
    }

    @Test
    @DisplayName("Never overwrites an existing document")
    void refusesOverwrite() throws Exception {
        DocumentStorage storage = new DocumentStorage(tmp.toString());
        storage.store("a/x.pdf", new byte[]{1, 2, 3});

        assertThatThrownBy(() -> storage.store("a/x.pdf", new byte[]{9}))
                .isInstanceOf(DocumentStorageException.class)
                .hasMessageContaining("already exists");
        assertThat(Files.readAllBytes(tmp.resolve("a/x.pdf"))).containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("Rejects paths that are absolute or leave the storage folder")
    void rejectsPathTraversal() {
        DocumentStorage storage = new DocumentStorage(tmp.toString());
        for (String bad : new String[]{"../secret.pdf", "a/../../b.pdf", "/etc/passwd", "a\\b.pdf", "", " "}) {
            assertThatThrownBy(() -> storage.resolve(bad))
                    .as(bad)
                    .isInstanceOf(DocumentStorageException.class);
        }
    }
}
