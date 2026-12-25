-- =====================================================================
-- SUNRA Showroom Management System - Part 8 Repeatable Migration
-- File: database/migration/R__08_invoice.sql
-- Invoices and digital documents: function, procedures, triggers, views.
-- Repeatable: Flyway re-runs it whenever it changes, so every object is
-- dropped first. Engine: MySQL 8.4 (InnoDB, utf8mb4).
--
-- Objects:
--   fn_next_invoice_no(year)      next gap-free number, e.g. INV-2026-000123
--   sp_generate_invoice(...)      creates the invoice for a committed sale
--   sp_register_document(...)     stores a document reference + SHA-256
--   trg_invoice_before_update     issued invoices are immutable (status only)
--   trg_invoice_before_delete     invoices are never deleted
--   trg_document_before_update    stored file reference/checksum is immutable
--   v_invoice_summary             invoice list/search (no password data)
--   v_document_search             document search with invoice/customer info
--   v_invoice_document            invoice documents only (for app_sales)
--   v_sale_pending_invoice        completed sales that have no invoice yet
--
-- All routines use SQL SECURITY DEFINER (the MySQL default), so the
-- app_sales / app_admin accounts only need EXECUTE (see
-- database/scripts/08_invoice_grants.sql), not write access to
-- invoice_sequence.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. Function: fn_next_invoice_no
-- ---------------------------------------------------------------------
-- Returns the next invoice number for p_year and moves the counter on.
--
-- Why a counter table and not AUTO_INCREMENT:
--   AUTO_INCREMENT values are not rolled back, so a failed insert leaves
--   a hole (INV-...-000123 then 000125). Invoice numbers must not skip.
--
-- How it stays unique and gap-free under concurrency:
--   SELECT ... FOR UPDATE puts an exclusive row lock on this year's
--   counter. A second session calling the function waits on that lock
--   until the first transaction commits or rolls back:
--     - commit   -> the second session reads the new value (no repeat)
--     - rollback -> the increment is undone, the second session gets the
--                   same number the first one gave up (no skip)
--   The function must therefore run inside the transaction that also
--   inserts the invoice (sp_generate_invoice does this).
--
-- A new year's counter row is created on first use (year rollover).
-- ---------------------------------------------------------------------
DROP FUNCTION IF EXISTS fn_next_invoice_no;

DELIMITER $$
CREATE FUNCTION fn_next_invoice_no(p_year SMALLINT UNSIGNED)
RETURNS VARCHAR(20)
NOT DETERMINISTIC
MODIFIES SQL DATA
SQL SECURITY DEFINER
COMMENT 'Part 8: next gap-free invoice number (locks invoice_sequence row FOR UPDATE)'
BEGIN
    DECLARE v_last INT UNSIGNED DEFAULT NULL;
    DECLARE v_next INT UNSIGNED;

    -- SELECT ... INTO with no row (new year) just leaves v_last NULL
    DECLARE CONTINUE HANDLER FOR NOT FOUND BEGIN END;

    IF p_year IS NULL OR p_year < 2000 OR p_year > 2999 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invoice year must be between 2000 and 2999';
    END IF;

    -- Lock this year's counter row (blocks other callers until we finish)
    SELECT last_number INTO v_last
    FROM invoice_sequence
    WHERE seq_year = p_year
    FOR UPDATE;

    IF v_last IS NULL THEN
        -- First invoice of the year: create the counter. INSERT IGNORE
        -- copes with another session creating it at the same moment.
        INSERT IGNORE INTO invoice_sequence (seq_year, last_number) VALUES (p_year, 0);

        SELECT last_number INTO v_last
        FROM invoice_sequence
        WHERE seq_year = p_year
        FOR UPDATE;
    END IF;

    IF v_last >= 999999 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invoice numbers for this year are exhausted (max 999999)';
    END IF;

    SET v_next = v_last + 1;

    UPDATE invoice_sequence
    SET last_number = v_next
    WHERE seq_year = p_year;

    RETURN CONCAT('INV-', p_year, '-', LPAD(v_next, 6, '0'));
