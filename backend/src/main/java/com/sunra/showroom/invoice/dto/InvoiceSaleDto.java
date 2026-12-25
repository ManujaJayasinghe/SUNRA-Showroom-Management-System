package com.sunra.showroom.invoice.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Sale totals printed on the invoice. balanceDue = total - paid (never below zero). */
public record InvoiceSaleDto(
        Integer saleId,
        String saleNo,
        LocalDateTime saleDate,
        String soldByName,
        BigDecimal subtotal,
        BigDecimal discountAmount,
        BigDecimal totalAmount,
        BigDecimal paidAmount,
        BigDecimal balanceDue
) {
}
