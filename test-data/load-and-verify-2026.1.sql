-- Carga reproducible y verificable del set 2026.1 (issue #5).
-- Especificacion de carga para verificar contra PostgreSQL. La implementacion de
-- produccion corresponde al issue #11 (ImpactService, JdbcTemplate).
-- Es IDEMPOTENTE: aplicar el set N veces no duplica registros (upsert por clave natural).
-- Fuente canonica: test-data/environmental-factors-2026.1.json (docs/product/environmental-factors-2026.1.md §2.3).
-- Este SQL es una representacion derivada (no lee el JSON: los valores se transcriben del snapshot).
-- Los pasos 8-10 verifican la CONSISTENCIA INTERNA de la carga (conteos, FKs y que los valores
-- cargados coincidan con la lista esperada del propio SQL). La correspondencia EXACTA contra el
-- JSON canonico (JSON == CSV == SQL) la verifica test-data/validate-2026.1.py.
-- Antes de integrar un cambio de datos, ejecutar ambos: validate-2026.1.py y este SQL.
--
-- Uso:
--   1) psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f load-and-verify-2026.1.sql
--   2) Ejecutar dos veces seguidas y comprobar que los conteos no cambian.
-- El esquema destino es backend/src/main/resources/db/migration/V1__baseline_schema.sql.

BEGIN;

-- 1) Conjunto de factores (clave natural: version).
--    El indice unico parcial uq_emission_factor_sets_one_active admite un solo set ACTIVE.
--    Se retira cualquier otro set activo antes de activar 2026.1 (evita violacion del indice
--    en bases con datos preexistentes).
UPDATE emission_factor_sets
   SET status = 'RETIRED', updated_at = now()
 WHERE status = 'ACTIVE' AND version <> '2026.1';

INSERT INTO emission_factor_sets (id, version, status, published_at) VALUES
  ('0192f3a1-0000-7000-8000-000000000001', '2026.1', 'ACTIVE', '2026-12-16T00:00:00Z'::timestamptz)
ON CONFLICT (version) DO UPDATE
  SET status = EXCLUDED.status, published_at = EXCLUDED.published_at;

-- 2) Categorias (clave natural: slug)
INSERT INTO categories (id, slug, name, parent_id) VALUES
  ('0192f3a1-8888-7000-8000-000000000001', 'botellas-termos', 'Botellas y termos', NULL),
  ('0192f3a1-8888-7000-8000-000000000002', 'bolsas-reutilizables', 'Bolsas reutilizables', NULL),
  ('0192f3a1-8888-7000-8000-000000000003', 'textiles-hogar', 'Textiles para el hogar', NULL),
  ('0192f3a1-8888-7000-8000-000000000004', 'cuidado-personal', 'Cuidado personal', NULL),
  ('0192f3a1-8888-7000-8000-000000000005', 'cocina-sostenible', 'Cocina sostenible', NULL)
ON CONFLICT (slug) DO UPDATE
  SET name = EXCLUDED.name, parent_id = EXCLUDED.parent_id;

