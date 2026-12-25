# Part 8: Invoices and digital documents

Scope: tables `invoice`, `invoice_sequence`, `document` (created by Part 1 in `V1_0`), gap-free invoice numbers, PDF generation after a sale commits, file storage with SHA-256 checksums, download endpoints, the invoice view and the document search page.

## Files

| Layer | File | What it holds |
|---|---|---|
| DB (versioned) | `database/migration/V8_1__invoice_document_indexes.sql` | CHECK constraints (invoice number format, SHA-256 format, file size, sequence range) and search indexes |
| DB (repeatable) | `database/migration/R__08_invoice.sql` | `fn_next_invoice_no`, `sp_generate_invoice`, `sp_register_document`, 3 triggers, 4 views |
| DB (root, by hand) | `database/scripts/08_invoice_grants.sql` | EXECUTE / SELECT grants for `app_sales` and `app_admin` |
| DB (dev only) | `database/scripts/08_demo_sales.sql` | 4 demo sales so invoices can be tried before Part 7 is merged |
| DB tests | `database/scripts/08_invoice_tests.sql`, `08_concurrency_test.sh` | see [PART8_TESTS.md](PART8_TESTS.md) |
| Backend | `backend/.../invoice/**` | controllers, services, JDBC repositories, OpenPDF renderer, file storage, sale event listener |
| Frontend | `frontend/src/modules/invoices/**` | invoice list, invoice view, document search |

Shared files changed (one entry each): `pom.xml` (OpenPDF 3.0.8), `application.yml` (`app.documents.storage-dir`), `App.jsx` (invoice routes).

## Gap-free invoice numbers

```
sp_generate_invoice(sale_id)                  one transaction
  1. SELECT ... FROM sale WHERE sale_id = ? FOR UPDATE        lock the sale
  2. existing invoice for this sale?  -> return it (idempotent)
  3. fn_next_invoice_no(YEAR(NOW()))
        SELECT last_number FROM invoice_sequence
        WHERE seq_year = ? FOR UPDATE                          lock the year's counter
        UPDATE invoice_sequence SET last_number = last_number + 1
        RETURN 'INV-2026-000124'
  4. INSERT INTO invoice (...)
  5. COMMIT                                                    release both locks
```

- **No repeats:** the counter row is locked with `FOR UPDATE`, so a second session waits until the first commits and then reads the new value. `uq_invoice_no` is a second safety net.
- **No skips:** the counter is a normal InnoDB row, so a rollback (any error, or a failed insert) undoes the increment. `AUTO_INCREMENT` cannot do this: its values are never given back.
- **No deadlocks:** every call locks in the same order (sale row, then counter row).
- **New year:** the first call in a year creates that year's counter row (`INSERT IGNORE`), so numbering restarts at `INV-2027-000001`.
- **Idempotent:** calling it again for the same sale returns the same invoice and uses no number, so retries after a timeout or a failed PDF are safe.

`START TRANSACTION` inside the procedure means it must be called **after** the sale has committed, not from inside another transaction (it would commit that transaction early). The backend does exactly that (see "Hand-off from Part 7" below).

## PDF and document storage

1. `sp_generate_invoice` commits the invoice (own transaction).
2. `InvoicePdfRenderer` renders an A4 PDF with OpenPDF from the saved data.
3. `DocumentStorage` writes it to `backend/storage/documents/invoices/<year>/<invoice_no>.pdf` (`CREATE_NEW`: a stored file is never overwritten; folder is git-ignored; change with `DOCUMENT_STORAGE_DIR`).
4. `sp_register_document` stores the relative path, type, size, SHA-256 and `created_at` (own transaction). The customer is taken from invoice → sale so search by customer is always right.

Because the invoice is committed before the PDF step, a PDF failure never loses or re-uses a number. The invoice view shows a **Create PDF** button, and the sale is never left half done.

**Integrity:** every download recomputes the file's SHA-256 and refuses to serve it (HTTP 409) if it differs from the stored value or the file is missing. `GET /api/documents/{id}/verify` reports stored vs actual checksum. Regenerating writes a *new* file (`INV-2026-000123-r2.pdf`) and a new `document` row; `trg_document_before_update` stops anyone changing a stored path or checksum.

