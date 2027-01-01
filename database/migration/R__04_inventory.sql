-- ============================================================
-- SUNRA Showroom Management System
-- Part 4: Inventory and Stock Movement
-- ============================================================


-- ============================================================
-- 1. Procedure: sp_adjust_stock
-- ============================================================

DROP PROCEDURE IF EXISTS sp_adjust_stock;

DELIMITER $$

CREATE PROCEDURE sp_adjust_stock(
    IN p_product_id INT UNSIGNED,
    IN p_qty_change INT,
    IN p_movement_type VARCHAR(20),
    IN p_ref_id INT UNSIGNED
)
MODIFIES SQL DATA
BEGIN
    DECLARE v_current_qty INT;
    DECLARE v_found BOOLEAN DEFAULT TRUE;
    DECLARE v_transaction_started BOOLEAN DEFAULT FALSE;

    DECLARE v_old_movement_type VARCHAR(20)
        DEFAULT @stock_movement_type;

    DECLARE v_old_reference_id INT UNSIGNED
        DEFAULT @stock_reference_id;

    -- Error handling
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        IF v_transaction_started THEN
            ROLLBACK;
        END IF;

        SET @stock_movement_type = v_old_movement_type;
        SET @stock_reference_id = v_old_reference_id;

        RESIGNAL;
    END;

    DECLARE CONTINUE HANDLER FOR NOT FOUND
        SET v_found = FALSE;


    -- Validate inputs

    IF p_product_id IS NULL THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Product ID is required';
    END IF;

    IF p_qty_change IS NULL OR p_qty_change = 0 THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Quantity change cannot be zero';
    END IF;

    IF p_movement_type IS NULL OR
       p_movement_type NOT IN
       ('PURCHASE', 'SALE', 'ADJUSTMENT', 'RETURN', 'INITIAL') THEN

        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Invalid stock movement type';
    END IF;


    -- Start transaction

    START TRANSACTION;

    SET v_transaction_started = TRUE;


    -- Lock and retrieve inventory record

    SELECT quantity_on_hand
    INTO v_current_qty
    FROM inventory
    WHERE product_id = p_product_id
    FOR UPDATE;


    IF NOT v_found THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Inventory record not found';
    END IF;


    -- Prevent negative stock

    IF v_current_qty + p_qty_change < 0 THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Insufficient stock quantity';
    END IF;


    -- Set session context for trigger

    SET @stock_movement_type = p_movement_type;
    SET @stock_reference_id = p_ref_id;


    -- Update inventory

    UPDATE inventory
    SET quantity_on_hand = quantity_on_hand + p_qty_change
    WHERE product_id = p_product_id;


    -- Restore previous session values

    SET @stock_movement_type = v_old_movement_type;
    SET @stock_reference_id = v_old_reference_id;


    -- Commit transaction

    COMMIT;

    SET v_transaction_started = FALSE;

END$$

DELIMITER ;
