# Part 8: how to test, and results

All results below were produced on **MySQL 8.4.11** (same major version as the Docker image) on a fresh database: migrations from scratch, then the scripts in this order. They were also run on MySQL 9.5 with identical results.

## 1. Setup

```bash
docker compose down -v && docker compose up -d       # fresh database
cd backend && ./mvnw spring-boot:run                  # Flyway: "Successfully applied 8 migrations" (incl. 8.1 and R 08 invoice)

# second terminal, from the repo root
docker exec -i sunra-mysql mysql -uroot -proot --force -t sunra_db < database/scripts/08_demo_sales.sql
```

`08_demo_sales.sql` adds 4 sales (`SL-DEMO-0001..0004`, the last one CANCELLED) so invoices can be tried before Part 7 is merged. It does not change inventory and is for development only.

## 2. Database tests: `08_invoice_tests.sql`

```bash
docker exec -i sunra-mysql mysql -uroot -proot --force -t sunra_db < database/scripts/08_invoice_tests.sql
```

`--force` keeps going after the tests that are meant to fail.

| # | Test | Result |
|---|---|---|
| 2 | First invoice of the year | `INV-2026-000001`, created = 1, counter = 1 |
| 3 | Same sale again | same `INV-2026-000001`, created = 0, counter still 1 |
| 4 | Cancelled sale / unknown sale | `ERROR 1644 (45000): Only completed sales can be invoiced` / `Sale not found`; counter still 1 |
| 5 | Number taken in a transaction that rolls back | peeked `INV-2026-000002`, `ROLLBACK`, next real invoice is **`INV-2026-000002`** (no gap), then `000003` |
| 6 | Change / delete an issued invoice | `ERROR 1644 (45000): Issued invoices cannot be changed; only the status can move from ISSUED to VOID`, `... cannot be deleted; set the status to VOID instead`, `A void invoice cannot be re-issued` |
| 7 | Bad invoice number / bad checksum inserted directly | `ERROR 3819: Check constraint 'chk_invoice_no_format' is violated`, `... 'chk_document_checksum' ...` |
| 8 | `sp_register_document` validation | bad checksum, `../../etc/passwd` path and wrong customer all rejected (45000); a valid call fills `customer_id` from the invoice and lowercases the checksum; changing its checksum afterwards → `Document file reference and checksum cannot be changed` |
| 9 | EXPLAIN | see below |

### Index evidence (test 9)

Customer document search, without and with `idx_document_customer_created_at`:

```
IGNORE INDEX:  type ALL    key NULL                              Extra: Using where; Using filesort
with index:    type range  key idx_document_customer_created_at  Extra: Using where; Backward index scan; Using index
```

The index also removes the sort: `ORDER BY created_at DESC` is read backwards from the index. Invoice-number prefix search uses `uq_invoice_no`, date ranges use `idx_invoice_issued_at` / `idx_document_created_at`. With few rows MySQL may pick an index scan instead of a range scan; the key used is what matters.

## 3. Concurrency: `08_concurrency_test.sh`

```bash
bash database/scripts/08_concurrency_test.sh 50
```

It creates 50 sales and calls `sp_generate_invoice` for all of them **at the same time** from 50 connections:

```
Failed calls      : 0
Invoices created  : 50 (expected 50)
Distinct numbers  : 50 (expected 50)
Range             : INV-2026-000004 .. INV-2026-000053
Counter           : 3 -> 53 (expected 53)
PASS: 50 concurrent invoices got unique, consecutive numbers (no repeats, no gaps)
```

Same sale from 10 connections at once (race on one sale): exactly one call returned `created = 1`, the other nine returned the same `INV-2026-000074` with `created = 0`, and the counter moved by 1.

### Manual two-window test (for screenshots)

Open two Workbench tabs (or two `docker exec -it sunra-mysql mysql -uroot -proot sunra_db` shells):

| Window A | Window B |
|---|---|
| `START TRANSACTION;` | |
| `SELECT fn_next_invoice_no(2026);` → e.g. `INV-2026-000060` | |
| | `SELECT fn_next_invoice_no(2026);` → **waits** (row locked) |
| `ROLLBACK;` | returns **`INV-2026-000060`** (the rolled-back number is reused) |

Repeat with `COMMIT` in window A: window B then gets `INV-2026-000061` (no repeat). `SHOW ENGINE INNODB STATUS` while B waits shows the lock wait on `invoice_sequence`.

## 4. Grants: `08_invoice_grants.sql`

```bash
docker exec -i sunra-mysql mysql -uroot -proot sunra_db < database/scripts/02_create_mysql_users.sql
docker exec -i sunra-mysql mysql -uroot -proot sunra_db < database/scripts/08_invoice_grants.sql
docker exec -it sunra-mysql mysql -uapp_sales -pCHANGE_ME_sales sunra_db
```

| As | Statement | Result |
|---|---|---|
| app_sales | `CALL sp_generate_invoice(55, @i, @n, @c)` | `INV-2026-000054`, created 1 (EXECUTE is enough: SQL SECURITY DEFINER) |
| app_sales | `SELECT * FROM invoice_sequence` | `ERROR 1142: SELECT command denied ... for table 'invoice_sequence'` |
| app_sales | `UPDATE invoice_sequence SET last_number = 0` | `ERROR 1142: UPDATE command denied` |
| app_sales | `SELECT fn_next_invoice_no(2026)` | `ERROR 1370: execute command denied` (numbers only via an invoice) |
| app_sales | `SELECT COUNT(*) FROM v_invoice_document` | allowed (invoice documents only) |
| app_sales | `SELECT COUNT(*) FROM v_document_search` | `ERROR 1142` (includes purchase documents: admin only) |
| app_stock | `CALL sp_generate_invoice(...)` | `ERROR 1370: execute command denied` |

## 5. Backend

```bash
cd backend && ./mvnw test
```

24 Part 8 tests (all 41 backend tests pass): SHA-256 test vector, no-overwrite and path-traversal protection, PDF content (invoice number, customer, totals, VOID watermark), tampered/missing file refused, SALES limited to invoice documents, listener runs AFTER_COMMIT and never throws into the sale, endpoint security (401 / STOCK 403 / SALES 200), 201 vs 200 on generate, 409 / 404 / 400 mapping.

API run against the live backend (sales1):

- `POST /api/invoices {"saleId":76}` → 201, `INV-2026-000075`, PDF stored `invoices/2026/INV-2026-000075.pdf`; same call again → 200
- `POST /api/invoices {"saleId":4}` (cancelled) → 400 `Only completed sales can be invoiced`
- `GET /api/invoices/75/pdf` → `application/pdf`, header `X-Content-SHA256` equals `shasum -a 256` of the downloaded file
- file edited on disk → `GET /api/documents/2/verify` shows `valid:false`; download → 409 `failed the integrity check`; `POST /api/invoices/75/pdf` → new `INV-2026-000075-r2.pdf`
- stock1 → 403 on `/api/invoices` and `/api/documents`

## 6. Frontend

`npm run lint` (no warnings) and `npm run build` pass. Checked in a headless browser as sales1 and admin with no console errors: invoice list and search, sales awaiting an invoice, invoice view with "SHA-256 verified", PDF download, document search by customer with Verify; the document type filter shows for admin only.
