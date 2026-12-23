package com.sunra.showroom.invoice.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record InvoicePaymentDto(
        Integer paymentId,
        String paymentMethod,
        BigDecimal amount,
        String referenceNo,
        LocalDateTime paidAt
) {
}
