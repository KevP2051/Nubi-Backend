-- Registra los DELETE para que un cliente offline se entere de qué desapareció al sincronizar.
-- Tabla aparte en vez de deleted_at por columna: evita añadir "AND deleted_at IS NULL" a toda
-- consulta existente. Las categorías no aparecen: se archivan, no se borran.
CREATE TABLE sync_tombstones (
    -- Surrogate: la terna (user_id, entity_type, entity_id) ya es única; el UUID sirve de desempate estable para el keyset.
    id          UUID        PRIMARY KEY DEFAULT uuidv7(),

    user_id     UUID        NOT NULL,
    entity_type VARCHAR(32) NOT NULL,
    entity_id   UUID        NOT NULL,

    -- Lo pone la aplicación, no now(): debe compararse con los mismos updated_at que escribe JPA.
    deleted_at  TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_tombstones_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,

    -- Un push reintentado refresca la lápida en vez de duplicarla.
    CONSTRAINT uq_tombstones_entity UNIQUE (user_id, entity_type, entity_id),

    CONSTRAINT ck_tombstones_entity_type CHECK (entity_type IN (
        'TRANSACTION', 'BUDGET', 'MONTHLY_PLAN', 'RECURRING',
        'SAVINGS_GOAL', 'SAVINGS_CONTRIBUTION', 'TEMPLATE', 'NOTIFICATION'
    ))
);

CREATE INDEX idx_tombstones_user_deleted ON sync_tombstones (user_id, deleted_at, id);

CREATE INDEX idx_tombstones_deleted ON sync_tombstones (deleted_at);

COMMENT ON TABLE sync_tombstones IS
    'Registro de borrados para el delta de sincronización. Retención 90 días: un cliente con una marca de agua más antigua debe rehacer su base local desde cero.';
