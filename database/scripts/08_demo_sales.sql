-- =====================================================================
-- SUNRA Showroom Management System - Part 8 demo data (NOT a migration)
-- File: database/scripts/08_demo_sales.sql
--
-- Purpose: a few sample sales so invoices and PDFs can be tried and
-- tested before Part 7 (sales) is merged. Development databases only.
--
-- Run as root (safe to run again; existing demo rows are kept):
--   docker exec -i sunra-mysql mysql -uroot -proot sunra_db < database/scripts/08_demo_sales.sql
--
-- NOTE: these rows are inserted directly, so inventory is NOT reduced.
-- Real sales must go through Part 7's sp_create_sale (which calls
-- sp_adjust_stock). Sale numbers use SL-DEMO-... so they never clash with
-- Part 7's SL-YYYY-NNNNNN numbers. To remove them, reset the database
-- (docker compose down -v): invoices cannot be deleted by design.
-- =====================================================================

SET @sales_user = (SELECT user_id FROM app_user WHERE username = 'sales1');

-- ---------------------------------------------------------------------
-- Sales (total_amount = subtotal - discount, enforced by chk_sale_total)
-- ---------------------------------------------------------------------
INSERT IGNORE INTO sale (sale_no, customer_id, sale_date, subtotal, discount_amount, total_amount, status, created_by) VALUES
    ('SL-DEMO-0001', 1, NOW() - INTERVAL 3 DAY,  485000.00, 10000.00, 475000.00, 'COMPLETED', @sales_user),
    ('SL-DEMO-0002', 2, NOW() - INTERVAL 2 DAY,  925000.00,     0.00, 925000.00, 'COMPLETED', @sales_user),
    ('SL-DEMO-0003', 3, NOW() - INTERVAL 1 DAY,  895000.00, 45000.00, 850000.00, 'COMPLETED', @sales_user),
    ('SL-DEMO-0004', 1, NOW() - INTERVAL 1 DAY,  595000.00,     0.00, 595000.00, 'CANCELLED', @sales_user);

-- ---------------------------------------------------------------------
-- Items (unit price = price at time of sale)
-- ---------------------------------------------------------------------
INSERT IGNORE INTO sale_item (sale_id, product_id, quantity, unit_price)
SELECT s.sale_id, v.product_id, v.quantity, v.unit_price
FROM (
    SELECT 'SL-DEMO-0001' AS sale_no, 1 AS product_id, 1 AS quantity, 485000.00 AS unit_price
    UNION ALL SELECT 'SL-DEMO-0002', 4, 2, 165000.00
    UNION ALL SELECT 'SL-DEMO-0002', 2, 1, 595000.00
    UNION ALL SELECT 'SL-DEMO-0003', 3, 1, 895000.00
    UNION ALL SELECT 'SL-DEMO-0004', 2, 1, 595000.00
) v
JOIN sale s ON s.sale_no = v.sale_no;

-- ---------------------------------------------------------------------
-- Payments (SL-DEMO-0002 is part-paid, so its invoice shows a balance due)
-- Only added once per sale.
-- ---------------------------------------------------------------------
INSERT INTO payment (sale_id, payment_method, amount, reference_no, paid_at)
SELECT s.sale_id, v.method, v.amount, v.ref, s.sale_date
FROM (
    SELECT 'SL-DEMO-0001' AS sale_no, 'CASH' AS method, 100000.00 AS amount, NULL AS ref
    UNION ALL SELECT 'SL-DEMO-0001', 'CARD',          375000.00, 'CARD-SLIP-4471'
    UNION ALL SELECT 'SL-DEMO-0002', 'BANK_TRANSFER', 500000.00, 'BOC-TRX-882910'
    UNION ALL SELECT 'SL-DEMO-0003', 'CASH',          850000.00, NULL
) v
JOIN sale s ON s.sale_no = v.sale_no
WHERE NOT EXISTS (SELECT 1 FROM payment p WHERE p.sale_id = s.sale_id);

SELECT sale_id, sale_no, customer_id, total_amount, status FROM sale WHERE sale_no LIKE 'SL-DEMO-%' ORDER BY sale_id;
