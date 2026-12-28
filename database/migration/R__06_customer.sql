

DROP PROCEDURE IF EXISTS sp_search_customer;

CREATE PROCEDURE sp_search_customer(
    IN p_keyword VARCHAR(100)
)
SQL SECURITY INVOKER
READS SQL DATA

SELECT customer_id, nic, first_name, last_name,
       phone, email, address, city,
       is_active, created_at, updated_at
FROM customer
WHERE is_active = TRUE
AND (
    first_name LIKE CONCAT(
        REPLACE(REPLACE(REPLACE(
            TRIM(COALESCE(p_keyword,'')),
            '!', '!!'), '%', '!%'), '_', '!_'),
        '%'
    ) ESCAPE '!'
       OR last_name LIKE CONCAT(
        REPLACE(REPLACE(REPLACE(
            TRIM(COALESCE(p_keyword,'')),
            '!', '!!'), '%', '!%'), '_', '!_'),
        '%'
    ) ESCAPE '!'

    -- Full name search
    OR CONCAT(first_name, ' ', last_name) LIKE CONCAT(
        REPLACE(REPLACE(REPLACE(
            TRIM(COALESCE(p_keyword,'')),
            '!', '!!'), '%', '!%'), '_', '!_'),
        '%'
    ) ESCAPE '!'

    OR nic = TRIM(p_keyword)
    OR phone = TRIM(p_keyword)
)
ORDER BY first_name, last_name, customer_id;


-- 02. Customer Purchase History View

DROP VIEW IF EXISTS v_customer_purchase_history;

CREATE SQL SECURITY INVOKER
VIEW v_customer_purchase_history AS

SELECT
    c.customer_id,
    CONCAT(c.first_name, ' ', c.last_name)
        AS customer_name,
    s.sale_id,
    s.sale_no,
    s.sale_date,
    si.sale_item_id,
    pr.product_id,
    pr.model_code,
    pr.name AS product_name,
    si.quantity,
    si.unit_price,
    si.line_total,
    s.total_amount,
    s.status

FROM customer AS c

INNER JOIN sale AS s
    ON c.customer_id = s.customer_id

INNER JOIN sale_item AS si
    ON s.sale_id = si.sale_id

INNER JOIN product AS pr
    ON si.product_id = pr.product_id

WHERE s.status = 'COMPLETED';