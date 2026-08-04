-- Una meta de ahorro no es una cuenta, es un apartado contable. Sin current_amount: se calcula sumando las contribuciones.
CREATE TABLE savings_goals (
    id            UUID          PRIMARY KEY DEFAULT uuidv7(),
    user_id       UUID          NOT NULL,

    name          VARCHAR(100)  NOT NULL,
    description   VARCHAR(255),

    target_amount NUMERIC(19,4) NOT NULL,

    -- Nullable: no toda meta tiene fecha ("un fondo de emergencia").
    target_date   DATE,

    icon          VARCHAR(50)   NOT NULL DEFAULT 'piggy-bank',
    color         VARCHAR(7)    NOT NULL DEFAULT '#009688',

    status        VARCHAR(10)   NOT NULL DEFAULT 'ACTIVE',
    completed_at  TIMESTAMPTZ,

    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT fk_goals_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_goals_target_positive CHECK (target_amount > 0),
    CONSTRAINT ck_goals_status CHECK (status IN ('ACTIVE', 'COMPLETED', 'CANCELLED')),
    CONSTRAINT ck_goals_color CHECK (color ~ '^#[0-9A-F]{6}$'),
    -- Coherencia: COMPLETED tiene fecha de logro; el resto no.
    CONSTRAINT ck_goals_completed_at CHECK (
        (status = 'COMPLETED' AND completed_at IS NOT NULL)
        OR (status <> 'COMPLETED' AND completed_at IS NULL))
);

CREATE UNIQUE INDEX uq_goals_user_name ON savings_goals (user_id, lower(name))
    WHERE status <> 'CANCELLED';

CREATE INDEX idx_goals_user_status ON savings_goals (user_id, status);

COMMENT ON TABLE savings_goals IS
    'Apartado contable, no una cuenta. Sin current_amount: se calcula desde las contribuciones.';


CREATE TABLE savings_contributions (
    id                UUID          PRIMARY KEY DEFAULT uuidv7(),
    savings_goal_id   UUID          NOT NULL,
    user_id           UUID          NOT NULL,

    type              VARCHAR(10)   NOT NULL,

    -- Siempre positivo; el signo lo aporta 'type', misma regla que transactions.
    amount            NUMERIC(19,4) NOT NULL,

    contribution_date DATE          NOT NULL,

    -- Null si el aporte es solo un apartado contable (createTransaction=false).
    transaction_id    UUID,

    notes             TEXT,

    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT fk_contributions_goal FOREIGN KEY (savings_goal_id)
        REFERENCES savings_goals (id) ON DELETE CASCADE,
    CONSTRAINT fk_contributions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,

    -- CASCADE, no SET NULL: a diferencia de las ocurrencias recurrentes, la contribución no debe sobrevivir a su transacción.
    CONSTRAINT fk_contributions_transaction FOREIGN KEY (transaction_id)
        REFERENCES transactions (id) ON DELETE CASCADE,

    CONSTRAINT ck_contributions_type CHECK (type IN ('DEPOSIT', 'WITHDRAWAL')),
    CONSTRAINT ck_contributions_amount_positive CHECK (amount > 0)
);

CREATE INDEX idx_contributions_goal ON savings_contributions (savings_goal_id, contribution_date DESC);
CREATE INDEX idx_contributions_transaction ON savings_contributions (transaction_id)
    WHERE transaction_id IS NOT NULL;

COMMENT ON COLUMN savings_contributions.transaction_id IS
    'La transacción que movió el dinero real. Null si el aporte es solo contable.';
