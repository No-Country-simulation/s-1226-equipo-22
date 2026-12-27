-- Product column updates already lock the product row. Child input edits must
-- take the same lock so publication sees a consistent signature and calculation.
CREATE FUNCTION lock_impact_input_product() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    old_product uuid;
    new_product uuid;
BEGIN
    IF TG_OP <> 'INSERT' THEN old_product := OLD.product_id; END IF;
    IF TG_OP <> 'DELETE' THEN new_product := NEW.product_id; END IF;
    PERFORM id FROM products
      WHERE id IN (old_product, new_product)
      ORDER BY id FOR UPDATE;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER lock_material_impact_product
    BEFORE INSERT OR UPDATE OR DELETE ON product_materials
    FOR EACH ROW EXECUTE FUNCTION lock_impact_input_product();

CREATE TRIGGER lock_certification_impact_product
    BEFORE INSERT OR UPDATE OR DELETE ON product_certifications
    FOR EACH ROW EXECUTE FUNCTION lock_impact_input_product();

CREATE FUNCTION lock_certification_products() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM p.id FROM products p
      WHERE p.id IN (SELECT pc.product_id FROM product_certifications pc WHERE pc.certification_id = OLD.id)
      ORDER BY p.id FOR UPDATE;
    RETURN NEW;
END;
$$;

CREATE TRIGGER lock_certification_impact_products
    BEFORE UPDATE OF type, status, valid_until, brand_id ON certifications
    FOR EACH ROW EXECUTE FUNCTION lock_certification_products();
