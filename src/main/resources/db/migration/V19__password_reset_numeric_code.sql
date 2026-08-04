-- El reset pasa de un token opaco de 43 caracteres a un código de 6 dígitos: con solo 10^6
-- combinaciones, buscar por hash global sería un agujero, así que la búsqueda pasa a ser
-- por usuario (email) y cada código suma un contador de intentos que lo quema a los 5.

-- La unicidad ya no protege nada (BCrypt salado no choca aunque el código sea el mismo);
-- lo que frena adivinar es el contador de intentos.
ALTER TABLE password_reset_tokens DROP CONSTRAINT uq_reset_hash;

ALTER TABLE password_reset_tokens RENAME COLUMN token_hash TO code_hash;

COMMENT ON COLUMN password_reset_tokens.code_hash IS
    'BCrypt del código de 6 dígitos. BCrypt y no SHA-256, que con solo 10^6 valores se revierte con una tabla precalculada.';

ALTER TABLE password_reset_tokens
    ADD COLUMN attempts SMALLINT NOT NULL DEFAULT 0;

COMMENT ON COLUMN password_reset_tokens.attempts IS
    'Intentos fallidos. A los 5 el código se marca usado: es lo que hace inviable la fuerza bruta sobre 6 dígitos.';

-- Los códigos vivos guardan un SHA-256 del formato viejo y nunca validarán contra BCrypt; se invalidan.
UPDATE password_reset_tokens SET used_at = now() WHERE used_at IS NULL;
