-- Tabla caliente: balance, presupuestos, dashboard y reportes se calculan desde aquí, sin agregados almacenados.

-- Requerido por la FK compuesta de abajo: Postgres necesita (id, type) único en el destino.
ALTER TABLE categories
    ADD CONSTRAINT uq_categories_id_type UNIQUE (id, type);


CREATE TABLE transactions (
    id                  UUID          PRIMARY KEY DEFAULT uuidv7(),
    user_id             UUID          NOT NULL,
    category_id         UUID          NOT NULL,

    -- Denormalizado desde categories.type para evitar el join en cada reporte; la FK compuesta de abajo lo mantiene en sincronía.
    type                VARCHAR(10)   NOT NULL,

    -- NUMERIC(19,4), no float/double: evita el error de redondeo binario acumulado. Escala 4 para divisas con más decimales.
    amount              NUMERIC(19,4) NOT NULL,

    -- Snapshot de la divisa al registrar: no cambia si el usuario cambia su preferencia después.
    currency            VARCHAR(3)    NOT NULL,

    -- DATE, no TIMESTAMPTZ: es el día del calendario del usuario, no un instante. created_at guarda la hora de registro.
    transaction_date    DATE          NOT NULL,

    description         VARCHAR(255)  NOT NULL,
    notes               TEXT,

    source              VARCHAR(20)   NOT NULL DEFAULT 'MANUAL',
    source_reference_id UUID,

    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT fk_transactions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,

    -- RESTRICT, no CASCADE: borrar una categoría no puede arrastrar los movimientos del usuario.
    CONSTRAINT fk_transactions_category FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE RESTRICT,

    -- Garantiza a nivel de motor que type coincide con el de su categoría; imposible insertar la contradicción.
    CONSTRAINT fk_transactions_category_type FOREIGN KEY (category_id, type)
        REFERENCES categories (id, type),

    CONSTRAINT ck_transactions_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_transactions_type CHECK (type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT ck_transactions_source CHECK (source IN ('MANUAL', 'RECURRING', 'TEMPLATE', 'IMPORT', 'AI')),
    CONSTRAINT ck_transactions_currency CHECK (currency ~ '^[A-Z]{3}$')
);

COMMENT ON COLUMN transactions.type IS
    'Denormalizado de categories.type. La FK compuesta fk_transactions_category_type impide que difieran.';
COMMENT ON COLUMN transactions.amount IS
    'Siempre positivo. El signo lo determina type.';
COMMENT ON COLUMN transactions.transaction_date IS
    'Día del movimiento en el calendario del usuario. Se permiten fechas futuras, pero el balance actual solo cuenta hasta hoy.';
COMMENT ON COLUMN transactions.source_reference_id IS
    'Id de la regla recurrente, plantilla o draft de IA que originó el movimiento. Null si es manual.';


-- DESC porque la consulta más frecuente es "mis movimientos, recientes primero".
CREATE INDEX idx_tx_user_date ON transactions (user_id, transaction_date DESC);

CREATE INDEX idx_tx_user_type_date ON transactions (user_id, type, transaction_date);

CREATE INDEX idx_tx_user_category_date ON transactions (user_id, category_id, transaction_date);

-- GIN + trigramas: el patrón de búsqueda es '%texto%', un B-tree solo sirve para prefijos.
CREATE INDEX idx_tx_description_trgm ON transactions USING gin (lower(description) gin_trgm_ops);
