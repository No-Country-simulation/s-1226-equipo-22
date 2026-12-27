-- Catálogo de demostración EcoShop (issue #10).
-- Ejecutar después de V1__baseline_schema.sql y load-and-verify-2026.1.sql.
-- Datos sintéticos solo para entornos locales/de demo; no son inventario de producción.

BEGIN;

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM emission_factor_sets WHERE version = '2026.1' AND status = 'ACTIVE') THEN
    RAISE EXCEPTION 'Debe cargarse y activarse el set ambiental 2026.1 antes del catálogo demo';
  END IF;
  IF (SELECT count(*) FROM categories WHERE slug IN (
        'botellas-termos', 'bolsas-reutilizables', 'textiles-hogar', 'cuidado-personal', 'cocina-sostenible'
      )) <> 5 THEN
    RAISE EXCEPTION 'Faltan categorías del set 2026.1';
  END IF;
  IF (SELECT count(*) FROM materials WHERE code IN (
        'PP_RECYCLED', 'PP_VIRGIN', 'CARDBOARD_VIRGIN', 'PET_RECYCLED', 'GLASS_CONTAINER_VIRGIN'
      )) <> 5 THEN
    RAISE EXCEPTION 'Faltan materiales requeridos por el catálogo demo';
  END IF;
END $$;

-- Agua Viva y su primer SKU se basan en los datos principales de ARCHITECTURE.md §6.1.
INSERT INTO brands (id, slug, name, description, logo_file_id, logo_path, status)
VALUES (
  '0192f3a1-7777-7000-8000-000000000007', 'agua-viva', 'Agua Viva',
  'Marca de demostración para el catálogo sintético EcoShop.', NULL, NULL, 'ACTIVE'
)
ON CONFLICT (slug) DO NOTHING;

DO $$
BEGIN
  PERFORM 1 FROM brands WHERE slug = 'agua-viva' AND status = 'ACTIVE' FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'La marca Agua Viva debe estar ACTIVE antes de cargar el catálogo demo';
  END IF;
END $$;

INSERT INTO products (
  id, brand_id, category_id, slug, name, description, status,
  origin_country, transport_mode, no_packaging, declared_footprint_kg_co2e
)
SELECT v.id, b.id, c.id, v.slug, v.name, v.description, 'DRAFT', 'MX', 'ROAD', v.no_packaging, NULL
  FROM (VALUES
    ('0192f3a1-6666-7000-8000-000000000006'::uuid, 'botella-pp-reutilizable-750', 'botellas-termos',
     'Botella reutilizable de polipropileno 750 ml',
     'Botella reutilizable fabricada con polipropileno reciclado y virgen.', false),
    ('01a27c26-1400-7aaa-8000-000000000001'::uuid, 'botella-pp-virgen-750', 'botellas-termos',
     'Botella reutilizable de polipropileno virgen 750 ml',
     'Producto sintético de demostración. Estimación pendiente de calcular por el Backend.', false),
    ('01a27c26-1400-7aaa-8000-000000000002'::uuid, 'bolsa-pp-reutilizable', 'bolsas-reutilizables',
     'Bolsa reutilizable de polipropileno reciclado',
     'Producto sintético de demostración; sin embalaje individual declarado.', true),
    ('01a27c26-1400-7aaa-8000-000000000003'::uuid, 'manta-textil-reciclada', 'textiles-hogar',
     'Manta textil sintética para el hogar',
     'Producto sintético de demostración. PET reciclado se usa como proxy de material textil; no representa el proceso de fabricación textil ni las fibras naturales.', false),
    ('01a27c26-1400-7aaa-8000-000000000004'::uuid, 'envase-cuidado-personal-vidrio', 'cuidado-personal',
     'Envase de cuidado personal de vidrio',
     'Producto sintético de demostración con envase de vidrio, tapa de polipropileno reciclado y embalaje de cartón.', false),
    ('01a27c26-1400-7aaa-8000-000000000005'::uuid, 'recipiente-cocina-vidrio', 'cocina-sostenible',
     'Recipiente de vidrio para cocina',
     'Producto sintético de demostración con recipiente de vidrio, componente de polipropileno y embalaje de cartón.', false)
  ) AS v (id, slug, category_slug, name, description, no_packaging)
  JOIN brands b ON b.slug = 'agua-viva'
  JOIN categories c ON c.slug = v.category_slug
ON CONFLICT (slug) DO NOTHING;

