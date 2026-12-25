package com.sunra.showroom.invoice.exception;

/** Reading or writing the document folder failed. Mapped to HTTP 500. */
public class DocumentStorageException extends RuntimeException {
    public DocumentStorageException(String message, Throwable cause) {
        super(message, cause);
    }

    public DocumentStorageException(String message) {
        super(message);
    }
}
