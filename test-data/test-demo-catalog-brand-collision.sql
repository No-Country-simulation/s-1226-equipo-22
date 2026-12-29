-- Ejecutar en una base PostgreSQL vacía y desechable.
\set ON_ERROR_STOP on
\ir ../backend/src/main/resources/db/migration/V1__baseline_schema.sql
\ir load-and-verify-2026.1.sql

INSERT INTO brands (id, slug, name, status)
VALUES ('00000000-0000-7000-8000-000000000101', 'otra-marca', 'Otra marca', 'ACTIVE');
INSERT INTO products (id, brand_id, category_id, slug, name, status)
SELECT '00000000-0000-7000-8000-000000000102'::uuid,
       '00000000-0000-7000-8000-000000000101'::uuid, id,
       'botella-pp-reutilizable-750', 'Producto preexistente', 'DRAFT'
FROM categories WHERE slug = 'botellas-termos';

-- La carga debe fallar y cerrar la transacción con ROLLBACK.
\set ON_ERROR_STOP off
\ir load-demo-catalog.sql
\set ON_ERROR_STOP on
DO $$
BEGIN
  IF (SELECT count(*) FROM products) <> 1 OR NOT EXISTS (
    SELECT 1 FROM products WHERE id = '00000000-0000-7000-8000-000000000102'
      AND brand_id = '00000000-0000-7000-8000-000000000101'
      AND name = 'Producto preexistente' AND status = 'DRAFT'
  ) OR EXISTS (SELECT 1 FROM brands WHERE slug = 'agua-viva')
    OR EXISTS (SELECT 1 FROM product_materials)
    OR EXISTS (SELECT 1 FROM product_skus)
    OR EXISTS (SELECT 1 FROM product_prices)
    OR EXISTS (SELECT 1 FROM product_images)
    OR EXISTS (SELECT 1 FROM shipping_rates) THEN
    RAISE EXCEPTION 'La colisión modificó datos o dejó una carga parcial';
  END IF;
  RAISE NOTICE 'Colisión de marca rechazada y carga revertida correctamente.';
END $$;
