-- Un aporte genera EXPENSE en "Ahorro" (SAVINGS); el retiro necesita el INCOME inverso
-- o el dinero se descuenta dos veces al gastarlo después de retirarlo.
INSERT INTO default_categories (name, icon, color, type, system_key, sort_order)
VALUES ('Retiro de ahorro', 'piggy-bank', '#009688', 'INCOME', 'SAVINGS_WITHDRAWAL', 50);

-- Los usuarios ya registrados no la tienen (el catálogo solo se copia al registrarse); se les añade aquí.
-- WHERE NOT EXISTS hace la migración repetible sin duplicar.
INSERT INTO categories (user_id, name, icon, color, type, system_default, system_key, sort_order)
SELECT u.id, 'Retiro de ahorro', 'piggy-bank', '#009688', 'INCOME', true, 'SAVINGS_WITHDRAWAL', 50
  FROM users u
 WHERE NOT EXISTS (
       SELECT 1 FROM categories c
        WHERE c.user_id = u.id
          AND c.system_key = 'SAVINGS_WITHDRAWAL');
