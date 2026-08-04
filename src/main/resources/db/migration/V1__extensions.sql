-- pg_trgm: índices GIN de similitud para el filtro de texto de transactions.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- No se instalan uuid-ossp/pgcrypto: PG 18 trae uuidv7()/uuidv4() nativos.
