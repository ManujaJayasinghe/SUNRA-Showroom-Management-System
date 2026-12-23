package com.sunra.showroom.invoice.service;

import com.sunra.showroom.invoice.dto.DocumentDto;
import com.sunra.showroom.invoice.dto.DocumentSearchCriteria;
import com.sunra.showroom.invoice.dto.DocumentVerificationDto;
import com.sunra.showroom.invoice.dto.PageResponse;
import com.sunra.showroom.invoice.exception.DocumentIntegrityException;
import com.sunra.showroom.invoice.exception.DocumentNotFoundException;
import com.sunra.showroom.invoice.repository.DocumentRepository;
import com.sunra.showroom.invoice.storage.DocumentStorage;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * Document search, download and integrity checks.
 *
 * Least privilege: SALES users only ever see INVOICE documents (purchase
 * documents carry supplier costs, which sales staff may not see, matching the
 * app_sales MySQL account that has no access to purchase tables). Other
 * documents are reported as "not found" to them rather than "forbidden", so
 * their existence is not revealed.
 */
@Service
@RequiredArgsConstructor
public class DocumentService {

    private static final Set<String> TYPES = Set.of("INVOICE", "PURCHASE", "OTHER");
    private static final String SALES_VISIBLE_TYPE = "INVOICE";

    private final DocumentRepository documentRepository;
    private final DocumentStorage storage;

    public PageResponse<DocumentDto> search(DocumentSearchCriteria c, boolean isAdmin) {
        String type = c.type() == null || c.type().isBlank() ? null : c.type().trim().toUpperCase();
        if (type != null && !TYPES.contains(type)) {
            throw new IllegalArgumentException("Document type must be INVOICE, PURCHASE or OTHER");
        }
        if (!isAdmin) {
            if (type != null && !SALES_VISIBLE_TYPE.equals(type)) {
                return PageResponse.of(List.of(), c.page(), c.size(), 0);
            }
            type = SALES_VISIBLE_TYPE;
        }
        return documentRepository.search(new DocumentSearchCriteria(
                c.invoiceNo(), c.customer(), c.customerId(), type, c.from(), c.to(), c.page(), c.size()));
    }

    public DocumentDto get(int documentId, boolean isAdmin) {
        DocumentDto doc = documentRepository.findById(documentId)
                .orElseThrow(() -> new DocumentNotFoundException("Document " + documentId + " not found"));
        if (!isAdmin && !SALES_VISIBLE_TYPE.equals(doc.documentType())) {
            throw new DocumentNotFoundException("Document " + documentId + " not found");
        }
        return doc;
    }

    /**
     * Reads the file and checks it against the stored SHA-256 before returning
     * it. A missing or altered file is never served.
     */
    public DocumentContent open(int documentId, boolean isAdmin) {
        DocumentDto doc = get(documentId, isAdmin);
        if (!storage.exists(doc.filePath())) {
            throw new DocumentIntegrityException(
                    "The stored file of " + doc.fileName() + " is missing. Generate the PDF again.");
        }
        byte[] content = storage.read(doc.filePath());
        String actual = DocumentStorage.sha256Hex(content);
        if (!actual.equals(doc.checksumSha256())) {
            throw new DocumentIntegrityException(
                    doc.fileName() + " failed the integrity check: its SHA-256 does not match the stored checksum.");
        }
        return new DocumentContent(doc, content);
    }

    public DocumentVerificationDto verify(int documentId, boolean isAdmin) {
        DocumentDto doc = get(documentId, isAdmin);
        boolean exists = storage.exists(doc.filePath());
        String actual = exists ? storage.sha256Hex(doc.filePath()) : null;
        Long actualSize = exists ? storage.size(doc.filePath()) : null;
        boolean valid = exists
                && doc.checksumSha256().equals(actual)
                && doc.fileSizeBytes().equals(actualSize);
        return new DocumentVerificationDto(
                doc.documentId(), doc.fileName(), exists,
                doc.checksumSha256(), actual, doc.fileSizeBytes(), actualSize,
                valid, LocalDateTime.now());
    }

    /** True if the document's file exists and still matches its size and checksum. */
    public boolean isIntact(DocumentDto doc) {
        return storage.exists(doc.filePath())
                && storage.size(doc.filePath()) == doc.fileSizeBytes()
                && doc.checksumSha256().equals(storage.sha256Hex(doc.filePath()));
    }
}
