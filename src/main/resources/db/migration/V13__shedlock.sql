-- DDL fijado por ShedLock (JdbcTemplateLockProvider), no por Numi: los nombres de columna no se pueden cambiar.
-- TIMESTAMP sin zona a propósito: con usingDbTime() la hora la pone Postgres, no cada contenedor.
CREATE TABLE shedlock (
    name       VARCHAR(64)  NOT NULL,
    lock_until TIMESTAMP    NOT NULL,
    locked_at  TIMESTAMP    NOT NULL,
    locked_by  VARCHAR(255) NOT NULL,
    PRIMARY KEY (name)
);

COMMENT ON TABLE shedlock IS
    'Locks de ShedLock. Esquema impuesto por la librería. Ver SchedulerConfig.';
