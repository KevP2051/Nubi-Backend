CREATE TABLE notifications (
    id         UUID         PRIMARY KEY DEFAULT uuidv7(),
    user_id    UUID         NOT NULL,

    type       VARCHAR(40)  NOT NULL,
    title      VARCHAR(120) NOT NULL,
    message    VARCHAR(500) NOT NULL,

    -- jsonb y no columnas fijas: cada tipo apunta a algo distinto (presupuesto, meta, ocurrencia).
    payload    JSONB,

    read_at    TIMESTAMPTZ,

    -- Incluye el período (ej. "budget-threshold:{categoryId}:2026-07"): el índice único de abajo
    -- descarta reintentos del mismo aviso en vez de repetirlo cada día.
    dedupe_key VARCHAR(120) NOT NULL,

    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_notifications_type CHECK (type IN (
        'BUDGET_THRESHOLD',
        'BUDGET_EXCEEDED',
        'UPCOMING_RECURRING',
        'RECURRING_PENDING',
        'SAVINGS_GOAL_REACHED',
        'SAVINGS_GOAL_REMINDER',
        'NEW_PERIOD'))
);

CREATE UNIQUE INDEX uq_notifications_user_dedupe ON notifications (user_id, dedupe_key);

-- Parcial: solo lo no leído, no crece con el histórico.
CREATE INDEX idx_notifications_user_unread ON notifications (user_id)
    WHERE read_at IS NULL;

CREATE INDEX idx_notifications_user_created ON notifications (user_id, created_at DESC);

COMMENT ON COLUMN notifications.dedupe_key IS
    'Identidad lógica del aviso, con el período incluido. Impide repetir la misma alerta cada día.';
COMMENT ON COLUMN notifications.payload IS
    'Deep-link: a qué recurso apunta. Su forma depende del type.';


CREATE TABLE notification_preferences (
    id         UUID        PRIMARY KEY DEFAULT uuidv7(),
    user_id    UUID        NOT NULL,
    type       VARCHAR(40) NOT NULL,
    enabled    BOOLEAN     NOT NULL DEFAULT true,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT fk_notif_prefs_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_notif_prefs_user_type UNIQUE (user_id, type),
    CONSTRAINT ck_notif_prefs_type CHECK (type IN (
        'BUDGET_THRESHOLD',
        'BUDGET_EXCEEDED',
        'UPCOMING_RECURRING',
        'RECURRING_PENDING',
        'SAVINGS_GOAL_REACHED',
        'SAVINGS_GOAL_REMINDER',
        'NEW_PERIOD'))
);

COMMENT ON TABLE notification_preferences IS
    'Solo se guarda lo que el usuario DESACTIVA: la ausencia de fila significa activado. Ver NotificationService.';
