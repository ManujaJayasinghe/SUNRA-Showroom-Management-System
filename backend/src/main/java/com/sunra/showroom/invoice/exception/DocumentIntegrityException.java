package com.sunra.showroom.invoice.exception;

/**
 * The file on disk is missing or its SHA-256 no longer matches the value stored
 * in the document table. Mapped to HTTP 409: the file is not served.
 */
public class DocumentIntegrityException extends RuntimeException {
    public DocumentIntegrityException(String message) {
        super(message);
    }
}