-- 3) Materiales (clave natural: code). El aluminio (0017, 0018) se retiro del set.
INSERT INTO materials (id, code, name_es, kind) VALUES
  ('0192f3a1-1111-7000-8000-000000000001', 'HDPE_VIRGIN', 'Polietileno de alta densidad (virgen)', 'PLASTIC'),
  ('0192f3a1-1111-7000-8000-000000000002', 'HDPE_RECYCLED', 'Polietileno de alta densidad (reciclado)', 'PLASTIC'),
  ('0192f3a1-1111-7000-8000-000000000003', 'PET_VIRGIN', 'Polietileno tereftalato (virgen)', 'PLASTIC'),
  ('0192f3a1-1111-7000-8000-000000000004', 'PET_RECYCLED', 'Polietileno tereftalato (reciclado)', 'PLASTIC'),
  ('0192f3a1-1111-7000-8000-000000000005', 'PP_VIRGIN', 'Polipropileno (virgen)', 'PLASTIC'),
  ('0192f3a1-1111-7000-8000-000000000006', 'PP_RECYCLED', 'Polipropileno (reciclado)', 'PLASTIC'),
  ('0192f3a1-1111-7000-8000-000000000007', 'PLASTIC_MIX_VIRGIN', 'Mezcla de plasticos (virgen)', 'PLASTIC'),
  ('0192f3a1-1111-7000-8000-000000000008', 'PLASTIC_MIX_RECYCLED', 'Mezcla de plasticos (reciclado)', 'PLASTIC'),
  ('0192f3a1-1111-7000-8000-000000000009', 'FILM_MIX_VIRGIN', 'Film plastico promedio (virgen)', 'PLASTIC'),
  ('0192f3a1-1111-7000-8000-000000000010', 'FILM_MIX_RECYCLED', 'Film plastico promedio (reciclado)', 'PLASTIC'),
  ('0192f3a1-1111-7000-8000-000000000011', 'GLASS_CONTAINER_VIRGIN', 'Vidrio para envases (virgen)', 'GLASS'),
  ('0192f3a1-1111-7000-8000-000000000012', 'GLASS_CONTAINER_RECYCLED', 'Vidrio para envases (reciclado)', 'GLASS'),
  ('0192f3a1-1111-7000-8000-000000000013', 'PAPER_MIXED_VIRGIN', 'Papel y carton mixto (virgen)', 'PAPER'),
  ('0192f3a1-1111-7000-8000-000000000014', 'PAPER_MIXED_RECYCLED', 'Papel y carton mixto (reciclado)', 'PAPER'),
  ('0192f3a1-1111-7000-8000-000000000015', 'CARDBOARD_VIRGIN', 'Carton para embalaje (virgen)', 'PAPER'),
  ('0192f3a1-1111-7000-8000-000000000016', 'CARDBOARD_RECYCLED', 'Carton para embalaje (reciclado)', 'PAPER')
ON CONFLICT (code) DO UPDATE
  SET name_es = EXCLUDED.name_es, kind = EXCLUDED.kind;

-- 4) Factores de emision (clave natural: set_version, code, kind)
INSERT INTO emission_factors (id, set_version, code, kind, unit, value, source_name, source_year, notes) VALUES
  ('0192f3a1-2222-7000-8000-000000000001','2026.1','HDPE_VIRGIN','MATERIAL','kg CO2e/kg',3.092893,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Material use, Primary. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000002','2026.1','HDPE_RECYCLED','MATERIAL','kg CO2e/kg',1.768472,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Material use, Closed-loop. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000003','2026.1','PET_VIRGIN','MATERIAL','kg CO2e/kg',3.861583,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Material use, Primary. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000004','2026.1','PET_RECYCLED','MATERIAL','kg CO2e/kg',2.211583,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Material use, Closed-loop. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000005','2026.1','PP_VIRGIN','MATERIAL','kg CO2e/kg',2.575253,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Material use, Primary. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000006','2026.1','PP_RECYCLED','MATERIAL','kg CO2e/kg',1.310253,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Material use, Closed-loop. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000007','2026.1','PLASTIC_MIX_VIRGIN','MATERIAL','kg CO2e/kg',3.170507,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Plastics average, Primary. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000008','2026.1','PLASTIC_MIX_RECYCLED','MATERIAL','kg CO2e/kg',1.573067,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Plastics average, Closed-loop. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000009','2026.1','FILM_MIX_VIRGIN','MATERIAL','kg CO2e/kg',2.914946,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Film average, Primary. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000010','2026.1','FILM_MIX_RECYCLED','MATERIAL','kg CO2e/kg',1.101247,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Film average, Closed-loop. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000011','2026.1','GLASS_CONTAINER_VIRGIN','MATERIAL','kg CO2e/kg',1.402767,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Glass (container, Other), Primary. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000012','2026.1','GLASS_CONTAINER_RECYCLED','MATERIAL','kg CO2e/kg',0.823190,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Glass (container), Closed-loop. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000013','2026.1','PAPER_MIXED_VIRGIN','MATERIAL','kg CO2e/kg',1.287017,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Paper and board mixed, Primary. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000014','2026.1','PAPER_MIXED_RECYCLED','MATERIAL','kg CO2e/kg',1.067288,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Paper and board mixed, Closed-loop. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000015','2026.1','CARDBOARD_VIRGIN','MATERIAL','kg CO2e/kg',1.198239,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Board, Primary. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000016','2026.1','CARDBOARD_RECYCLED','MATERIAL','kg CO2e/kg',1.096628,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Board, Closed-loop. Convertido de kg CO2e/tonne a kg CO2e/kg (dividido entre 1000). Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000019','2026.1','ROAD','TRANSPORT','kg CO2e/t-km',0.097490,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Freighting goods, road HGV average laden. WTW = TTW + WTT. Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000020','2026.1','RAIL','TRANSPORT','kg CO2e/t-km',0.032740,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Freighting goods, rail freight UK. WTW = TTW + WTT. Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000021','2026.1','SEA','TRANSPORT','kg CO2e/t-km',0.019770,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Freighting goods, container ship average. WTW = TTW + WTT. Licencia OGL v3.0.'),
  ('0192f3a1-2222-7000-8000-000000000022','2026.1','AIR','TRANSPORT','kg CO2e/t-km',0.666460,'DEFRA/DESNZ GHG Conversion Factors 2026',2026,'Freighting goods, air freight international (non-UK), without radiative forcing. WTW = TTW + WTT. Licencia OGL v3.0.')
ON CONFLICT (set_version, code, kind) DO UPDATE
  SET unit = EXCLUDED.unit, value = EXCLUDED.value,
      source_name = EXCLUDED.source_name, source_year = EXCLUDED.source_year, notes = EXCLUDED.notes;

-- 5) Distancias (clave natural: origin_country, destination_country, mode).
--    MX -> MX ROAD 1000.00 es un ESCENARIO SINTETICO de demo, no una ruta real (ver missing-data.md).
INSERT INTO country_distances (id, origin_country, destination_country, mode, distance_km) VALUES
  ('0192f3a1-3333-7000-8000-000000000001','MX','MX','ROAD',1000.00)
