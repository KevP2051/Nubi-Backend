-- La V11 tenía dos reglas incompatibles: ON DELETE SET NULL en transaction_id y un CHECK que exige
-- transaction_id NOT NULL cuando CONFIRMED. Borrar la transacción generaba (CONFIRMED, NULL) y el
-- CHECK lo rechazaba con 500. Ese estado es legítimo (movimiento borrado después de confirmarse), así
-- que se elimina el CHECK; el de PENDING se conserva porque no tiene este conflicto.
ALTER TABLE recurring_occurrences
    DROP CONSTRAINT ck_occurrences_confirmed_has_transaction;

COMMENT ON COLUMN recurring_occurrences.transaction_id IS
    'La transacción materializada. Null si está PENDING, si se descartó, o si estaba CONFIRMED y el usuario borró el movimiento después (ON DELETE SET NULL).';
