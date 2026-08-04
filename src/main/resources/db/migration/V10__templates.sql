-- Una plantilla es una colección de movimientos reutilizables (uno o varios).
CREATE TABLE templates (
    id          UUID         PRIMARY KEY DEFAULT uuidv7(),
    user_id     UUID         NOT NULL,
    name        VARCHAR(60)  NOT NULL,
    description VARCHAR(255),
    icon        VARCHAR(50)  NOT NULL DEFAULT 'file-text',
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT fk_templates_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX uq_templates_user_name ON templates (user_id, lower(name));

COMMENT ON TABLE templates IS 'Colección de movimientos reutilizables.';


CREATE TABLE template_items (
    id           UUID          PRIMARY KEY DEFAULT uuidv7(),
    template_id  UUID          NOT NULL,
    category_id  UUID          NOT NULL,

    type         VARCHAR(10)   NOT NULL,

    -- Nullable: gastos como la factura de la luz varían de importe; se indica al aplicar la plantilla.
    amount       NUMERIC(19,4),

    description  VARCHAR(255)  NOT NULL,

    -- Día del mes habitual; nullable, sin él va al día 1.
    day_of_month SMALLINT,

    sort_order   SMALLINT      NOT NULL DEFAULT 0,

    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT fk_template_items_template FOREIGN KEY (template_id) REFERENCES templates (id) ON DELETE CASCADE,
    -- CASCADE, no RESTRICT: ver V9, un ítem de plantilla no tiene vida propia.
    CONSTRAINT fk_template_items_category FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE CASCADE,
    CONSTRAINT fk_template_items_category_type FOREIGN KEY (category_id, type)
        REFERENCES categories (id, type) ON DELETE CASCADE,

    CONSTRAINT ck_template_items_type CHECK (type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT ck_template_items_amount CHECK (amount IS NULL OR amount > 0),
    CONSTRAINT ck_template_items_day CHECK (day_of_month IS NULL OR day_of_month BETWEEN 1 AND 31)
);

CREATE INDEX idx_template_items_template ON template_items (template_id);

COMMENT ON COLUMN template_items.amount IS
    'Null si el importe varía cada mes (ej. la factura de la luz). Se pide al aplicar.';
COMMENT ON COLUMN template_items.day_of_month IS
    'Día habitual. Se recorta al último día real del mes destino (31 -> 30 en abril).';
