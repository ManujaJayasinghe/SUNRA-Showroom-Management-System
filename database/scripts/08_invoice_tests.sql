-- =====================================================================
-- SUNRA Showroom Management System - Part 8 invoice tests
-- File: database/scripts/08_invoice_tests.sql
--
-- Proves: gap-free numbering (incl. rollback), idempotent generation,
-- business-rule SIGNALs, immutability triggers, CHECK constraints and
-- index use. Some tests are EXPECTED to fail with an error, so run the
-- file with --force (keeps going after an error) as root:
--
--   docker exec -i sunra-mysql mysql -uroot -proot --force -t sunra_db < database/scripts/08_demo_sales.sql
--   docker exec -i sunra-mysql mysql -uroot -proot --force -t sunra_db < database/scripts/08_invoice_tests.sql
--
-- Run on a development database: it issues real invoice numbers for the
-- demo sales (invoices cannot be deleted). Run it once, on a fresh DB
-- (docker compose down -v), to get the exact numbers shown in
-- docs/part8/PART8_TESTS.md.
--
-- Concurrency (two sessions at once) is in 08_concurrency_test.sh and in
-- docs/part8/PART8_TESTS.md (manual two-window Workbench test).
-- =====================================================================

SET @y      = YEAR(NOW());
SET @sale1  = (SELECT sale_id FROM sale WHERE sale_no = 'SL-DEMO-0001');
SET @sale2  = (SELECT sale_id FROM sale WHERE sale_no = 'SL-DEMO-0002');
SET @sale3  = (SELECT sale_id FROM sale WHERE sale_no = 'SL-DEMO-0003');
SET @cancel = (SELECT sale_id FROM sale WHERE sale_no = 'SL-DEMO-0004');

-- ---------------------------------------------------------------------
-- TEST 1: objects exist
-- ---------------------------------------------------------------------
SELECT ROUTINE_TYPE, ROUTINE_NAME, SECURITY_TYPE
FROM information_schema.ROUTINES
WHERE ROUTINE_SCHEMA = 'sunra_db'
  AND ROUTINE_NAME IN ('fn_next_invoice_no', 'sp_generate_invoice', 'sp_register_document');

SELECT TRIGGER_NAME, ACTION_TIMING, EVENT_MANIPULATION, EVENT_OBJECT_TABLE
FROM information_schema.TRIGGERS
WHERE TRIGGER_SCHEMA = 'sunra_db'
  AND (TRIGGER_NAME LIKE 'trg_invoice%' OR TRIGGER_NAME LIKE 'trg_document%');

-- ---------------------------------------------------------------------
-- TEST 2: first invoice of the year
-- EXPECTED: INV-<year>-000001, created = 1, counter = 1
-- ---------------------------------------------------------------------
CALL sp_generate_invoice(@sale1, @inv_id, @inv_no, @created);
SELECT @inv_id AS invoice_id, @inv_no AS invoice_no, @created AS created;
SELECT seq_year, last_number FROM invoice_sequence WHERE seq_year = @y;

-- ---------------------------------------------------------------------
-- TEST 3: idempotent - same sale again returns the same invoice
-- EXPECTED: same invoice_no, created = 0, counter still 1 (no number used)
-- ---------------------------------------------------------------------
CALL sp_generate_invoice(@sale1, @inv_id, @inv_no, @created);
SELECT @inv_id AS invoice_id, @inv_no AS invoice_no, @created AS created;
SELECT seq_year, last_number FROM invoice_sequence WHERE seq_year = @y;

-- ---------------------------------------------------------------------
-- TEST 4: cancelled sale is rejected (business rule SIGNAL)
-- EXPECTED: ERROR 1644 (45000): Only completed sales can be invoiced
-- ---------------------------------------------------------------------
CALL sp_generate_invoice(@cancel, @x_id, @x_no, @x_created);

-- EXPECTED: ERROR 1644 (45000): Sale not found
CALL sp_generate_invoice(999999, @x_id, @x_no, @x_created);

-- Counter unchanged by the failed calls: EXPECTED last_number = 1
SELECT seq_year, last_number FROM invoice_sequence WHERE seq_year = @y;

-- ---------------------------------------------------------------------
-- TEST 5: a rolled-back number is reused (no gap)
-- fn_next_invoice_no hands out 000002 inside a transaction that is then
-- rolled back. The next real invoice must get 000002 again, not 000003.
-- EXPECTED: peeked = INV-<year>-000002, then sale 2 gets INV-<year>-000002
-- ---------------------------------------------------------------------
START TRANSACTION;
SELECT fn_next_invoice_no(@y) AS peeked_then_rolled_back;
ROLLBACK;

CALL sp_generate_invoice(@sale2, @inv_id2, @inv_no2, @created2);
SELECT @inv_no2 AS invoice_no_after_rollback, @created2 AS created;

CALL sp_generate_invoice(@sale3, @inv_id3, @inv_no3, @created3);
SELECT invoice_no, sale_id, total_amount, status FROM invoice ORDER BY invoice_no;

-- ---------------------------------------------------------------------
-- TEST 6: issued invoices cannot be changed or deleted (triggers)
-- EXPECTED: ERROR 1644 (45000): Issued invoices cannot be changed; only the status can move from ISSUED to VOID
-- ---------------------------------------------------------------------
UPDATE invoice SET total_amount = 1.00 WHERE invoice_id = @inv_id;
UPDATE invoice SET invoice_no = 'INV-2000-000001' WHERE invoice_id = @inv_id;