## Database objects

| Object | Purpose |
|---|---|
| `fn_next_invoice_no(year)` | next number, counter row locked `FOR UPDATE` |
| `sp_generate_invoice(sale_id, OUT id, OUT no, OUT created)` | creates the invoice for a COMPLETED sale; rejects cancelled / missing / empty sales with `SIGNAL 45000` |
| `sp_register_document(...)` | validates type, relative path (no `..`, no absolute path), size, SHA-256; derives customer |
| `trg_invoice_before_update` | number, sale, amount and issue time are fixed; only `ISSUED → VOID` |
| `trg_invoice_before_delete` | invoices are never deleted (would leave a hole in the series) |
| `trg_document_before_update` | stored path / checksum / size / type are fixed |
| `v_invoice_summary` | invoice list with sale, customer, paid amount, latest PDF |
| `v_document_search` | documents with invoice number and customer (admin) |
| `v_invoice_document` | invoice documents only, no purchase columns (granted to `app_sales`) |
| `v_sale_pending_invoice` | completed sales with no invoice yet |

Indexes (`V8_1`): `idx_invoice_issued_at`, `idx_invoice_status_issued_at`, `idx_document_created_at`, `idx_document_customer_created_at`, `idx_document_type_created_at`. Invoice-number search uses the existing `uq_invoice_no` (prefix `LIKE 'INV-2026-0001%'` is a range scan). InnoDB drops its automatic `fk_document_customer` index because the new composite index covers the foreign key.

## REST API (ADMIN and SALES; STOCK gets 403)

| Method | Path | Does |
|---|---|---|
| GET | `/api/invoices?q=&status=&from=&to=&customerId=&page=&size=` | search; `q` = start of invoice no / sale no / NIC / phone, or part of the customer name |
| GET | `/api/invoices/pending-sales` | completed sales without an invoice |
| GET | `/api/invoices/{id}` | invoice with customer, items, payments, documents |
| POST | `/api/invoices` `{ "saleId": 12 }` | generate invoice + PDF; 201 new, 200 if the sale already had one |
| POST | `/api/invoices/{id}/pdf` | make sure an intact PDF exists (creates a new one if missing/altered) |
| GET | `/api/invoices/{id}/pdf?inline=` | download latest PDF (checksum-verified) |
| GET | `/api/documents?invoiceNo=&customer=&customerId=&type=&from=&to=&page=&size=` | document search |
| GET | `/api/documents/{id}` / `/download?inline=` / `/verify` | metadata, verified download, integrity report |

SALES users only ever see `INVOICE` documents; other types return 404 for them (existence is not revealed). `/api/documents/**` is new: Part 2 may want to add it to `docs/part2/role_endpoint_matrix.md`.

## Hand-off from Part 7 (sales)

Publish one event after the sale is saved, inside the sale's transaction:

```java
private final ApplicationEventPublisher eventPublisher;

@Transactional
public SaleDto createSale(CreateSaleRequest req) {
    Integer userId = SecurityUtils.getRequiredCurrentUserId();
    dbSessionContext.setAppUser(userId);
    int saleId = ... // CALL sp_create_sale
    eventPublisher.publishEvent(new SaleCompletedEvent(saleId, userId));
    return ...;
}
```

`InvoiceAfterSaleListener` runs only **after that transaction commits** (`@TransactionalEventListener(AFTER_COMMIT)`), then calls `sp_generate_invoice` and creates the PDF. If the sale rolls back, nothing happens and no number is used. If invoicing fails, the sale is still saved and appears under "Sales awaiting an invoice" on the invoices page. Do not call `sp_generate_invoice` from inside `sp_create_sale`.

## Notes for the security report (Part 2)

- `app_sales` gets `EXECUTE` on the procedures but **no** access to `invoice_sequence`, so it cannot reset or skip numbers (`08_invoice_grants.sql`).
- Suggestion: now that invoices and documents are created by `sp_generate_invoice` / `sp_register_document` (SQL SECURITY DEFINER), `02_create_mysql_users.sql` could drop the direct `INSERT, UPDATE` on `invoice` and `document` for `app_sales` and keep `SELECT`. That file is Part 2's, so it is not changed here.
