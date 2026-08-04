CREATE TABLE users (
    id            UUID         PRIMARY KEY DEFAULT uuidv7(),
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(60)  NOT NULL,
    full_name     VARCHAR(120) NOT NULL,
    status        VARCHAR(30)  NOT NULL DEFAULT 'ACTIVE',
    last_login_at TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'PENDING_VERIFICATION')),
    CONSTRAINT ck_users_email_format CHECK (position('@' IN email) > 1)
);

-- Unicidad sobre lower(email): impide duplicados aunque algo se salte la normalización de la app.
CREATE UNIQUE INDEX uq_users_email_lower ON users (lower(email));

COMMENT ON COLUMN users.password_hash IS 'BCrypt, 60 chars fijos';


CREATE TABLE user_preferences (
    id              UUID        PRIMARY KEY DEFAULT uuidv7(),
    user_id         UUID        NOT NULL,
    -- VARCHAR y no CHAR: CHAR(3) se reporta como bpchar y ddl-auto=validate lo rechaza.
    currency        VARCHAR(3)  NOT NULL DEFAULT 'COP',
    locale          VARCHAR(10) NOT NULL DEFAULT 'es-CO',
    timezone        VARCHAR(50) NOT NULL DEFAULT 'America/Bogota',
    week_start_day  VARCHAR(10) NOT NULL DEFAULT 'MONDAY',
    month_start_day SMALLINT    NOT NULL DEFAULT 1,
    theme           VARCHAR(10) NOT NULL DEFAULT 'SYSTEM',
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT fk_prefs_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_prefs_user UNIQUE (user_id),
    CONSTRAINT ck_prefs_theme CHECK (theme IN ('LIGHT', 'DARK', 'SYSTEM')),
    CONSTRAINT ck_prefs_week_start CHECK (week_start_day IN ('MONDAY', 'SUNDAY')),
    -- Tope en 28 y no en 31: un ciclo que empiece el 30 no existe en febrero.
    CONSTRAINT ck_prefs_month_start CHECK (month_start_day BETWEEN 1 AND 28),
    CONSTRAINT ck_prefs_currency CHECK (currency ~ '^[A-Z]{3}$')
);

COMMENT ON COLUMN user_preferences.timezone IS
    'Define qué significa "hoy" y "esta semana" en dashboard y reports. El servidor va en UTC.';
COMMENT ON COLUMN user_preferences.month_start_day IS
    'Día en que arranca el ciclo mensual del usuario. 1 = mes natural; 15 = ciclo de quincena a quincena.';
