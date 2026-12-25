package com.sunra.showroom.invoice.controller;

import com.sunra.showroom.invoice.dto.DocumentDto;
import com.sunra.showroom.invoice.dto.DocumentSearchCriteria;
import com.sunra.showroom.invoice.dto.DocumentVerificationDto;
import com.sunra.showroom.invoice.dto.PageResponse;
import com.sunra.showroom.invoice.service.DocumentService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/**
 * Document search, download and integrity check. ADMIN sees every document;
 * SALES only invoice documents (enforced in DocumentService).
 */
@RestController
@RequestMapping("/api/documents")
@PreAuthorize("hasAnyRole('ADMIN', 'SALES')")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentService documentService;

    @GetMapping
    public PageResponse<DocumentDto> search(
            @RequestParam(required = false) String invoiceNo,
            @RequestParam(required = false) String customer,
            @RequestParam(required = false) Integer customerId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {
        return documentService.search(
                new DocumentSearchCriteria(invoiceNo, customer, customerId, type, from, to,
                        Roles.page(page), Roles.size(size)),
                Roles.isAdmin(authentication));
    }

    @GetMapping("/{id:\\d+}")
    public DocumentDto get(@PathVariable int id, Authentication authentication) {
        return documentService.get(id, Roles.isAdmin(authentication));
    }

    /** Serves the file only if it still matches its stored SHA-256 (else 409). */
    @GetMapping("/{id:\\d+}/download")
    public ResponseEntity<byte[]> download(
            @PathVariable int id,
            @RequestParam(defaultValue = "false") boolean inline,
            Authentication authentication) {
        return FileResponses.file(documentService.open(id, Roles.isAdmin(authentication)), inline);
    }

    /** Re-hashes the stored file and compares it with the database. */
    @GetMapping("/{id:\\d+}/verify")
    public DocumentVerificationDto verify(@PathVariable int id, Authentication authentication) {
        return documentService.verify(id, Roles.isAdmin(authentication));
    }
}
