CREATE TABLE refresh_tokens (
    id         UUID         PRIMARY KEY DEFAULT uuidv7(),
    user_id    UUID         NOT NULL,
    token_hash VARCHAR(64)  NOT NULL,
    expires_at TIMESTAMPTZ  NOT NULL,
    revoked_at TIMESTAMPTZ,
    user_agent VARCHAR(255),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT fk_refresh_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_refresh_hash UNIQUE (token_hash)
);

COMMENT ON COLUMN refresh_tokens.token_hash IS 'SHA-256 en hex del token. El valor en claro solo existe en el cliente.';

-- Índice parcial: solo tokens vivos, los revocados no interesan para esta búsqueda.
CREATE INDEX idx_refresh_user_active ON refresh_tokens (user_id) WHERE revoked_at IS NULL;
CREATE INDEX idx_refresh_expires ON refresh_tokens (expires_at) WHERE revoked_at IS NULL;


CREATE TABLE password_reset_tokens (
    id         UUID        PRIMARY KEY DEFAULT uuidv7(),
    user_id    UUID        NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT fk_reset_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_reset_hash UNIQUE (token_hash)
);

COMMENT ON COLUMN password_reset_tokens.used_at IS 'Marca de un solo uso: un token ya usado no vuelve a servir.';

CREATE INDEX idx_reset_user_active ON password_reset_tokens (user_id) WHERE used_at IS NULL;
