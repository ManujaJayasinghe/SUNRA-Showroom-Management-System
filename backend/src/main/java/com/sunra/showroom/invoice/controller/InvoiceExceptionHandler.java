package com.sunra.showroom.invoice.controller;

import com.sunra.showroom.common.exception.ApiError;
import com.sunra.showroom.invoice.exception.DocumentIntegrityException;
import com.sunra.showroom.invoice.exception.DocumentNotFoundException;
import com.sunra.showroom.invoice.exception.DocumentStorageException;
import com.sunra.showroom.invoice.exception.InvoiceNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Part 8's own error mapping, limited to the invoice package so the shared
 * GlobalExceptionHandler (Part 1) is untouched. Anything not handled here
 * (validation, SIGNAL 45000 -> 400, access denied ...) falls through to it.
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "com.sunra.showroom.invoice")
public class InvoiceExceptionHandler {

    @ExceptionHandler({InvoiceNotFoundException.class, DocumentNotFoundException.class})
    public ResponseEntity<ApiError> notFound(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError.of(404, "Not found", ex.getMessage()));
    }

    @ExceptionHandler(DocumentIntegrityException.class)
    public ResponseEntity<ApiError> integrity(DocumentIntegrityException ex) {
        log.warn("Document integrity check failed: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.of(409, "Document integrity check failed", ex.getMessage()));
    }

    @ExceptionHandler(DocumentStorageException.class)
    public ResponseEntity<ApiError> storage(DocumentStorageException ex) {
        log.error("Document storage error", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiError.of(500, "Document storage error", ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> badParameter(MethodArgumentTypeMismatchException ex) {
        return ResponseEntity.badRequest()
                .body(ApiError.of(400, "Bad request", "Invalid value for '" + ex.getName() + "'"));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> unreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest().body(ApiError.of(400, "Bad request", "Request body is not valid JSON"));
    }
}
