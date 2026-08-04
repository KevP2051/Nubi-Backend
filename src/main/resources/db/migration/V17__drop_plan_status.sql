-- El estado (DRAFT/ACTIVE/CLOSED) no lo leía ninguna otra parte del sistema; el plan se edita siempre
-- y updated_at ya cubre la pregunta que CLOSED intentaba responder.
ALTER TABLE monthly_plans DROP CONSTRAINT IF EXISTS ck_plans_status;
ALTER TABLE monthly_plans DROP COLUMN IF EXISTS status;
