-- Límite de gasto, no pronóstico (ese es monthly_plans, V7). Sin spent_amount: el consumo se calcula con SUM sobre transactions.
CREATE TABLE budgets (
    id          UUID          PRIMARY KEY DEFAULT uuidv7(),
    user_id     UUID          NOT NULL,
    period      DATE          NOT NULL,

    -- Nullable: se puede presupuestar solo por categorías, sin tope general.
    total_limit NUMERIC(19,4),

    notes       TEXT,

    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT fk_budgets_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_budgets_user_period UNIQUE (user_id, period),
    CONSTRAINT ck_budgets_total_limit_positive CHECK (total_limit IS NULL OR total_limit > 0),
    CONSTRAINT ck_budgets_period_is_first_day CHECK (EXTRACT(DAY FROM period) = 1)
);

COMMENT ON TABLE budgets IS
    'Límite de gasto mensual. Sin spent_amount: el consumo se calcula sobre transactions.';
COMMENT ON COLUMN budgets.total_limit IS
    'Tope general del mes. Null = sin tope general, solo límites por categoría.';

CREATE INDEX idx_budgets_user_period ON budgets (user_id, period DESC);


CREATE TABLE budget_category_limits (
    id                      UUID          PRIMARY KEY DEFAULT uuidv7(),
    budget_id               UUID          NOT NULL,
    category_id             UUID          NOT NULL,

    -- Fija a 'EXPENSE'; junto con la FK compuesta de abajo hace imposible limitar una categoría de ingreso.
    category_type           VARCHAR(10)   NOT NULL DEFAULT 'EXPENSE',

    limit_amount            NUMERIC(19,4) NOT NULL,

    alert_threshold_percent SMALLINT      NOT NULL DEFAULT 80,

    created_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT fk_limits_budget FOREIGN KEY (budget_id) REFERENCES budgets (id) ON DELETE CASCADE,
    CONSTRAINT fk_limits_category FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE RESTRICT,
    CONSTRAINT fk_limits_category_is_expense FOREIGN KEY (category_id, category_type)
        REFERENCES categories (id, type),

    CONSTRAINT uq_limits_budget_category UNIQUE (budget_id, category_id),
    CONSTRAINT ck_limits_category_type CHECK (category_type = 'EXPENSE'),
    CONSTRAINT ck_limits_amount_positive CHECK (limit_amount > 0),
    CONSTRAINT ck_limits_threshold CHECK (alert_threshold_percent BETWEEN 1 AND 100)
);

COMMENT ON COLUMN budget_category_limits.category_type IS
    'Siempre EXPENSE. Existe para que la FK compuesta impida limitar categorías de ingreso.';
COMMENT ON COLUMN budget_category_limits.alert_threshold_percent IS
    'Umbral de WARNING. 80 = avisar al llegar al 80% del límite.';

CREATE INDEX idx_limits_budget ON budget_category_limits (budget_id);