END$$
DELIMITER ;

-- ---------------------------------------------------------------------
-- 2. Procedure: sp_generate_invoice
-- ---------------------------------------------------------------------
-- Creates the invoice for a COMPLETED sale in one transaction:
--   1. lock the sale row (two requests for the same sale run one by one)
--   2. if the sale already has an invoice, return it (idempotent: safe to
--      retry after a timeout or a failed PDF step)
--   3. take the next number from fn_next_invoice_no (locks the counter)
--   4. insert the invoice with the sale's total
--   5. COMMIT, which releases both locks
-- Any error rolls back everything, including the counter increment, so a
-- failed attempt never burns an invoice number.
--
-- Call it AFTER the sale has committed (Part 7's sp_create_sale), not from
-- inside another open transaction: START TRANSACTION would commit it.
--
-- Lock order is always sale row -> counter row, so two calls cannot deadlock.
--
-- OUT p_created = TRUE when a new invoice was made, FALSE when the
-- existing invoice of the sale was returned.
-- ---------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_generate_invoice;

DELIMITER $$
CREATE PROCEDURE sp_generate_invoice(
    IN  p_sale_id    INT UNSIGNED,
    OUT p_invoice_id INT UNSIGNED,
    OUT p_invoice_no VARCHAR(20),
    OUT p_created    BOOLEAN
)
SQL SECURITY DEFINER
COMMENT 'Part 8: create the invoice for a completed sale (gap-free number)'
proc: BEGIN
    DECLARE v_sale_status  VARCHAR(20)    DEFAULT NULL;
    DECLARE v_sale_total   DECIMAL(14, 2) DEFAULT NULL;
    DECLARE v_item_count   INT            DEFAULT 0;
    DECLARE v_issued_at    DATETIME;

    -- SELECT ... INTO with no row leaves the target NULL (checked below)
    DECLARE CONTINUE HANDLER FOR NOT FOUND BEGIN END;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    SET p_invoice_id = NULL;
    SET p_invoice_no = NULL;
    SET p_created    = FALSE;

    IF p_sale_id IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Sale id is required';
    END IF;

    START TRANSACTION;

    -- 1. Lock the sale
    SELECT status, total_amount
    INTO v_sale_status, v_sale_total
    FROM sale
    WHERE sale_id = p_sale_id
    FOR UPDATE;

    IF v_sale_status IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Sale not found';
    END IF;

    -- 2. Already invoiced? Return the existing invoice.
    SELECT invoice_id, invoice_no
    INTO p_invoice_id, p_invoice_no
    FROM invoice
    WHERE sale_id = p_sale_id;

    IF p_invoice_id IS NOT NULL THEN
        COMMIT;
        LEAVE proc;
    END IF;

    IF v_sale_status <> 'COMPLETED' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Only completed sales can be invoiced';
    END IF;

    SELECT COUNT(*) INTO v_item_count
    FROM sale_item
    WHERE sale_id = p_sale_id;

    IF v_item_count = 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Sale has no items to invoice';
    END IF;

    -- 3. Next number (locks this year's counter row until COMMIT)
    SET v_issued_at  = NOW();
    SET p_invoice_no = fn_next_invoice_no(YEAR(v_issued_at));

    -- 4. Create the invoice
    INSERT INTO invoice (invoice_no, sale_id, issued_at, total_amount, status)
    VALUES (p_invoice_no, p_sale_id, v_issued_at, v_sale_total, 'ISSUED');

    SET p_invoice_id = LAST_INSERT_ID();
    SET p_created    = TRUE;

    -- 5. Release the locks
    COMMIT;
END$$
DELIMITER ;

-- ---------------------------------------------------------------------
-- 3. Procedure: sp_register_document
-- ---------------------------------------------------------------------
-- Records a stored file (the PDF itself lives on disk, not in MySQL):
-- relative file path, type, size and SHA-256 checksum. The backend writes
-- the file first, then calls this; a mismatch between the stored checksum
-- and the file on disk later shows the file was changed or damaged.
--
-- For INVOICE documents the customer is taken from invoice -> sale, so it
-- always matches the invoice (and search by customer stays correct).
-- uploaded_by defaults to @app_user_id set by DbSessionContext.
--
-- A single INSERT, so it is atomic on its own and joins the caller's
-- transaction if there is one (no START TRANSACTION here).
-- ---------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_register_document;

DELIMITER $$
CREATE PROCEDURE sp_register_document(
    IN  p_document_type   VARCHAR(10),
    IN  p_invoice_id      INT UNSIGNED,
    IN  p_purchase_id     INT UNSIGNED,
    IN  p_customer_id     INT UNSIGNED,
    IN  p_file_name       VARCHAR(150),
    IN  p_file_path       VARCHAR(255),
    IN  p_mime_type       VARCHAR(50),
    IN  p_file_size_bytes INT UNSIGNED,
    IN  p_checksum_sha256 CHAR(64),
    IN  p_uploaded_by     INT UNSIGNED,
    OUT p_document_id     INT UNSIGNED
)
SQL SECURITY DEFINER
COMMENT 'Part 8: register a stored document with its SHA-256 checksum'
BEGIN
    DECLARE v_customer_id INT UNSIGNED DEFAULT NULL;
    DECLARE v_found       INT          DEFAULT 0;
    DECLARE v_checksum    CHAR(64);

    SET p_document_id = NULL;
    SET v_checksum    = LOWER(TRIM(p_checksum_sha256));

    IF p_document_type IS NULL OR p_document_type NOT IN ('INVOICE', 'PURCHASE', 'OTHER') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Document type must be INVOICE, PURCHASE or OTHER';
    END IF;

    IF p_file_name IS NULL OR TRIM(p_file_name) = '' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'File name is required';
    END IF;

    -- Paths are relative to the backend's document folder; never absolute
    -- and never climbing out of it.
    IF p_file_path IS NULL OR TRIM(p_file_path) = ''
       OR p_file_path LIKE '/%' OR INSTR(p_file_path, CHAR(92)) > 0 OR p_file_path LIKE '%..%' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'File path must be a relative path inside the document store';
    END IF;

    IF p_file_size_bytes IS NULL OR p_file_size_bytes = 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'File size must be greater than zero';
    END IF;

    IF v_checksum IS NULL OR NOT REGEXP_LIKE(v_checksum, '^[0-9a-f]{64}$', 'c') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Checksum must be a SHA-256 value (64 hex characters)';
    END IF;

    IF p_document_type = 'INVOICE' THEN
        IF p_invoice_id IS NULL THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'An invoice document needs an invoice id';
        END IF;

        SELECT COUNT(*), MAX(s.customer_id)
        INTO v_found, v_customer_id
        FROM invoice i
        JOIN sale s ON s.sale_id = i.sale_id
        WHERE i.invoice_id = p_invoice_id;

        IF v_found = 0 THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invoice not found';
        END IF;

        IF p_customer_id IS NOT NULL AND p_customer_id <> v_customer_id THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Customer does not match the invoice';
        END IF;
    ELSE
        SET v_customer_id = p_customer_id;
    END IF;

    IF p_document_type = 'PURCHASE' THEN
        SELECT COUNT(*) INTO v_found FROM purchase WHERE purchase_id = p_purchase_id;
        IF v_found = 0 THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Purchase not found';
        END IF;
    END IF;

    INSERT INTO document (
        document_type, invoice_id, purchase_id, customer_id,
        file_name, file_path, mime_type, file_size_bytes,
        checksum_sha256, uploaded_by
    ) VALUES (
        p_document_type,
        IF(p_document_type = 'INVOICE', p_invoice_id, NULL),
        IF(p_document_type = 'PURCHASE', p_purchase_id, NULL),
        v_customer_id,
        TRIM(p_file_name),
        TRIM(p_file_path),
        COALESCE(NULLIF(TRIM(p_mime_type), ''), 'application/pdf'),
        p_file_size_bytes,
        v_checksum,
        COALESCE(p_uploaded_by, @app_user_id)
    );

    SET p_document_id = LAST_INSERT_ID();
END$$
DELIMITER ;

-- ---------------------------------------------------------------------
-- 4. Trigger: trg_invoice_before_update
-- ---------------------------------------------------------------------
-- An issued invoice is a legal record: its number, sale, amount and issue
-- time never change. Only ISSUED -> VOID is allowed, and a VOID invoice
-- cannot be brought back.
-- ---------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_invoice_before_update;

DELIMITER $$
CREATE TRIGGER trg_invoice_before_update
BEFORE UPDATE ON invoice
FOR EACH ROW
BEGIN
    IF NOT (NEW.invoice_no   <=> OLD.invoice_no)
       OR NOT (NEW.sale_id      <=> OLD.sale_id)
       OR NOT (NEW.total_amount <=> OLD.total_amount)
       OR NOT (NEW.issued_at    <=> OLD.issued_at) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Issued invoices cannot be changed; only the status can move from ISSUED to VOID';
    END IF;

    IF OLD.status = 'VOID' AND NEW.status <> 'VOID' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A void invoice cannot be re-issued';
    END IF;
END$$
DELIMITER ;

-- ---------------------------------------------------------------------
-- 5. Trigger: trg_invoice_before_delete
-- ---------------------------------------------------------------------
-- Deleting an invoice would leave a hole in the number series.
-- ---------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_invoice_before_delete;

DELIMITER $$
CREATE TRIGGER trg_invoice_before_delete
BEFORE DELETE ON invoice
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invoices cannot be deleted; set the status to VOID instead';
END$$
DELIMITER ;

-- ---------------------------------------------------------------------
-- 6. Trigger: trg_document_before_update
-- ---------------------------------------------------------------------
-- The stored reference is what the checksum protects. Changing the path,
-- size or checksum would hide a replaced file, so those are fixed; a new
-- file means a new document row.
-- ---------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_document_before_update;

DELIMITER $$
CREATE TRIGGER trg_document_before_update
BEFORE UPDATE ON document
FOR EACH ROW
BEGIN
    IF NOT (NEW.file_path       <=> OLD.file_path)
       OR NOT (NEW.checksum_sha256 <=> OLD.checksum_sha256)
       OR NOT (NEW.file_size_bytes <=> OLD.file_size_bytes)
       OR NOT (NEW.document_type   <=> OLD.document_type)
       OR NOT (NEW.invoice_id      <=> OLD.invoice_id)
       OR NOT (NEW.created_at      <=> OLD.created_at) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Document file reference and checksum cannot be changed; register a new document instead';
    END IF;
END$$
DELIMITER ;

-- ---------------------------------------------------------------------
-- 7. View: v_invoice_summary
-- ---------------------------------------------------------------------
-- One row per invoice with the sale, customer and payment totals the
-- invoice list needs. Paid amount and latest document use correlated
-- subqueries (indexed by fk_payment_sale / fk_document_invoice), so the
-- view stays mergeable and a WHERE on issued_at / invoice_no still uses
-- the invoice indexes.
-- ---------------------------------------------------------------------
DROP VIEW IF EXISTS v_invoice_summary;

CREATE VIEW v_invoice_summary AS
SELECT
    i.invoice_id,
    i.invoice_no,
    i.issued_at,
    i.total_amount,
    i.status,
    s.sale_id,
    s.sale_no,
    s.sale_date,
    s.subtotal,
    s.discount_amount,
    (SELECT COALESCE(SUM(p.amount), 0)
       FROM payment p
      WHERE p.sale_id = s.sale_id)                        AS paid_amount,
    c.customer_id,
    CONCAT(c.first_name, ' ', c.last_name)                AS customer_name,
    c.nic                                                 AS customer_nic,
    c.phone                                               AS customer_phone,
    c.email                                               AS customer_email,
    c.address                                             AS customer_address,
    c.city                                                AS customer_city,
    u.full_name                                           AS sold_by_name,
    (SELECT MAX(d.document_id)
       FROM document d
      WHERE d.invoice_id = i.invoice_id)                  AS latest_document_id
FROM invoice i
INNER JOIN sale s      ON s.sale_id     = i.sale_id
INNER JOIN customer c  ON c.customer_id = s.customer_id
INNER JOIN app_user u  ON u.user_id     = s.created_by;

-- ---------------------------------------------------------------------
-- 8. View: v_document_search
-- ---------------------------------------------------------------------
-- Documents with the invoice number and customer details used by the
-- document search page.
-- ---------------------------------------------------------------------
DROP VIEW IF EXISTS v_document_search;

CREATE VIEW v_document_search AS
SELECT
    d.document_id,
    d.document_type,
    d.invoice_id,
    i.invoice_no,
    i.status                                              AS invoice_status,
    d.purchase_id,
    pu.purchase_no,
    d.customer_id,
    CONCAT(c.first_name, ' ', c.last_name)                AS customer_name,
    c.nic                                                 AS customer_nic,
    c.phone                                               AS customer_phone,
    d.file_name,
    d.file_path,
    d.mime_type,
    d.file_size_bytes,
    d.checksum_sha256,
    d.uploaded_by,
    u.full_name                                           AS uploaded_by_name,
    d.created_at
FROM document d
LEFT JOIN invoice  i  ON i.invoice_id   = d.invoice_id
LEFT JOIN purchase pu ON pu.purchase_id = d.purchase_id
LEFT JOIN customer c  ON c.customer_id  = d.customer_id
LEFT JOIN app_user u  ON u.user_id      = d.uploaded_by;

-- ---------------------------------------------------------------------
-- 9. View: v_invoice_document
-- ---------------------------------------------------------------------
-- Least-privilege version of v_document_search for the app_sales account:
-- invoice documents only, no purchase columns (sales staff may not see
-- supplier purchases). WITH CHECK OPTION is not needed: it is read-only
-- for app_sales (SELECT grant only).
-- ---------------------------------------------------------------------
DROP VIEW IF EXISTS v_invoice_document;

CREATE VIEW v_invoice_document AS
SELECT
    document_id,
    invoice_id,
    invoice_no,
    invoice_status,
    customer_id,
    customer_name,
    customer_nic,
    customer_phone,
    file_name,
    file_path,
    mime_type,
    file_size_bytes,
    checksum_sha256,
    uploaded_by_name,
    created_at
FROM v_document_search
WHERE document_type = 'INVOICE';

-- ---------------------------------------------------------------------
-- 10. View: v_sale_pending_invoice
-- ---------------------------------------------------------------------
-- Completed sales without an invoice, e.g. when PDF generation after a
-- sale failed. The invoices page lists them so staff can generate them.
-- ---------------------------------------------------------------------
DROP VIEW IF EXISTS v_sale_pending_invoice;

CREATE VIEW v_sale_pending_invoice AS
SELECT
    s.sale_id,
    s.sale_no,
    s.sale_date,
    s.total_amount,
    c.customer_id,
    CONCAT(c.first_name, ' ', c.last_name)                AS customer_name,
    c.phone                                               AS customer_phone
FROM sale s
INNER JOIN customer c ON c.customer_id = s.customer_id
WHERE s.status = 'COMPLETED'
  AND NOT EXISTS (SELECT 1 FROM invoice i WHERE i.sale_id = s.sale_id);
