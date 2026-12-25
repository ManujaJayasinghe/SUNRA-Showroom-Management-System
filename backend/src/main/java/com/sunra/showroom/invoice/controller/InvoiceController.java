package com.sunra.showroom.invoice.controller;

import com.sunra.showroom.auth.security.SecurityUtils;
import com.sunra.showroom.invoice.dto.*;
import com.sunra.showroom.invoice.service.InvoiceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Invoices: list/search, view, generate for a sale, (re)create and download the PDF.
 * ADMIN and SALES only (role matrix: /api/invoices/**).
 */
@RestController
@RequestMapping("/api/invoices")
@PreAuthorize("hasAnyRole('ADMIN', 'SALES')")
@RequiredArgsConstructor
public class InvoiceController {

    private final InvoiceService invoiceService;

    @GetMapping
    public PageResponse<InvoiceSummaryDto> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer customerId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return invoiceService.search(new InvoiceSearchCriteria(
                q, status, customerId, from, to, Roles.page(page), Roles.size(size)));
    }

    /** Completed sales that still need an invoice. */
    @GetMapping("/pending-sales")
    public List<PendingSaleDto> pendingSales(@RequestParam(defaultValue = "50") int limit) {
        return invoiceService.pendingSales(Roles.size(limit));
    }

    @GetMapping("/{id:\\d+}")
    public InvoiceDetailDto get(@PathVariable int id) {
        return invoiceService.getDetail(id);
    }

    /**
     * Generates the invoice (and PDF) for a sale. 201 when a new invoice number
     * was issued, 200 when the sale already had an invoice.
     */
    @PostMapping
    public ResponseEntity<GenerateInvoiceResult> generate(@Valid @RequestBody GenerateInvoiceRequest request) {
        GenerateInvoiceResult result = invoiceService.generateForSale(
                request.saleId(), SecurityUtils.getCurrentUserId());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result);
    }

    /** Makes sure the invoice has an intact PDF (creates a new one if missing or altered). */
    @PostMapping("/{id:\\d+}/pdf")
    public DocumentDto ensurePdf(@PathVariable int id) {
        return invoiceService.ensurePdf(id, SecurityUtils.getCurrentUserId());
    }

    /** Downloads the latest PDF after checking its SHA-256. */
    @GetMapping("/{id:\\d+}/pdf")
    public ResponseEntity<byte[]> downloadPdf(
            @PathVariable int id,
            @RequestParam(defaultValue = "false") boolean inline,
            Authentication authentication) {
        return FileResponses.file(invoiceService.latestPdf(id, Roles.isAdmin(authentication)), inline);
    }
}
