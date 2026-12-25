package com.sunra.showroom.invoice.dto;

import java.time.LocalDateTime;

/** Result of re-hashing a stored file and comparing it with the saved SHA-256. */
public record DocumentVerificationDto(
        Integer documentId,
        String fileName,
        boolean fileExists,
        String storedChecksum,
        String actualChecksum,
        Long storedSizeBytes,
        Long actualSizeBytes,
        boolean valid,
        LocalDateTime checkedAt
) {
}
