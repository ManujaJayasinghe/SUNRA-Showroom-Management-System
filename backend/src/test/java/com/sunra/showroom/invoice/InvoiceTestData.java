package com.sunra.showroom.invoice;

import com.sunra.showroom.invoice.dto.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

final class InvoiceTestData {

    private InvoiceTestData() {}

    static InvoiceDetailDto detail(String status) {
        LocalDateTime t = LocalDateTime.of(2026, 12, 23, 10, 30);
        InvoiceSummaryDto summary = new InvoiceSummaryDto(
                7, "INV-2026-000123", t, new BigDecimal("740000.00"), new BigDecimal("240000.00"), status,
                11, "SL-2026-000011", t, 2, "Nimali Fernando", "987654321V", "0722222222", null);
        InvoiceCustomerDto customer = new InvoiceCustomerDto(
                2, "Nimali Fernando", "987654321V", "0722222222", "nimali@example.com", "45 Lake Drive", "Kottawa");
        InvoiceSaleDto sale = new InvoiceSaleDto(
                11, "SL-2026-000011", t, "Sample Sales Assistant",
                new BigDecimal("760000.00"), new BigDecimal("20000.00"), new BigDecimal("740000.00"),
                new BigDecimal("240000.00"), new BigDecimal("500000.00"));
        List<InvoiceLineDto> items = List.of(
                new InvoiceLineDto(2, "SMP-SC-02", "Sample Scooter Plus", "Black", 12, 1,
                        new BigDecimal("595000.00"), new BigDecimal("595000.00")),
                new InvoiceLineDto(4, "SMP-EB-01", "Sample E-Bicycle Lite", "Blue", 12, 1,
                        new BigDecimal("165000.00"), new BigDecimal("165000.00")));
        List<InvoicePaymentDto> payments = List.of(
                new InvoicePaymentDto(1, "BANK_TRANSFER", new BigDecimal("240000.00"), "BOC-1", t));
        return new InvoiceDetailDto(summary, customer, sale, items, payments, List.of());
    }

    static DocumentDto document(int id, String type, String path, String checksum, long size) {
        return new DocumentDto(id, type, "INVOICE".equals(type) ? 7 : null, "INVOICE".equals(type) ? "INV-2026-000123" : null,
                "ISSUED", "PURCHASE".equals(type) ? 3 : null, null, 2, "Nimali Fernando",
                path.substring(path.lastIndexOf('/') + 1), path, "application/pdf", size, checksum,
                "Sample Sales Assistant", LocalDateTime.of(2026, 12, 23, 10, 31));
    }
}
