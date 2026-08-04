CREATE TABLE categories (
    id             UUID        PRIMARY KEY DEFAULT uuidv7(),
    user_id        UUID        NOT NULL,
    name           VARCHAR(60) NOT NULL,
    icon           VARCHAR(50) NOT NULL,
    color          VARCHAR(7)  NOT NULL,
    type           VARCHAR(10) NOT NULL,
    system_default BOOLEAN     NOT NULL DEFAULT false,
    system_key     VARCHAR(30),
    sort_order     SMALLINT    NOT NULL DEFAULT 0,
    archived_at    TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT fk_categories_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_categories_type CHECK (type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT ck_categories_color CHECK (color ~ '^#[0-9A-F]{6}$')
);

-- Único por (usuario, nombre en minúsculas, tipo); parcial para no bloquear el nombre tras archivar.
CREATE UNIQUE INDEX uq_categories_user_name_type
    ON categories (user_id, lower(name), type)
    WHERE archived_at IS NULL;

-- Un usuario no puede tener dos categorías con el mismo system_key.
CREATE UNIQUE INDEX uq_categories_user_system_key
    ON categories (user_id, system_key)
    WHERE system_key IS NOT NULL;

CREATE INDEX idx_categories_user_type
    ON categories (user_id, type)
    WHERE archived_at IS NULL;

COMMENT ON COLUMN categories.system_default IS
    'true si vino de la copia inicial del catálogo. Informativo: no limita lo que el usuario puede hacer con ella.';
COMMENT ON COLUMN categories.archived_at IS
    'Borrado lógico. Una categoría archivada desaparece de los selectores pero sigue resolviendo en el historial y los reportes.';
COMMENT ON COLUMN categories.system_key IS
    'Identificador estable para las categorías que la app localiza por función y no por nombre. Hoy solo SAVINGS.';
