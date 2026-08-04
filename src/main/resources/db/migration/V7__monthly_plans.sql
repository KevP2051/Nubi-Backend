-- Pronóstico, no límite: el límite que genera alertas es budgets (V8).
CREATE TABLE monthly_plans (
    id               UUID          PRIMARY KEY DEFAULT uuidv7(),
    user_id          UUID          NOT NULL,

    -- Siempre día 1 del mes: más simple de indexar/comparar que un par (year, month).
    period           DATE          NOT NULL,

    expected_income  NUMERIC(19,4) NOT NULL DEFAULT 0,
    expected_expense NUMERIC(19,4) NOT NULL DEFAULT 0,
    expected_savings NUMERIC(19,4) NOT NULL DEFAULT 0,

    status           VARCHAR(10)   NOT NULL DEFAULT 'DRAFT',
    notes            TEXT,

    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT fk_plans_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_plans_user_period UNIQUE (user_id, period),
    CONSTRAINT ck_plans_status CHECK (status IN ('DRAFT', 'ACTIVE', 'CLOSED')),

    CONSTRAINT ck_plans_income_non_negative CHECK (expected_income >= 0),
    CONSTRAINT ck_plans_expense_non_negative CHECK (expected_expense >= 0),
    CONSTRAINT ck_plans_savings_non_negative CHECK (expected_savings >= 0),

    -- Sin esto, un INSERT con día != 1 crearía un "período" que la unicidad no ve como duplicado.
    CONSTRAINT ck_plans_period_is_first_day CHECK (EXTRACT(DAY FROM period) = 1)
);

COMMENT ON TABLE monthly_plans IS
    'Pronóstico mensual. No limita nada: eso es budgets. Ver decisión #4 del diseño.';
COMMENT ON COLUMN monthly_plans.period IS
    'Día 1 del mes planificado. El CHECK lo garantiza.';
COMMENT ON COLUMN monthly_plans.status IS
    'DRAFT: en preparación. ACTIVE: mes en curso. CLOSED: cerrado e inmutable.';

CREATE INDEX idx_plans_user_period ON monthly_plans (user_id, period DESC);


-- Detalle opcional por categoría; sin filas aquí, la comparación plan-vs-real es agregada.
CREATE TABLE monthly_plan_items (
    id              UUID          PRIMARY KEY DEFAULT uuidv7(),
    monthly_plan_id UUID          NOT NULL,
    category_id     UUID          NOT NULL,

    -- Denormalizado de categories.type, misma FK compuesta que transactions (ver V6).
    type            VARCHAR(10)   NOT NULL,

    expected_amount NUMERIC(19,4) NOT NULL,
    description     VARCHAR(255),

    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT fk_plan_items_plan FOREIGN KEY (monthly_plan_id) REFERENCES monthly_plans (id) ON DELETE CASCADE,
    CONSTRAINT fk_plan_items_category FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE RESTRICT,
    CONSTRAINT fk_plan_items_category_type FOREIGN KEY (category_id, type) REFERENCES categories (id, type),

    CONSTRAINT uq_plan_items_plan_category UNIQUE (monthly_plan_id, category_id),
    CONSTRAINT ck_plan_items_type CHECK (type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT ck_plan_items_amount_positive CHECK (expected_amount > 0)
);

CREATE INDEX idx_plan_items_plan ON monthly_plan_items (monthly_plan_id);
