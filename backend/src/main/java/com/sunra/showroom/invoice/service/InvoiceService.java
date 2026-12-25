package com.sunra.showroom.invoice.service;

import com.sunra.showroom.common.db.DbSessionContext;
import com.sunra.showroom.invoice.dto.*;
import com.sunra.showroom.invoice.exception.DocumentNotFoundException;
import com.sunra.showroom.invoice.exception.InvoiceNotFoundException;
import com.sunra.showroom.invoice.pdf.InvoicePdfRenderer;
import com.sunra.showroom.invoice.repository.DocumentRepository;
import com.sunra.showroom.invoice.repository.DocumentRepository.NewDocument;
import com.sunra.showroom.invoice.repository.InvoiceRepository;
import com.sunra.showroom.invoice.repository.InvoiceRepository.GeneratedInvoice;
import com.sunra.showroom.invoice.repository.InvoiceRepository.InvoiceRow;
import com.sunra.showroom.invoice.storage.DocumentStorage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;

/**
 * Invoice workflow:
 * <ol>
 *   <li>sp_generate_invoice gives the committed sale its gap-free number (own transaction)</li>
 *   <li>the PDF is rendered with OpenPDF from the saved invoice data</li>
 *   <li>the file is written to the document folder (never overwritten)</li>
 *   <li>sp_register_document stores its path, size and SHA-256 (own transaction)</li>
 * </ol>
 * The invoice is committed before the PDF step, so a PDF failure never loses or
 * re-uses an invoice number; {@link #ensurePdf} can simply be run again.
 *
 * Every database step runs in a new transaction (REQUIRES_NEW) that first calls
 * DbSessionContext.setAppUser, so this also works when called from the
 * AFTER_COMMIT listener of a sale, where the sale's transaction is finished.
 */
@Slf4j
@Service
public class InvoiceService {

    private static final String PDF_MIME = "application/pdf";
    private static final int LOCK_STRIPES = 64;

    private final InvoiceRepository invoiceRepository;
    private final DocumentRepository documentRepository;
    private final DocumentStorage storage;
    private final InvoicePdfRenderer renderer;
    private final DbSessionContext dbSessionContext;
    private final DocumentService documentService;
    private final TransactionTemplate newTransaction;

    /** Stops two requests from writing a PDF for the same invoice at once (single backend). */
    private final Object[] pdfLocks = new Object[LOCK_STRIPES];

    public InvoiceService(InvoiceRepository invoiceRepository,
                          DocumentRepository documentRepository,
                          DocumentStorage storage,
                          InvoicePdfRenderer renderer,
                          DbSessionContext dbSessionContext,
                          DocumentService documentService,
                          PlatformTransactionManager transactionManager) {
        this.invoiceRepository = invoiceRepository;
        this.documentRepository = documentRepository;
        this.storage = storage;
        this.renderer = renderer;
        this.dbSessionContext = dbSessionContext;
        this.documentService = documentService;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        for (int i = 0; i < LOCK_STRIPES; i++) {
            pdfLocks[i] = new Object();
        }
    }

    /**
     * Creates (or returns the existing) invoice for a committed sale, then its PDF.
     * Business errors from the procedure (sale not found, cancelled, no items)
     * propagate as SQLSTATE 45000 -> HTTP 400.
     */
    public GenerateInvoiceResult generateForSale(int saleId, Integer userId) {
        GeneratedInvoice generated = newTransaction.execute(status -> {
            dbSessionContext.setAppUser(userId);
            return invoiceRepository.generateInvoice(saleId);
        });

        String pdfError = null;
        try {
            ensurePdf(generated.invoiceId(), userId);
        } catch (RuntimeException e) {
            log.error("Invoice {} saved but its PDF could not be created", generated.invoiceNo(), e);
            pdfError = "The invoice was saved but its PDF could not be created. Use 'Generate PDF' to try again.";
        }

        return new GenerateInvoiceResult(generated.created(), pdfError, getDetail(generated.invoiceId()));
    }

