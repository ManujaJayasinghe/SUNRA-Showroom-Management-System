package com.sunra.showroom.invoice.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** One row of the invoice list (from v_invoice_summary). */
public record InvoiceSummaryDto(
        Integer invoiceId,
        String invoiceNo,
        LocalDateTime issuedAt,
        BigDecimal totalAmount,
        BigDecimal paidAmount,
        String status,
        Integer saleId,
        String saleNo,
        LocalDateTime saleDate,
        Integer customerId,
        String customerName,
        String customerNic,
        String customerPhone,
        Integer latestDocumentId
) {
}
