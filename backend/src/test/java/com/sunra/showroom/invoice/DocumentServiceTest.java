package com.sunra.showroom.invoice;

import com.sunra.showroom.invoice.dto.DocumentDto;
import com.sunra.showroom.invoice.dto.DocumentSearchCriteria;
import com.sunra.showroom.invoice.dto.PageResponse;
import com.sunra.showroom.invoice.exception.DocumentIntegrityException;
import com.sunra.showroom.invoice.exception.DocumentNotFoundException;
import com.sunra.showroom.invoice.repository.DocumentRepository;
import com.sunra.showroom.invoice.service.DocumentContent;
import com.sunra.showroom.invoice.service.DocumentService;
import com.sunra.showroom.invoice.storage.DocumentStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DocumentServiceTest {

    @TempDir
    Path tmp;

    private DocumentRepository repository;
    private DocumentStorage storage;
    private DocumentService service;

    private final byte[] content = "%PDF-1.7 invoice".getBytes();
    private final String path = "invoices/2026/INV-2026-000123.pdf";

    @BeforeEach
    void setUp() {
        repository = mock(DocumentRepository.class);
        storage = new DocumentStorage(tmp.toString());
        service = new DocumentService(repository, storage);
        storage.store(path, content);
    }

    @Test
    @DisplayName("Serves an intact file")
    void opensIntactFile() {
        DocumentDto doc = InvoiceTestData.document(1, "INVOICE", path, DocumentStorage.sha256Hex(content), content.length);
        when(repository.findById(1)).thenReturn(Optional.of(doc));

        DocumentContent dc = service.open(1, false);

        assertThat(dc.content()).isEqualTo(content);
        assertThat(service.isIntact(doc)).isTrue();
        assertThat(service.verify(1, false).valid()).isTrue();
    }

    @Test
    @DisplayName("Refuses a file whose bytes changed after it was stored (SHA-256 mismatch)")
    void refusesTamperedFile() throws Exception {
        DocumentDto doc = InvoiceTestData.document(1, "INVOICE", path, DocumentStorage.sha256Hex(content), content.length);
        when(repository.findById(1)).thenReturn(Optional.of(doc));
        Files.writeString(tmp.resolve(path), "changed");

        assertThatThrownBy(() -> service.open(1, true))
                .isInstanceOf(DocumentIntegrityException.class)
                .hasMessageContaining("SHA-256");
        assertThat(service.isIntact(doc)).isFalse();
        assertThat(service.verify(1, true).valid()).isFalse();
    }

    @Test
    @DisplayName("Reports a missing file instead of serving nothing")
    void missingFile() {
        DocumentDto doc = InvoiceTestData.document(1, "INVOICE", "invoices/2026/gone.pdf", "a".repeat(64), 10);
        when(repository.findById(1)).thenReturn(Optional.of(doc));

        assertThatThrownBy(() -> service.open(1, true))
                .isInstanceOf(DocumentIntegrityException.class)
                .hasMessageContaining("missing");
        assertThat(service.verify(1, true).fileExists()).isFalse();
    }

    @Test
    @DisplayName("Sales users cannot see purchase documents (404, not 403)")
    void salesCannotSeePurchaseDocument() {
        DocumentDto purchaseDoc = InvoiceTestData.document(5, "PURCHASE", "purchases/p.pdf", "b".repeat(64), 10);
        when(repository.findById(5)).thenReturn(Optional.of(purchaseDoc));

        assertThatThrownBy(() -> service.get(5, false)).isInstanceOf(DocumentNotFoundException.class);
        assertThat(service.get(5, true)).isEqualTo(purchaseDoc);
    }

    @Test
    @DisplayName("Search: sales users are limited to INVOICE documents; asking for PURCHASE returns nothing")
    void salesSearchIsLimitedToInvoices() {
        when(repository.search(any())).thenReturn(PageResponse.of(List.of(), 0, 20, 0));

        service.search(new DocumentSearchCriteria(null, null, null, null, null, null, 0, 20), false);
        ArgumentCaptor<DocumentSearchCriteria> captor = ArgumentCaptor.forClass(DocumentSearchCriteria.class);
        verify(repository).search(captor.capture());
        assertThat(captor.getValue().type()).isEqualTo("INVOICE");

        PageResponse<DocumentDto> none = service.search(
                new DocumentSearchCriteria(null, null, null, "purchase", null, null, 0, 20), false);
        assertThat(none.totalElements()).isZero();
        verifyNoMoreInteractions(repository);
    }

    @Test
    @DisplayName("Search: unknown document type is a 400-style error")
    void rejectsUnknownType() {
        assertThatThrownBy(() -> service.search(
                new DocumentSearchCriteria(null, null, null, "RECEIPT", null, null, 0, 20), true))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
