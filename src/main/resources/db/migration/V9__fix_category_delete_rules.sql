-- RESTRICT en las FK a categories (V6-V8) bloqueaba también la cascada de borrado desde users.
-- Items y límites de plan/budget pasan a CASCADE (no existen fuera de su agregado);
-- transactions.category_id se queda en RESTRICT para no perder historial.
ALTER TABLE monthly_plan_items
    DROP CONSTRAINT fk_plan_items_category;

ALTER TABLE monthly_plan_items
    ADD CONSTRAINT fk_plan_items_category
        FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE CASCADE;

ALTER TABLE monthly_plan_items
    DROP CONSTRAINT fk_plan_items_category_type;

ALTER TABLE monthly_plan_items
    ADD CONSTRAINT fk_plan_items_category_type
        FOREIGN KEY (category_id, type) REFERENCES categories (id, type) ON DELETE CASCADE;

ALTER TABLE budget_category_limits
    DROP CONSTRAINT fk_limits_category;

ALTER TABLE budget_category_limits
    ADD CONSTRAINT fk_limits_category
        FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE CASCADE;

ALTER TABLE budget_category_limits
    DROP CONSTRAINT fk_limits_category_is_expense;

ALTER TABLE budget_category_limits
    ADD CONSTRAINT fk_limits_category_is_expense
        FOREIGN KEY (category_id, category_type) REFERENCES categories (id, type) ON DELETE CASCADE;

-- fk_transactions_category se mantiene en RESTRICT: es la red que impide borrar una categoría con movimientos.
ALTER TABLE transactions
    DROP CONSTRAINT fk_transactions_category_type;

ALTER TABLE transactions
    ADD CONSTRAINT fk_transactions_category_type
        FOREIGN KEY (category_id, type) REFERENCES categories (id, type) ON DELETE CASCADE;

COMMENT ON CONSTRAINT fk_transactions_category ON transactions IS
    'RESTRICT a propósito: borrar una categoría con movimientos perdería historial. Las categorías se archivan.';
