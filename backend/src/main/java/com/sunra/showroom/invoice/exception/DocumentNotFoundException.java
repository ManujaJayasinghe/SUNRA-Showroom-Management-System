package com.sunra.showroom.invoice.exception;

/** Mapped to HTTP 404 by InvoiceExceptionHandler. */
public class DocumentNotFoundException extends RuntimeException {
    public DocumentNotFoundException(String message) {
        super(message);
    }
}
