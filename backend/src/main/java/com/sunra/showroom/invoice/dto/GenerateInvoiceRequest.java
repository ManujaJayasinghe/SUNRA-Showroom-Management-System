package com.sunra.showroom.invoice.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record GenerateInvoiceRequest(
        @NotNull(message = "Sale id is required")
        @Positive(message = "Sale id must be positive")
        Integer saleId
) {
}
