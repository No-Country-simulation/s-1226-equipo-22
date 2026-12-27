-- Ejecutar en una base PostgreSQL vacía y desechable.
\set ON_ERROR_STOP on
\ir ../backend/src/main/resources/db/migration/V1__baseline_schema.sql
\ir load-and-verify-2026.1.sql

INSERT INTO brands (id, slug, name, status)
VALUES ('0192f3a1-7777-7000-8000-000000000007', 'agua-viva', 'Marca preexistente', 'INACTIVE');

-- La carga debe fallar y revertir su transacción. Los errores siguientes son esperados.
\set ON_ERROR_STOP off
\ir load-demo-catalog.sql
\set ON_ERROR_STOP on

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM brands WHERE slug = 'agua-viva' AND name = 'Marca preexistente' AND status = 'INACTIVE') THEN
    RAISE EXCEPTION 'La carga modificó la marca preexistente';
  END IF;
  IF EXISTS (SELECT 1 FROM products) THEN
    RAISE EXCEPTION 'La carga creó productos para una marca inactiva';
  END IF;
  RAISE NOTICE 'Marca inactiva conservada y carga revertida correctamente.';
END $$;
