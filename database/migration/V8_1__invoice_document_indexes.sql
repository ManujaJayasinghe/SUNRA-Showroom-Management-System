-- =====================================================================
-- Part 8: Invoices and digital documents - constraints and indexes
-- File: database/migration/V8_1__invoice_document_indexes.sql
-- Tables invoice, invoice_sequence and document are created in
-- V1_0__schema.sql (Part 1). This file only adds Part 8's extra rules.
-- Do NOT edit after it has been pushed: add V8_2__... instead.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. Data rules (CHECK constraints)
-- ---------------------------------------------------------------------
-- Invoice numbers always look like INV-2026-000123 (year + 6 digits).
-- 'c' = case-sensitive match, so 'inv-2026-000123' is rejected.
ALTER TABLE invoice
    ADD CONSTRAINT chk_invoice_no_format
        CHECK (REGEXP_LIKE(invoice_no, '^INV-[0-9]{4}-[0-9]{6}$', 'c'));

-- One counter row per calendar year; the counter can never go negative
-- (column is UNSIGNED) and never past the 6-digit range of the number.
ALTER TABLE invoice_sequence
    ADD CONSTRAINT chk_invoice_sequence_year   CHECK (seq_year BETWEEN 2000 AND 2999),
    ADD CONSTRAINT chk_invoice_sequence_number CHECK (last_number <= 999999);

-- SHA-256 is stored as 64 lowercase hex characters; empty files are not documents.
ALTER TABLE document
    ADD CONSTRAINT chk_document_checksum
        CHECK (REGEXP_LIKE(checksum_sha256, '^[0-9a-f]{64}$', 'c')),
    ADD CONSTRAINT chk_document_size CHECK (file_size_bytes > 0);

-- ---------------------------------------------------------------------
-- 2. Search indexes
-- ---------------------------------------------------------------------
-- Searching by invoice number already uses uq_invoice_no (UNIQUE index),
-- including prefix searches such as invoice_no LIKE 'INV-2026-0001%'.

-- Invoice list filtered by date range, newest first
CREATE INDEX idx_invoice_issued_at ON invoice (issued_at);

-- Invoice list filtered by status (ISSUED / VOID) and date
CREATE INDEX idx_invoice_status_issued_at ON invoice (status, issued_at);

-- Document search by date range
CREATE INDEX idx_document_created_at ON document (created_at);

-- Document search by customer, newest first. Also serves the customer FK,
-- so InnoDB can drop the index it created automatically for fk_document_customer.
CREATE INDEX idx_document_customer_created_at ON document (customer_id, created_at);

-- Document search by type (INVOICE / PURCHASE / OTHER) and date; sales
-- staff only see INVOICE documents, so this filter is on every sales query.
CREATE INDEX idx_document_type_created_at ON document (document_type, created_at);

-- Documents of one invoice: no new index needed. The index InnoDB created
-- for fk_document_invoice is (invoice_id) and every InnoDB secondary index
-- also stores the primary key, so it already works as (invoice_id, document_id)
-- for "latest document of this invoice" (ORDER BY document_id DESC LIMIT 1).
