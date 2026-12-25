package com.sunra.showroom.invoice.dto;

/**
 * Result of generating an invoice for a sale.
 *
 * @param created  true if a new invoice number was issued, false if the sale already had one
 * @param pdfError null when the PDF was stored; otherwise why it failed (the invoice
 *                 itself is still saved and the PDF can be generated again later)
 */
public record GenerateInvoiceResult(
        boolean created,
        String pdfError,
        InvoiceDetailDto invoice
) {
}
