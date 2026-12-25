package com.sunra.showroom.invoice.dto;

import java.time.LocalDateTime;

/**
 * A stored document reference (from v_document_search). filePath is relative
 * to the backend's document folder; the absolute location is never exposed.
 */
public record DocumentDto(
        Integer documentId,
        String documentType,
        Integer invoiceId,
        String invoiceNo,
        String invoiceStatus,
        Integer purchaseId,
        String purchaseNo,
        Integer customerId,
        String customerName,
        String fileName,
        String filePath,
        String mimeType,
        Long fileSizeBytes,
        String checksumSha256,
        String uploadedByName,
        LocalDateTime createdAt
) {
}