ON CONFLICT (origin_country, destination_country, mode) DO UPDATE
  SET distance_km = EXCLUDED.distance_km;

-- 6) Configuracion de impacto (clave natural: key)
INSERT INTO impact_config (id, key, value) VALUES
  ('0192f3a1-4444-7000-8000-000000000001','LOW_MAX_RATIO','0.75'),
  ('0192f3a1-4444-7000-8000-000000000002','MEDIUM_MAX_RATIO','1.25')
ON CONFLICT (key) DO UPDATE
  SET value = EXCLUDED.value;

-- 7) Lineas base (clave natural: category_id, factor_set_version).
--    botellas-termos (0.513) y cuidado-personal (0.326) recalculadas tras retirar el aluminio (sustituido por PP_RECYCLED).
--    El category_id se resuelve por slug contra la tabla real: si el slug ya existia con otro
--    UUID, la clave foranea apunta al UUID existente (evita fallo de FK en bases no limpias).
INSERT INTO category_baselines (id, category_id, factor_set_version, kg_co2e_per_unit, source_name, source_year)
SELECT v.baseline_id, c.id, '2026.1', v.kg_co2e_per_unit, 'Producto de referencia EcoShop (cálculo propio)', 2026
FROM (VALUES
  ('0192f3a1-5555-7000-8000-000000000001'::uuid, 'botellas-termos',      0.513::numeric),
  ('0192f3a1-5555-7000-8000-000000000002'::uuid, 'bolsas-reutilizables', 0.113::numeric),
  ('0192f3a1-5555-7000-8000-000000000003'::uuid, 'textiles-hogar',       2.143::numeric),
  ('0192f3a1-5555-7000-8000-000000000004'::uuid, 'cuidado-personal',     0.326::numeric),
  ('0192f3a1-5555-7000-8000-000000000005'::uuid, 'cocina-sostenible',    0.841::numeric)
) AS v (baseline_id, slug, kg_co2e_per_unit)
JOIN categories c ON c.slug = v.slug
ON CONFLICT (category_id, factor_set_version) DO UPDATE
  SET kg_co2e_per_unit = EXCLUDED.kg_co2e_per_unit,
      source_name = EXCLUDED.source_name, source_year = EXCLUDED.source_year;

