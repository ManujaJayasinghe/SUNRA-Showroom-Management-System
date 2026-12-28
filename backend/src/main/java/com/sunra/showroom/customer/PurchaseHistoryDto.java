package com.sunra.showroom.customer;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PurchaseHistoryDto(

    long saleId,
    String saleNo,
    LocalDateTime saleDate,
    long saleItemId,
    long productId,
    String modelCode,
    String productName,
    int quantity,
    BigDecimal unitPrice,
    BigDecimal lineTotal,
    BigDecimal totalAmount,
    String status

) {}