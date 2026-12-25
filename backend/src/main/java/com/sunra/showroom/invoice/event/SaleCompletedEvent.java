package com.sunra.showroom.invoice.event;

/**
 * Published by the sales module (Part 7) once a sale has been saved:
 *
 * <pre>
 *   &#64;Transactional
 *   public SaleDto createSale(...) {
 *       dbSessionContext.setAppUser(userId);
 *       ... CALL sp_create_sale ...
 *       eventPublisher.publishEvent(new SaleCompletedEvent(saleId, userId));
 *   }
 * </pre>
 *
 * {@link InvoiceAfterSaleListener} only reacts AFTER that transaction commits,
 * then creates the invoice (sp_generate_invoice) and its PDF. If the sale rolls
 * back, nothing happens and no invoice number is used.
 *
 * @param saleId the committed sale
 * @param userId the logged-in user who made the sale (written to document.uploaded_by)
 */
public record SaleCompletedEvent(Integer saleId, Integer userId) {
}