-- 8) Verificacion de conteos. Debe ser estable tras 1 y 2 ejecuciones (idempotencia).
DO $$
DECLARE
  v_materials int; v_factors int; v_distances int;
  v_config int; v_baselines int; v_categories int; v_active int;
BEGIN
  SELECT count(*) INTO v_materials  FROM materials WHERE code IN ('HDPE_VIRGIN','HDPE_RECYCLED','PET_VIRGIN','PET_RECYCLED','PP_VIRGIN','PP_RECYCLED','PLASTIC_MIX_VIRGIN','PLASTIC_MIX_RECYCLED','FILM_MIX_VIRGIN','FILM_MIX_RECYCLED','GLASS_CONTAINER_VIRGIN','GLASS_CONTAINER_RECYCLED','PAPER_MIXED_VIRGIN','PAPER_MIXED_RECYCLED','CARDBOARD_VIRGIN','CARDBOARD_RECYCLED');
  SELECT count(*) INTO v_factors    FROM emission_factors WHERE set_version = '2026.1';
  SELECT count(*) INTO v_distances  FROM country_distances WHERE origin_country = 'MX' AND destination_country = 'MX' AND mode = 'ROAD';
  SELECT count(*) INTO v_config     FROM impact_config WHERE key IN ('LOW_MAX_RATIO','MEDIUM_MAX_RATIO');
  SELECT count(*) INTO v_baselines  FROM category_baselines WHERE factor_set_version = '2026.1';
  SELECT count(*) INTO v_categories FROM categories WHERE slug IN ('botellas-termos','bolsas-reutilizables','textiles-hogar','cuidado-personal','cocina-sostenible');
  SELECT count(*) INTO v_active     FROM emission_factor_sets WHERE status = 'ACTIVE';

  IF v_materials  <> 16 THEN RAISE EXCEPTION 'materials esperado 16, obtenido %', v_materials; END IF;
  IF v_factors    <> 20 THEN RAISE EXCEPTION 'emission_factors esperado 20, obtenido %', v_factors; END IF;
  IF v_distances  <> 1  THEN RAISE EXCEPTION 'country_distances esperado 1, obtenido %', v_distances; END IF;
  IF v_config     <> 2  THEN RAISE EXCEPTION 'impact_config esperado 2, obtenido %', v_config; END IF;
  IF v_baselines  <> 5  THEN RAISE EXCEPTION 'category_baselines esperado 5, obtenido %', v_baselines; END IF;
  IF v_categories <> 5  THEN RAISE EXCEPTION 'categories esperado 5, obtenido %', v_categories; END IF;
  IF v_active     <> 1  THEN RAISE EXCEPTION 'debe existir exactamente 1 set ACTIVE, obtenido %', v_active; END IF;

  RAISE NOTICE 'Set 2026.1 cargado y verificado: 16 materiales, 20 factores, 1 distancia, 2 config, 5 lineas base, 5 categorias, 1 set activo.';
END $$;

-- 9) Integridad referencial y correspondencia de registros.
--    Cada comprobacion es una ASERCION: si encuentra una inconsistencia ABORTA con
--    RAISE EXCEPTION. No basta con devolver filas: con ON_ERROR_STOP=1 un SELECT con
--    filas inesperadas terminaria con exit 0. Debe pasar tras 1 y 2 ejecuciones.
DO $$
DECLARE
  v_orphan int; v_codes text; v_aluminium int; v_baseline_mismatch int;
