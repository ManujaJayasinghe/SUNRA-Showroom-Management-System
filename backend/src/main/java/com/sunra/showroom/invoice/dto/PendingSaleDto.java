package com.sunra.showroom.invoice.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** A completed sale that has no invoice yet (from v_sale_pending_invoice). */
public record PendingSaleDto(
        Integer saleId,
        String saleNo,
        LocalDateTime saleDate,
        BigDecimal totalAmount,
        Integer customerId,
        String customerName,
        String customerPhone
) {
}
