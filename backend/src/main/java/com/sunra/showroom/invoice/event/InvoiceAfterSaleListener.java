package com.sunra.showroom.invoice.event;

import com.sunra.showroom.invoice.dto.GenerateInvoiceResult;
import com.sunra.showroom.invoice.service.InvoiceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Creates the invoice and its PDF after a sale commits.
 *
 * AFTER_COMMIT means a sale that rolls back never gets an invoice number.
 * fallbackExecution = true also handles the event when it is published
 * outside a transaction (the sale is then already committed).
 *
 * Failures are logged and never thrown back: the sale is already saved, and
 * the sale stays in "Sales awaiting invoice" on the invoices page, where staff
 * can generate the invoice again (sp_generate_invoice is idempotent).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InvoiceAfterSaleListener {

    private final InvoiceService invoiceService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onSaleCompleted(SaleCompletedEvent event) {
        if (event == null || event.saleId() == null) {
            return;
        }
        try {
            GenerateInvoiceResult result = invoiceService.generateForSale(event.saleId(), event.userId());
            if (result.pdfError() != null) {
                log.warn("Invoice {} created for sale {} but PDF failed: {}",
                        result.invoice().invoice().invoiceNo(), event.saleId(), result.pdfError());
            } else {
                log.info("Invoice {} generated for sale {}",
                        result.invoice().invoice().invoiceNo(), event.saleId());
            }
        } catch (RuntimeException e) {
            log.error("Could not generate invoice for sale {}", event.saleId(), e);
        }
    }
}