-- Un slug existente no puede reutilizarse si pertenece a otra marca.
DO $$
BEGIN
  IF EXISTS (
    SELECT 1 FROM products p JOIN brands b ON b.id = p.brand_id
    WHERE p.slug IN ('botella-pp-reutilizable-750', 'botella-pp-virgen-750', 'bolsa-pp-reutilizable',
                     'manta-textil-reciclada', 'envase-cuidado-personal-vidrio', 'recipiente-cocina-vidrio')
      AND b.slug <> 'agua-viva'
  ) THEN
    RAISE EXCEPTION 'Un producto demo existente pertenece a otra marca';
  END IF;
END $$;

-- Son insumos de impacto, no resultados. ImpactService (#11) es el único escritor
-- de product_impact y calculará/publicará los resultados.
CREATE TEMP TABLE demo_catalog_materials ON COMMIT DROP AS
SELECT * FROM (VALUES
    ('01a27c26-1400-7bbb-8000-000000000001'::uuid, 'botella-pp-reutilizable-750', 'PP_RECYCLED', 0.150::numeric, false),
    ('01a27c26-1400-7bbb-8000-000000000002'::uuid, 'botella-pp-reutilizable-750', 'PP_VIRGIN', 0.020::numeric, false),
    ('01a27c26-1400-7bbb-8000-000000000003'::uuid, 'botella-pp-reutilizable-750', 'CARDBOARD_VIRGIN', 0.020::numeric, true),
    ('01a27c26-1400-7bbb-8000-000000000004'::uuid, 'botella-pp-virgen-750', 'PP_VIRGIN', 0.180::numeric, false),
    ('01a27c26-1400-7bbb-8000-000000000005'::uuid, 'botella-pp-virgen-750', 'CARDBOARD_VIRGIN', 0.020::numeric, true),
    ('01a27c26-1400-7bbb-8000-000000000006'::uuid, 'bolsa-pp-reutilizable', 'PP_RECYCLED', 0.080::numeric, false),
    ('01a27c26-1400-7bbb-8000-000000000007'::uuid, 'manta-textil-reciclada', 'PET_RECYCLED', 0.900::numeric, false),
    ('01a27c26-1400-7bbb-8000-000000000008'::uuid, 'manta-textil-reciclada', 'CARDBOARD_VIRGIN', 0.050::numeric, true),
    ('01a27c26-1400-7bbb-8000-000000000009'::uuid, 'envase-cuidado-personal-vidrio', 'GLASS_CONTAINER_VIRGIN', 0.180::numeric, false),
    ('01a27c26-1400-7bbb-8000-000000000010'::uuid, 'envase-cuidado-personal-vidrio', 'PP_RECYCLED', 0.012::numeric, false),
    ('01a27c26-1400-7bbb-8000-000000000011'::uuid, 'envase-cuidado-personal-vidrio', 'CARDBOARD_VIRGIN', 0.030::numeric, true),
    ('01a27c26-1400-7bbb-8000-000000000012'::uuid, 'recipiente-cocina-vidrio', 'GLASS_CONTAINER_VIRGIN', 0.350::numeric, false),
    ('01a27c26-1400-7bbb-8000-000000000013'::uuid, 'recipiente-cocina-vidrio', 'PP_VIRGIN', 0.060::numeric, false),
    ('01a27c26-1400-7bbb-8000-000000000014'::uuid, 'recipiente-cocina-vidrio', 'CARDBOARD_VIRGIN', 0.120::numeric, true)
  ) AS v (id, product_slug, material_code, mass_kg, is_packaging);

INSERT INTO product_materials (id, product_id, material_code, mass_kg, is_packaging)
SELECT v.id, p.id, v.material_code, v.mass_kg, v.is_packaging
  FROM demo_catalog_materials v JOIN products p ON p.slug = v.product_slug
ON CONFLICT (id) DO NOTHING;

INSERT INTO product_skus (id, product_id, sku_code, attributes, stock_on_hand, stock_reserved, active)
SELECT v.id, p.id, v.sku_code, v.attributes::jsonb, v.stock_on_hand, 0, true
  FROM (VALUES
    ('0192f3a1-1111-7000-8000-000000000001'::uuid, 'botella-pp-reutilizable-750', 'BOT-750-AZ', '{"color":"Azul"}', 12),
    ('01a27c26-1400-7ccc-8000-000000000001'::uuid, 'botella-pp-virgen-750', 'BOT-750-TR', '{"color":"Transparente"}', 8),
    ('01a27c26-1400-7ccc-8000-000000000002'::uuid, 'bolsa-pp-reutilizable', 'BOL-PP-NA', '{"color":"Natural"}', 20),
    ('01a27c26-1400-7ccc-8000-000000000003'::uuid, 'manta-textil-reciclada', 'MAN-PET-GR', '{"color":"Gris"}', 6),
    ('01a27c26-1400-7ccc-8000-000000000004'::uuid, 'envase-cuidado-personal-vidrio', 'ENV-VID-200', '{"capacity_ml":200}', 10),
    ('01a27c26-1400-7ccc-8000-000000000005'::uuid, 'recipiente-cocina-vidrio', 'REC-VID-750', '{"capacity_ml":750}', 7)
  ) AS v (id, product_slug, sku_code, attributes, stock_on_hand)
  JOIN products p ON p.slug = v.product_slug
ON CONFLICT (sku_code) DO NOTHING;

INSERT INTO product_prices (id, sku_id, country, currency, amount)
SELECT v.id, s.id, 'MX', 'MXN', v.amount
  FROM (VALUES
    ('0192f3a1-2222-7000-8000-000000000001'::uuid, 'BOT-750-AZ', 349.00::numeric),
    ('01a27c26-1400-7ddd-8000-000000000001'::uuid, 'BOT-750-TR', 299.00::numeric),
    ('01a27c26-1400-7ddd-8000-000000000002'::uuid, 'BOL-PP-NA', 129.00::numeric),
    ('01a27c26-1400-7ddd-8000-000000000003'::uuid, 'MAN-PET-GR', 399.00::numeric),
    ('01a27c26-1400-7ddd-8000-000000000004'::uuid, 'ENV-VID-200', 189.00::numeric),
    ('01a27c26-1400-7ddd-8000-000000000005'::uuid, 'REC-VID-750', 279.00::numeric)
  ) AS v (id, sku_code, amount)
  JOIN product_skus s ON s.sku_code = v.sku_code
ON CONFLICT (sku_id, country) DO NOTHING;

INSERT INTO shipping_rates (id, brand_id, country, amount, free_over)
SELECT '0192f3a1-3333-7000-8000-000000000003'::uuid, id, 'MX', 80.00, NULL
  FROM brands WHERE slug = 'agua-viva'
ON CONFLICT (brand_id, country) DO NOTHING;

-- Conserva las imágenes existentes y sus metadatos en las recargas.
INSERT INTO product_images (id, product_id, file_id, file_path, width, height, alt, position)
SELECT v.id, p.id, 'demo-catalog:' || v.product_slug,
       '/products/' || p.id::text || '/1.jpg', 1200, 1200, v.alt, 0
  FROM (VALUES
    ('01a27c26-1400-7eee-8000-000000000001'::uuid, 'botella-pp-reutilizable-750', 'Botella azul reutilizable de polipropileno sobre fondo blanco'),
    ('01a27c26-1400-7eee-8000-000000000002'::uuid, 'botella-pp-virgen-750', 'Botella transparente reutilizable de polipropileno sobre fondo blanco'),
    ('01a27c26-1400-7eee-8000-000000000003'::uuid, 'bolsa-pp-reutilizable', 'Bolsa reutilizable de polipropileno color natural sobre fondo blanco'),
    ('01a27c26-1400-7eee-8000-000000000004'::uuid, 'manta-textil-reciclada', 'Manta textil sintética gris doblada sobre fondo blanco'),
    ('01a27c26-1400-7eee-8000-000000000005'::uuid, 'envase-cuidado-personal-vidrio', 'Envase de vidrio de cuidado personal con tapa de polipropileno sobre fondo blanco'),
    ('01a27c26-1400-7eee-8000-000000000006'::uuid, 'recipiente-cocina-vidrio', 'Recipiente de vidrio para cocina con tapa de polipropileno sobre fondo blanco')
  ) AS v (id, product_slug, alt)
  JOIN products p ON p.slug = v.product_slug
ON CONFLICT (id) DO NOTHING;

DO $$
DECLARE
  v_products int;
  v_skus int;
  v_prices int;
  v_images int;
  v_bad int;
BEGIN
  IF EXISTS (
    SELECT product_slug, material_code, mass_kg, is_packaging FROM demo_catalog_materials
    EXCEPT ALL
    SELECT p.slug, pm.material_code, pm.mass_kg, pm.is_packaging
      FROM product_materials pm JOIN products p ON p.id = pm.product_id
     WHERE p.slug IN (SELECT product_slug FROM demo_catalog_materials)
  ) OR EXISTS (
    SELECT p.slug, pm.material_code, pm.mass_kg, pm.is_packaging
      FROM product_materials pm JOIN products p ON p.id = pm.product_id
     WHERE p.slug IN (SELECT product_slug FROM demo_catalog_materials)
    EXCEPT ALL
    SELECT product_slug, material_code, mass_kg, is_packaging FROM demo_catalog_materials
  ) THEN
    RAISE EXCEPTION 'Los materiales del catálogo demo no coinciden con los insumos esperados';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM brands WHERE slug = 'agua-viva' AND status = 'ACTIVE') THEN
    RAISE EXCEPTION 'La marca Agua Viva debe estar ACTIVE para validar el catálogo demo';
  END IF;
  SELECT count(*) INTO v_products FROM products p JOIN brands b ON b.id = p.brand_id
   WHERE b.slug = 'agua-viva'
     AND p.slug IN ('botella-pp-reutilizable-750', 'botella-pp-virgen-750', 'bolsa-pp-reutilizable',
                  'manta-textil-reciclada', 'envase-cuidado-personal-vidrio', 'recipiente-cocina-vidrio')
     AND p.status IN ('DRAFT', 'ACTIVE');
  SELECT count(*) INTO v_skus FROM product_skus s JOIN products p ON p.id = s.product_id
   WHERE p.slug IN ('botella-pp-reutilizable-750', 'botella-pp-virgen-750', 'bolsa-pp-reutilizable',
                    'manta-textil-reciclada', 'envase-cuidado-personal-vidrio', 'recipiente-cocina-vidrio')
     AND s.sku_code IN ('BOT-750-AZ', 'BOT-750-TR', 'BOL-PP-NA', 'MAN-PET-GR', 'ENV-VID-200', 'REC-VID-750')
     AND s.active;
  SELECT count(*) INTO v_prices FROM product_prices pr JOIN product_skus s ON s.id = pr.sku_id
   WHERE s.sku_code IN ('BOT-750-AZ', 'BOT-750-TR', 'BOL-PP-NA', 'MAN-PET-GR', 'ENV-VID-200', 'REC-VID-750')
     AND pr.country = 'MX' AND pr.currency = 'MXN';
  SELECT count(*) INTO v_images FROM product_images i JOIN products p ON p.id = i.product_id
   WHERE p.slug IN ('botella-pp-reutilizable-750', 'botella-pp-virgen-750', 'bolsa-pp-reutilizable',
                    'manta-textil-reciclada', 'envase-cuidado-personal-vidrio', 'recipiente-cocina-vidrio')
     AND i.file_id = 'demo-catalog:' || p.slug
     AND i.alt <> '' AND i.file_path <> '';
  SELECT count(*) INTO v_bad FROM products p
   WHERE p.slug IN ('botella-pp-reutilizable-750', 'botella-pp-virgen-750', 'bolsa-pp-reutilizable',
                    'manta-textil-reciclada', 'envase-cuidado-personal-vidrio', 'recipiente-cocina-vidrio')
     AND (NOT EXISTS (SELECT 1 FROM product_skus s JOIN product_prices pr ON pr.sku_id = s.id
                       WHERE s.product_id = p.id AND s.active AND pr.country = 'MX' AND pr.currency = 'MXN')
       OR NOT EXISTS (SELECT 1 FROM product_images i WHERE i.product_id = p.id
                       AND i.file_id = 'demo-catalog:' || p.slug AND i.alt <> '' AND i.file_path <> '')
       OR NOT EXISTS (SELECT 1 FROM product_materials pm JOIN materials m ON m.code = pm.material_code
                       WHERE pm.product_id = p.id));

  IF v_products <> 6 THEN RAISE EXCEPTION 'Productos demo en DRAFT o ACTIVE esperados: 6; obtenidos: %', v_products; END IF;
  IF v_skus <> 6 THEN RAISE EXCEPTION 'SKUs activos esperados: 6; obtenidos: %', v_skus; END IF;
  IF v_prices <> 6 THEN RAISE EXCEPTION 'Precios MXN esperados: 6; obtenidos: %', v_prices; END IF;
  IF v_images <> 6 THEN RAISE EXCEPTION 'Imágenes con texto alternativo esperadas: 6; obtenidas: %', v_images; END IF;
  IF v_bad <> 0 THEN RAISE EXCEPTION 'Productos demo con SKU/precio/imagen/material incompletos: %', v_bad; END IF;
  IF NOT EXISTS (SELECT 1 FROM shipping_rates sr JOIN brands b ON b.id = sr.brand_id
                  WHERE b.slug = 'agua-viva' AND sr.country = 'MX' AND sr.amount = 80.00) THEN
    RAISE EXCEPTION 'Falta la tarifa de envío de MXN 80.00 para Agua Viva';
  END IF;
  RAISE NOTICE 'Catálogo demo verificado: 1 marca, 6 productos, 6 SKUs, 6 precios MXN y 6 imágenes con texto alternativo.';
END $$;

COMMIT;