-- EXPECTED: ERROR 1644 (45000): Invoices cannot be deleted; set the status to VOID instead
DELETE FROM invoice WHERE invoice_id = @inv_id;

-- VOID is allowed, VOID -> ISSUED is not (rolled back so the demo invoice stays ISSUED)
-- EXPECTED: first UPDATE ok, second ERROR 1644 (45000): A void invoice cannot be re-issued
START TRANSACTION;
UPDATE invoice SET status = 'VOID'   WHERE invoice_id = @inv_id3;
UPDATE invoice SET status = 'ISSUED' WHERE invoice_id = @inv_id3;
ROLLBACK;

-- ---------------------------------------------------------------------
-- TEST 7: CHECK constraints
-- EXPECTED: ERROR 3819 (HY000): Check constraint 'chk_invoice_no_format' is violated.
-- ---------------------------------------------------------------------
INSERT INTO invoice (invoice_no, sale_id, total_amount) VALUES ('INV-26-1', @cancel, 10.00);

-- EXPECTED: ERROR 3819 (HY000): Check constraint 'chk_document_checksum' is violated.
INSERT INTO document (document_type, invoice_id, file_name, file_path, file_size_bytes, checksum_sha256)
VALUES ('INVOICE', @inv_id, 'x.pdf', 'tests/x.pdf', 10, 'not-a-sha256');

-- ---------------------------------------------------------------------
-- TEST 8: sp_register_document validation and immutability
-- Run inside a transaction and rolled back, so no test rows remain.
-- ---------------------------------------------------------------------
START TRANSACTION;

-- EXPECTED: ERROR 1644 (45000): Checksum must be a SHA-256 value (64 hex characters)
CALL sp_register_document('INVOICE', @inv_id, NULL, NULL, 'a.pdf', 'tests/a.pdf', NULL, 100, 'abc', NULL, @doc);

-- EXPECTED: ERROR 1644 (45000): File path must be a relative path inside the document store
CALL sp_register_document('INVOICE', @inv_id, NULL, NULL, 'a.pdf', '../../etc/passwd', NULL, 100, SHA2('a', 256), NULL, @doc);

-- EXPECTED: ERROR 1644 (45000): Customer does not match the invoice
CALL sp_register_document('INVOICE', @inv_id, NULL, 2, 'a.pdf', 'tests/a.pdf', NULL, 100, SHA2('a', 256), NULL, @doc);

-- Valid: customer is filled from invoice -> sale (customer 1)
-- EXPECTED: a document_id, customer_id = 1
CALL sp_register_document('INVOICE', @inv_id, NULL, NULL, 'a.pdf', 'tests/a.pdf', NULL, 100, UPPER(SHA2('a', 256)), NULL, @doc);
SELECT document_id, document_type, invoice_id, customer_id, file_path, checksum_sha256
FROM document WHERE document_id = @doc;

-- EXPECTED: ERROR 1644 (45000): Document file reference and checksum cannot be changed; register a new document instead
UPDATE document SET checksum_sha256 = SHA2('b', 256) WHERE document_id = @doc;

ROLLBACK;

-- ---------------------------------------------------------------------
-- TEST 9: indexes used by the search queries (EXPLAIN)
-- EXPECTED key column: uq_invoice_no, idx_invoice_issued_at,
-- idx_document_customer_created_at, idx_document_created_at.
-- The IGNORE INDEX versions show the "before" plan (type = ALL, full scan).
-- With only a few demo rows MySQL may still prefer a scan for some
-- queries; run 08_concurrency_test.sh first for more rows.
-- ---------------------------------------------------------------------
EXPLAIN SELECT invoice_id, invoice_no FROM invoice WHERE invoice_no LIKE CONCAT('INV-', @y, '-00000%');
EXPLAIN SELECT invoice_id, invoice_no FROM invoice IGNORE INDEX (uq_invoice_no) WHERE invoice_no LIKE CONCAT('INV-', @y, '-00000%');

EXPLAIN SELECT invoice_id, issued_at FROM invoice
WHERE issued_at >= CURDATE() AND issued_at < CURDATE() + INTERVAL 1 DAY;

EXPLAIN SELECT document_id, created_at FROM document
WHERE customer_id = 1 AND created_at >= CURDATE() - INTERVAL 30 DAY
ORDER BY created_at DESC;
EXPLAIN SELECT document_id, created_at FROM document IGNORE INDEX (idx_document_customer_created_at, idx_document_created_at)
WHERE customer_id = 1 AND created_at >= CURDATE() - INTERVAL 30 DAY
ORDER BY created_at DESC;

EXPLAIN SELECT document_id FROM document
WHERE created_at >= CURDATE() - INTERVAL 7 DAY AND created_at < CURDATE() + INTERVAL 1 DAY;

SHOW INDEX FROM invoice;
SHOW INDEX FROM document;

-- ---------------------------------------------------------------------
-- TEST 10: views
-- ---------------------------------------------------------------------
SELECT invoice_no, sale_no, customer_name, total_amount, paid_amount, status, latest_document_id
FROM v_invoice_summary ORDER BY invoice_no;

SELECT sale_no, customer_name, total_amount FROM v_sale_pending_invoice;
