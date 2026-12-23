package com.sunra.showroom.invoice.dto;

import java.util.List;

/** Everything the invoice view and the PDF need. */
public record InvoiceDetailDto(
        InvoiceSummaryDto invoice,
        InvoiceCustomerDto customer,
        InvoiceSaleDto sale,
        List<InvoiceLineDto> items,
        List<InvoicePaymentDto> payments,
        List<DocumentDto> documents
) {
}
