package com.sunra.showroom.invoice.dto;

/** "Bill to" block of an invoice. */
public record InvoiceCustomerDto(
        Integer customerId,
        String name,
        String nic,
        String phone,
        String email,
        String address,
        String city
) {
}
