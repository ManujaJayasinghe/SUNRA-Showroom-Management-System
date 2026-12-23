package com.sunra.showroom.invoice.dto;

import java.time.LocalDate;

/**
 * Invoice list filters. q matches the start of the invoice number, sale number,
 * NIC or phone, or any part of the customer name.
 */
public record InvoiceSearchCriteria(
        String q,
        String status,
        Integer customerId,
        LocalDate from,
        LocalDate to,
        int page,
        int size
) {
}
