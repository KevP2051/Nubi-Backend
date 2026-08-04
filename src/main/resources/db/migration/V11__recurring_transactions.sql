CREATE TABLE recurring_transactions (
    id                   UUID          PRIMARY KEY DEFAULT uuidv7(),
    user_id              UUID          NOT NULL,
    category_id          UUID          NOT NULL,
    type                 VARCHAR(10)   NOT NULL,

    amount               NUMERIC(19,4) NOT NULL,
    description          VARCHAR(255)  NOT NULL,
    notes                TEXT,

    frequency            VARCHAR(15)   NOT NULL,

    -- Multiplicador de frequency: MONTHLY + interval_count=2 = cada dos meses.
    interval_count       SMALLINT      NOT NULL DEFAULT 1,

    start_date           DATE          NOT NULL,

    -- Ambos opcionales; sin ninguno la regla es indefinida.
    end_date             DATE,
    max_occurrences      INTEGER,

    occurrences_created  INTEGER       NOT NULL DEFAULT 0,

    next_occurrence_date DATE,

    last_generated_date  DATE,

    -- false por defecto: crea ocurrencia PENDING para confirmar, en vez de inventar dinero en el balance sin autorización.
    auto_post            BOOLEAN       NOT NULL DEFAULT false,

    active               BOOLEAN       NOT NULL DEFAULT true,

    created_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT fk_recurring_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_recurring_category FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE CASCADE,
    CONSTRAINT fk_recurring_category_type FOREIGN KEY (category_id, type)
        REFERENCES categories (id, type) ON DELETE CASCADE,

    CONSTRAINT ck_recurring_type CHECK (type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT ck_recurring_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_recurring_frequency CHECK (frequency IN ('WEEKLY', 'MONTHLY', 'QUARTERLY', 'SEMIANNUAL', 'ANNUAL')),
    CONSTRAINT ck_recurring_interval CHECK (interval_count BETWEEN 1 AND 100),
    CONSTRAINT ck_recurring_max_occurrences CHECK (max_occurrences IS NULL OR max_occurrences > 0),
    CONSTRAINT ck_recurring_occurrences_created CHECK (occurrences_created >= 0),
    CONSTRAINT ck_recurring_end_after_start CHECK (end_date IS NULL OR end_date >= start_date)
);

COMMENT ON COLUMN recurring_transactions.next_occurrence_date IS
    'Campo motor del scheduler. Null cuando la regla se agotó. Se recalcula tras cada generación.';
COMMENT ON COLUMN recurring_transactions.auto_post IS
    'false: crea ocurrencia PENDING para confirmar. true: crea la transacción directamente.';
COMMENT ON COLUMN recurring_transactions.interval_count IS
    'Multiplicador de la frecuencia. MONTHLY + 2 = cada dos meses.';

-- Parcial: el scheduler solo mira reglas activas con fecha pendiente, así no depende del tamaño de la tabla.
CREATE INDEX idx_recurring_next_due ON recurring_transactions (next_occurrence_date)
    WHERE active AND next_occurrence_date IS NOT NULL;

CREATE INDEX idx_recurring_user ON recurring_transactions (user_id, active);


-- Ocurrencias: la pieza que hace idempotente al scheduler.
CREATE TABLE recurring_occurrences (
    id                        UUID        PRIMARY KEY DEFAULT uuidv7(),
    recurring_transaction_id  UUID        NOT NULL,

    scheduled_date            DATE        NOT NULL,

    -- Null mientras está PENDING o si se descartó.
    transaction_id            UUID,

    status                    VARCHAR(10) NOT NULL DEFAULT 'PENDING',

    created_at                TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT fk_occurrences_recurring FOREIGN KEY (recurring_transaction_id)
        REFERENCES recurring_transactions (id) ON DELETE CASCADE,

    -- SET NULL, no CASCADE: si se borra la transacción generada, la ocurrencia sobrevive (si no, el scheduler la regeneraría).
    CONSTRAINT fk_occurrences_transaction FOREIGN KEY (transaction_id)
        REFERENCES transactions (id) ON DELETE SET NULL,

    -- Una regla no puede tener dos ocurrencias en la misma fecha: es lo que hace idempotente al scheduler.
    CONSTRAINT uq_occurrences_recurring_date UNIQUE (recurring_transaction_id, scheduled_date),

    CONSTRAINT ck_occurrences_status CHECK (status IN ('PENDING', 'CONFIRMED', 'SKIPPED')),

    -- Se elimina en V15: contradice el ON DELETE SET NULL de arriba. Se deja intacta para no romper el checksum ya aplicado.
    CONSTRAINT ck_occurrences_confirmed_has_transaction
        CHECK (status <> 'CONFIRMED' OR transaction_id IS NOT NULL),

    CONSTRAINT ck_occurrences_pending_has_no_transaction
        CHECK (status <> 'PENDING' OR transaction_id IS NULL)
);

COMMENT ON CONSTRAINT uq_occurrences_recurring_date ON recurring_occurrences IS
    'Idempotencia del scheduler: garantiza que correr dos veces no duplica movimientos.';

CREATE INDEX idx_occurrences_recurring ON recurring_occurrences (recurring_transaction_id, scheduled_date DESC);

CREATE INDEX idx_occurrences_pending ON recurring_occurrences (recurring_transaction_id)
    WHERE status = 'PENDING';
