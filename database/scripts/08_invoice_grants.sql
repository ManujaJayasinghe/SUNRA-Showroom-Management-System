-- =====================================================================
-- SUNRA Showroom Management System - Part 8 grants for invoice routines
-- File: database/scripts/08_invoice_grants.sql
--
-- Gives Part 2's least-privilege accounts access to Part 8's routines and
-- views. Run as root AFTER:
--   1. database/scripts/02_create_mysql_users.sql (creates the accounts)
--   2. the backend has started once (Flyway created R__08_invoice.sql objects;
--      GRANT on a routine that does not exist yet fails with ERROR 1305)
--
--   docker exec -i sunra-mysql mysql -uroot -proot sunra_db < database/scripts/08_invoice_grants.sql
--
-- Why EXECUTE is enough: the routines are SQL SECURITY DEFINER, so they run
-- with the definer's (sunra_app) rights. app_sales never gets direct write
-- access to invoice_sequence, so it cannot reset or skip invoice numbers;
-- it can only take the next one through sp_generate_invoice.
-- app_stock gets nothing here: stock staff have no access to sales,
-- invoices or customer documents.
-- =====================================================================

-- Invoice creation and document registration (sales staff and admin)
GRANT EXECUTE ON PROCEDURE sunra_db.sp_generate_invoice  TO 'app_sales'@'%', 'app_admin'@'%';
GRANT EXECUTE ON PROCEDURE sunra_db.sp_register_document TO 'app_sales'@'%', 'app_admin'@'%';

-- Numbering function: admin only. Sales staff get numbers only through
-- sp_generate_invoice, so a number is never taken without an invoice row.
GRANT EXECUTE ON FUNCTION  sunra_db.fn_next_invoice_no   TO 'app_admin'@'%';

-- Read-only search views
GRANT SELECT ON sunra_db.v_invoice_summary      TO 'app_sales'@'%', 'app_admin'@'%';
GRANT SELECT ON sunra_db.v_invoice_document     TO 'app_sales'@'%', 'app_admin'@'%';
GRANT SELECT ON sunra_db.v_sale_pending_invoice TO 'app_sales'@'%', 'app_admin'@'%';

-- All document types (including PURCHASE documents with supplier details):
-- admin only. Sales staff use v_invoice_document above.
GRANT SELECT ON sunra_db.v_document_search      TO 'app_admin'@'%';

-- No grant on invoice_sequence for app_sales: direct reads/writes are denied.

FLUSH PRIVILEGES;

SHOW GRANTS FOR 'app_sales'@'%';
SHOW GRANTS FOR 'app_admin'@'%';
