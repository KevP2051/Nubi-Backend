-- Catálogo global sin dueño; se copia a categories de cada usuario al registrarse.
CREATE TABLE default_categories (
    id         UUID        PRIMARY KEY DEFAULT uuidv7(),
    name       VARCHAR(60) NOT NULL,
    icon       VARCHAR(50) NOT NULL,
    -- VARCHAR y no CHAR(7): CHAR se reporta como bpchar y ddl-auto=validate lo rechaza.
    color      VARCHAR(7)  NOT NULL,
    type       VARCHAR(10) NOT NULL,
    system_key VARCHAR(30),
    sort_order SMALLINT    NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT ck_default_categories_type CHECK (type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT ck_default_categories_color CHECK (color ~ '^#[0-9A-F]{6}$'),
    CONSTRAINT uq_default_categories_name_type UNIQUE (name, type)
);

COMMENT ON COLUMN default_categories.system_key IS
    'Identificador estable para las categorías que la app necesita localizar aunque el usuario las renombre. Hoy solo SAVINGS.';
COMMENT ON COLUMN default_categories.sort_order IS
    'Orden de presentación. No alfabético: lo frecuente va primero.';


INSERT INTO default_categories (name, icon, color, type, system_key, sort_order) VALUES
    ('Mercado',         'shopping-cart',   '#4CAF50', 'EXPENSE', NULL,      10),
    ('Restaurantes',    'utensils',        '#FF9800', 'EXPENSE', NULL,      20),
    ('Transporte',      'bus',             '#2196F3', 'EXPENSE', NULL,      30),
    ('Vivienda',        'home',            '#795548', 'EXPENSE', NULL,      40),
    ('Servicios',       'bolt',            '#FFC107', 'EXPENSE', NULL,      50),
    ('Salud',           'heart-pulse',     '#E91E63', 'EXPENSE', NULL,      60),
    ('Educación',       'graduation-cap',  '#3F51B5', 'EXPENSE', NULL,      70),
    ('Entretenimiento', 'film',            '#9C27B0', 'EXPENSE', NULL,      80),
    ('Ropa',            'shirt',           '#00BCD4', 'EXPENSE', NULL,      90),
    ('Suscripciones',   'rotate-right',    '#607D8B', 'EXPENSE', NULL,     100),
    -- system_key='SAVINGS': los aportes a metas se localizan por clave, no por nombre.
    ('Ahorro',          'piggy-bank',      '#009688', 'EXPENSE', 'SAVINGS', 110),
    ('Otros',           'ellipsis',        '#9E9E9E', 'EXPENSE', NULL,     999);

INSERT INTO default_categories (name, icon, color, type, system_key, sort_order) VALUES
    ('Salario',     'wallet',      '#4CAF50', 'INCOME', NULL,  10),
    ('Freelance',   'laptop',      '#2196F3', 'INCOME', NULL,  20),
    ('Inversiones', 'trending-up', '#FF9800', 'INCOME', NULL,  30),
    ('Regalos',     'gift',        '#E91E63', 'INCOME', NULL,  40),
    ('Otros',       'ellipsis',    '#9E9E9E', 'INCOME', NULL, 999);