BEGIN
  -- a) Toda linea base referencia una categoria y un set existentes.
  SELECT count(*) INTO v_orphan
    FROM category_baselines cb
    LEFT JOIN categories c ON c.id = cb.category_id
    LEFT JOIN emission_factor_sets s ON s.version = cb.factor_set_version
   WHERE c.id IS NULL OR s.version IS NULL;
  IF v_orphan <> 0 THEN RAISE EXCEPTION 'category_baselines sin categoria/set valido: %', v_orphan; END IF;

  -- b) Todo factor MATERIAL tiene un material con el mismo code (no hay FK en el esquema).
  SELECT string_agg(ef.code, ', ') INTO v_codes
    FROM emission_factors ef
    LEFT JOIN materials m ON m.code = ef.code
   WHERE ef.kind = 'MATERIAL' AND ef.set_version = '2026.1' AND m.code IS NULL;
  IF v_codes IS NOT NULL THEN RAISE EXCEPTION 'factores MATERIAL sin material correspondiente: %', v_codes; END IF;

  -- c) No quedan factores de aluminio (retirados por licencia).
  SELECT count(*) INTO v_aluminium
    FROM emission_factors
   WHERE set_version = '2026.1' AND code LIKE 'ALUMINIUM%';
  IF v_aluminium <> 0 THEN RAISE EXCEPTION 'quedan factores de aluminio: %', v_aluminium; END IF;

  -- d) Las lineas base tienen los valores esperados (no solo la cantidad).
  SELECT count(*) INTO v_baseline_mismatch
    FROM (VALUES
      ('botellas-termos',      0.513::numeric),
      ('bolsas-reutilizables', 0.113::numeric),
      ('textiles-hogar',       2.143::numeric),
      ('cuidado-personal',     0.326::numeric),
      ('cocina-sostenible',    0.841::numeric)
    ) AS v (slug, expected)
    JOIN categories c ON c.slug = v.slug
    LEFT JOIN category_baselines cb
      ON cb.category_id = c.id AND cb.factor_set_version = '2026.1'
   WHERE cb.kg_co2e_per_unit IS DISTINCT FROM v.expected;
  IF v_baseline_mismatch <> 0 THEN RAISE EXCEPTION 'lineas base con valor distinto al esperado: %', v_baseline_mismatch; END IF;

  RAISE NOTICE 'Integridad verificada: 0 lineas base huerfanas, 0 materiales sin catalogo, 0 aluminio, 0 valores de linea base fuera de rango.';
END $$;

-- 10) Correspondencia EXACTA con el snapshot (H-02). El conteo del paso 8 no basta:
--     sustituir un factor por otro conserva las 20 filas. Aqui se comparan
--     (code, kind, unit, value, source_name, source_year) en AMBAS direcciones,
--     los 16 materiales con su kind, los 4 codigos de transporte con su unidad
--     y la fuente de las lineas base. Falla si el paquete diverge del JSON.
DO $$
DECLARE
  v_diff_factors int; v_diff_materials int; v_transport int; v_diff_baselines int;
