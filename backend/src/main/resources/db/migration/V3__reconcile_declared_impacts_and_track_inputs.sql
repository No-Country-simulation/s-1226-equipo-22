-- Repair declared totals from older installations where packaging was included.
UPDATE product_impact
SET footprint_kg_co2e = declared_footprint_kg_co2e + kg_transport
WHERE declared_footprint_kg_co2e IS NOT NULL
  AND footprint_kg_co2e <> declared_footprint_kg_co2e + kg_transport;

-- Existing results are refreshed on their next publication.
ALTER TABLE product_impact ADD COLUMN input_signature text;