    /**
     * Returns the invoice's latest PDF if its file is present and matches its
     * checksum; otherwise renders and stores a new one (a new document row with a
     * new file name, e.g. INV-2026-000123-r2.pdf, so stored files are never replaced).
     */
    public DocumentDto ensurePdf(int invoiceId, Integer userId) {
        synchronized (pdfLocks[Math.floorMod(invoiceId, LOCK_STRIPES)]) {
            InvoiceDetailDto detail = getDetail(invoiceId);

            if (!detail.documents().isEmpty()) {
                DocumentDto latest = detail.documents().get(0);
                if (documentService.isIntact(latest)) {
                    return latest;
                }
                log.warn("Latest PDF of invoice {} (document {}) is missing or changed; creating a new one",
                        detail.invoice().invoiceNo(), latest.documentId());
            }

            byte[] pdf = renderer.render(detail);
            String checksum = DocumentStorage.sha256Hex(pdf);

            String invoiceNo = detail.invoice().invoiceNo();
            int year = detail.invoice().issuedAt().getYear();
            int revision = detail.documents().size() + 1;
            String fileName;
            String path;
            do {
                fileName = revision == 1 ? invoiceNo + ".pdf" : invoiceNo + "-r" + revision + ".pdf";
                path = "invoices/" + year + "/" + fileName;
                revision++;
            } while (storage.exists(path)); // skip files left by an earlier failed attempt

            storage.store(path, pdf);

            final String storedName = fileName;
            final String storedPath = path;
            try {
                Integer documentId = newTransaction.execute(status -> {
                    dbSessionContext.setAppUser(userId);
                    return documentRepository.register(new NewDocument(
                            "INVOICE", invoiceId, null, null,
                            storedName, storedPath, PDF_MIME, pdf.length, checksum, userId));
                });
                log.info("Stored {} ({} bytes, sha256 {})", storedPath, pdf.length, checksum);
                return documentRepository.findById(documentId)
                        .orElseThrow(() -> new DocumentNotFoundException("Document not found"));
            } catch (RuntimeException e) {
                // No row points at the file, so remove it again
                storage.deleteQuietly(storedPath);
                throw e;
            }
        }
    }

    public InvoiceDetailDto getDetail(int invoiceId) {
        InvoiceRow row = invoiceRepository.findRow(invoiceId)
                .orElseThrow(() -> new InvoiceNotFoundException("Invoice " + invoiceId + " not found"));
        InvoiceSummaryDto inv = row.summary();

        BigDecimal total = inv.totalAmount();
        BigDecimal paid = inv.paidAmount() == null ? BigDecimal.ZERO : inv.paidAmount();
        BigDecimal balance = total.subtract(paid).max(BigDecimal.ZERO);

        InvoiceSaleDto sale = new InvoiceSaleDto(
                inv.saleId(), inv.saleNo(), inv.saleDate(), row.soldByName(),
                row.subtotal(), row.discountAmount(), total, paid, balance);

        return new InvoiceDetailDto(
                inv,
                row.customer(),
                sale,
                invoiceRepository.findLines(inv.saleId()),
                invoiceRepository.findPayments(inv.saleId()),
                documentRepository.findByInvoice(invoiceId));
    }

    public PageResponse<InvoiceSummaryDto> search(InvoiceSearchCriteria criteria) {
        return invoiceRepository.search(criteria);
    }

    public List<PendingSaleDto> pendingSales(int limit) {
        return invoiceRepository.findPendingSales(limit);
    }

    /** Latest PDF of an invoice, checked against its stored SHA-256. */
    public DocumentContent latestPdf(int invoiceId, boolean isAdmin) {
        InvoiceRow row = invoiceRepository.findRow(invoiceId)
                .orElseThrow(() -> new InvoiceNotFoundException("Invoice " + invoiceId + " not found"));
        Integer documentId = row.summary().latestDocumentId();
        if (documentId == null) {
            throw new DocumentNotFoundException("No PDF has been generated for invoice " + row.summary().invoiceNo());
        }
        return documentService.open(documentId, isAdmin);
    }
}
