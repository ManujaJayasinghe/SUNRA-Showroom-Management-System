package com.sunra.showroom.invoice.exception;

/** Mapped to HTTP 404 by InvoiceExceptionHandler. */
public class InvoiceNotFoundException extends RuntimeException {
    public InvoiceNotFoundException(String message) {
        super(message);
    }
}
