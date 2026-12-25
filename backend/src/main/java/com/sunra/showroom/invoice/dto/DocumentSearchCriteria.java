package com.sunra.showroom.invoice.dto;

import java.time.LocalDate;

/**
 * Document search filters.
 *
 * @param invoiceNo start of the invoice number, e.g. "INV-2026-0001"
 * @param customer  any part of the customer name, or the start of the NIC / phone
 * @param type      INVOICE, PURCHASE or OTHER (non-admins only ever see INVOICE)
 */
public record DocumentSearchCriteria(
        String invoiceNo,
        String customer,
        Integer customerId,
        String type,
        LocalDate from,
        LocalDate to,
        int page,
        int size
) {
}
