-- Declared footprints replace the combined materials and packaging calculation.
ALTER TABLE product_impact
    ADD COLUMN declared_footprint_kg_co2e numeric(14, 3) CHECK (declared_footprint_kg_co2e > 0),
    ALTER COLUMN kg_materials DROP NOT NULL,
    ALTER COLUMN kg_packaging DROP NOT NULL;

-- Previous versions stored the declared amount in kg_materials.
UPDATE product_impact
SET declared_footprint_kg_co2e = kg_materials, kg_materials = NULL, kg_packaging = NULL
WHERE quality IN ('DECLARED', 'VERIFIED');
