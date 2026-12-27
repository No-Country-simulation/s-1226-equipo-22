-- Ejecutar con psql -v ON_ERROR_STOP=1 sobre una base PostgreSQL vacía y desechable.
\set ON_ERROR_STOP on
\ir ../backend/src/main/resources/db/migration/V1__baseline_schema.sql
\ir load-and-verify-2026.1.sql
\ir load-demo-catalog.sql

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM product_skus WHERE sku_code = 'BOT-750-AZ' AND stock_on_hand = 12 AND stock_reserved = 0)
     OR NOT EXISTS (SELECT 1 FROM product_skus WHERE sku_code = 'BOT-750-TR' AND stock_on_hand = 8 AND stock_reserved = 0) THEN
    RAISE EXCEPTION 'El inventario inicial no coincide con el fixture';
  END IF;
END $$;

-- Las discrepancias de materiales deben abortar toda la carga. La imagen ausente
-- sirve para comprobar que la inserción hecha durante cada intento se revierte.
-- Cada carga termina con COMMIT. Si la transacción está abortada, PostgreSQL
-- responde ROLLBACK y deja la conexión lista para la siguiente comprobación.
-- ON_ERROR_STOP se desactiva solo para permitir que la carga llegue a ese cierre.
DELETE FROM product_images WHERE file_id = 'demo-catalog:botella-pp-reutilizable-750';
UPDATE product_materials SET material_code = 'PET_RECYCLED'
 WHERE id = '01a27c26-1400-7bbb-8000-000000000001';
\set ON_ERROR_STOP off
\ir load-demo-catalog.sql
\set ON_ERROR_STOP on
DO $$ BEGIN
  IF EXISTS (SELECT 1 FROM product_images WHERE file_id = 'demo-catalog:botella-pp-reutilizable-750') THEN
    RAISE EXCEPTION 'La carga aceptó un código de material incorrecto';
  END IF;
END $$;
UPDATE product_materials SET material_code = 'PP_RECYCLED', mass_kg = 0.151
 WHERE id = '01a27c26-1400-7bbb-8000-000000000001';
\set ON_ERROR_STOP off
\ir load-demo-catalog.sql
\set ON_ERROR_STOP on
DO $$ BEGIN
  IF EXISTS (SELECT 1 FROM product_images WHERE file_id = 'demo-catalog:botella-pp-reutilizable-750') THEN
    RAISE EXCEPTION 'La carga aceptó una masa incorrecta';
  END IF;
END $$;
UPDATE product_materials SET mass_kg = 0.150, is_packaging = true
 WHERE id = '01a27c26-1400-7bbb-8000-000000000001';
\set ON_ERROR_STOP off
\ir load-demo-catalog.sql
\set ON_ERROR_STOP on
DO $$ BEGIN
  IF EXISTS (SELECT 1 FROM product_images WHERE file_id = 'demo-catalog:botella-pp-reutilizable-750') THEN
    RAISE EXCEPTION 'La carga aceptó una condición de embalaje incorrecta';
  END IF;
END $$;
UPDATE product_materials SET is_packaging = false
 WHERE id = '01a27c26-1400-7bbb-8000-000000000001';
\ir load-demo-catalog.sql

-- Simula una venta agotada, una reserva vigente y una imagen ajena al fixture.
UPDATE product_skus SET stock_on_hand = 0, stock_reserved = 0 WHERE sku_code = 'BOT-750-AZ';
UPDATE product_skus SET stock_on_hand = 5, stock_reserved = 2 WHERE sku_code = 'BOT-750-TR';
UPDATE products SET description = 'Descripción editada' WHERE slug = 'botella-pp-reutilizable-750';
UPDATE product_prices SET amount = 325.00 WHERE sku_id = (SELECT id FROM product_skus WHERE sku_code = 'BOT-750-AZ') AND country = 'MX';
UPDATE product_images SET alt = 'Texto alternativo editado' WHERE file_id = 'demo-catalog:botella-pp-reutilizable-750';
INSERT INTO product_images (id, product_id, file_id, file_path, alt, position)
SELECT '01a27c26-1400-7eee-8000-000000000099'::uuid, id, 'test-extra-image', '/test/extra.jpg', 'Vista adicional', 1
FROM products WHERE slug = 'botella-pp-reutilizable-750';
INSERT INTO product_impact (id, product_id, country, footprint_kg_co2e, kg_materials, kg_packaging,
                            kg_transport, quality, level, factor_set_version, computed_at)
SELECT '01a27c26-1400-7fff-8000-000000000099'::uuid, id, 'MX', 1.234, 1.000, 0.200,
       0.034, 'ESTIMATED', 'UNRATED', '2026.1', now()
FROM products WHERE slug = 'botella-pp-reutilizable-750';

\ir load-demo-catalog.sql
\ir load-demo-catalog.sql

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM product_skus WHERE sku_code = 'BOT-750-AZ' AND stock_on_hand = 0 AND stock_reserved = 0) THEN
    RAISE EXCEPTION 'La recarga modificó el SKU agotado';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM product_skus WHERE sku_code = 'BOT-750-TR' AND stock_on_hand = 5 AND stock_reserved = 2) THEN
    RAISE EXCEPTION 'La recarga modificó la reserva existente';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM product_images WHERE file_id = 'test-extra-image' AND alt = 'Vista adicional') THEN
    RAISE EXCEPTION 'La recarga eliminó la imagen adicional';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM product_impact WHERE id = '01a27c26-1400-7fff-8000-000000000099' AND footprint_kg_co2e = 1.234) THEN
    RAISE EXCEPTION 'La recarga modificó el impacto existente';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM products WHERE slug = 'botella-pp-reutilizable-750' AND description = 'Descripción editada')
     OR NOT EXISTS (SELECT 1 FROM product_prices pr JOIN product_skus s ON s.id = pr.sku_id
                    WHERE s.sku_code = 'BOT-750-AZ' AND pr.country = 'MX' AND pr.amount = 325.00)
     OR NOT EXISTS (SELECT 1 FROM product_images WHERE file_id = 'demo-catalog:botella-pp-reutilizable-750' AND alt = 'Texto alternativo editado') THEN
    RAISE EXCEPTION 'La recarga sobrescribió datos editados';
  END IF;
  RAISE NOTICE 'Recarga con stock agotado, reserva e imagen adicional verificada.';
END $$;