BEGIN
  -- a) Factores del set 2026.1: exactamente los 20 esperados (sin faltantes ni extras).
  WITH expected (code, kind, unit, value, source_name, source_year) AS (VALUES
    ('HDPE_VIRGIN','MATERIAL','kg CO2e/kg',3.092893::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('HDPE_RECYCLED','MATERIAL','kg CO2e/kg',1.768472::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('PET_VIRGIN','MATERIAL','kg CO2e/kg',3.861583::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('PET_RECYCLED','MATERIAL','kg CO2e/kg',2.211583::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('PP_VIRGIN','MATERIAL','kg CO2e/kg',2.575253::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('PP_RECYCLED','MATERIAL','kg CO2e/kg',1.310253::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('PLASTIC_MIX_VIRGIN','MATERIAL','kg CO2e/kg',3.170507::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('PLASTIC_MIX_RECYCLED','MATERIAL','kg CO2e/kg',1.573067::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('FILM_MIX_VIRGIN','MATERIAL','kg CO2e/kg',2.914946::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('FILM_MIX_RECYCLED','MATERIAL','kg CO2e/kg',1.101247::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('GLASS_CONTAINER_VIRGIN','MATERIAL','kg CO2e/kg',1.402767::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('GLASS_CONTAINER_RECYCLED','MATERIAL','kg CO2e/kg',0.823190::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('PAPER_MIXED_VIRGIN','MATERIAL','kg CO2e/kg',1.287017::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('PAPER_MIXED_RECYCLED','MATERIAL','kg CO2e/kg',1.067288::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('CARDBOARD_VIRGIN','MATERIAL','kg CO2e/kg',1.198239::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('CARDBOARD_RECYCLED','MATERIAL','kg CO2e/kg',1.096628::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('ROAD','TRANSPORT','kg CO2e/t-km',0.097490::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('RAIL','TRANSPORT','kg CO2e/t-km',0.032740::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('SEA','TRANSPORT','kg CO2e/t-km',0.019770::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026),
    ('AIR','TRANSPORT','kg CO2e/t-km',0.666460::numeric,'DEFRA/DESNZ GHG Conversion Factors 2026',2026)
  ),
  actual AS (
    SELECT code, kind, unit, value::numeric AS value, source_name, source_year
      FROM emission_factors WHERE set_version = '2026.1'
  ),
  diff AS (
    ( SELECT * FROM actual EXCEPT SELECT * FROM expected )
    UNION ALL
    ( SELECT * FROM expected EXCEPT SELECT * FROM actual )
  )
  SELECT count(*) INTO v_diff_factors FROM diff;
  IF v_diff_factors <> 0 THEN RAISE EXCEPTION 'emission_factors no corresponde al snapshot (code/kind/unit/value/source_name/source_year): % fila(s)', v_diff_factors; END IF;

  -- b) Los 16 materiales esperados existen con el kind correcto (catalogo global: solo se exige presencia).
  SELECT count(*) INTO v_diff_materials
    FROM (VALUES
      ('HDPE_VIRGIN','PLASTIC'),('HDPE_RECYCLED','PLASTIC'),
      ('PET_VIRGIN','PLASTIC'),('PET_RECYCLED','PLASTIC'),
      ('PP_VIRGIN','PLASTIC'),('PP_RECYCLED','PLASTIC'),
      ('PLASTIC_MIX_VIRGIN','PLASTIC'),('PLASTIC_MIX_RECYCLED','PLASTIC'),
      ('FILM_MIX_VIRGIN','PLASTIC'),('FILM_MIX_RECYCLED','PLASTIC'),
      ('GLASS_CONTAINER_VIRGIN','GLASS'),('GLASS_CONTAINER_RECYCLED','GLASS'),
      ('PAPER_MIXED_VIRGIN','PAPER'),('PAPER_MIXED_RECYCLED','PAPER'),
      ('CARDBOARD_VIRGIN','PAPER'),('CARDBOARD_RECYCLED','PAPER')
    ) AS v (code, kind)
    LEFT JOIN materials m ON m.code = v.code AND m.kind = v.kind
   WHERE m.code IS NULL;
  IF v_diff_materials <> 0 THEN RAISE EXCEPTION 'materiales con code/kind faltante o distinto: %', v_diff_materials; END IF;

  -- c) Los 4 codigos de transporte existen con unidad t-km.
  SELECT count(*) INTO v_transport
    FROM emission_factors
   WHERE set_version = '2026.1' AND kind = 'TRANSPORT'
     AND unit = 'kg CO2e/t-km'
     AND code IN ('ROAD','RAIL','SEA','AIR');
  IF v_transport <> 4 THEN RAISE EXCEPTION 'codigos de transporte esperado 4 (ROAD/RAIL/SEA/AIR, kg CO2e/t-km), obtenido %', v_transport; END IF;

  -- d) Las lineas base del set conservan la fuente del snapshot.
  SELECT count(*) INTO v_diff_baselines
    FROM category_baselines
   WHERE factor_set_version = '2026.1'
     AND (source_name IS DISTINCT FROM 'Producto de referencia EcoShop (cálculo propio)'
          OR source_year IS DISTINCT FROM 2026);
  IF v_diff_baselines <> 0 THEN RAISE EXCEPTION 'lineas base con source_name/source_year distinto al snapshot: %', v_diff_baselines; END IF;

  RAISE NOTICE 'Correspondencia exacta verificada: 20 factores (con fuente), 16 materiales, 4 modos de transporte, 5 lineas base.';
END $$;

COMMIT;
