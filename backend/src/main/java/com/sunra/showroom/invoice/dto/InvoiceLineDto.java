package com.sunra.showroom.invoice.dto;

import java.math.BigDecimal;

/** One sale_item line, with the product details printed on the invoice. */
public record InvoiceLineDto(
        Integer productId,
        String modelCode,
        String productName,
        String colour,
        Integer warrantyMonths,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal
) {
}
