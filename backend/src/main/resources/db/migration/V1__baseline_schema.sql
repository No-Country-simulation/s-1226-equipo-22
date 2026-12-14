-- EcoShop baseline schema (ARCHITECTURE §15). SQL-only Flyway; no ORM DDL.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE OR REPLACE FUNCTION set_updated_at()
RETURNS trigger AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- 15.1 Identity and brands

CREATE TABLE users (
    id uuid PRIMARY KEY,
    auth_subject text NOT NULL UNIQUE,
    email text NOT NULL,
    email_verified boolean NOT NULL DEFAULT false,
    display_name text,
    is_platform_admin boolean NOT NULL DEFAULT false,
    deleted_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE addresses (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES users (id),
    country text NOT NULL,
    recipient_name text NOT NULL,
    line1 text NOT NULL,
    line2 text,
    city text NOT NULL,
    state_region text NOT NULL,
    postal_code text NOT NULL,
    phone text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE brands (
    id uuid PRIMARY KEY,
    slug text NOT NULL UNIQUE,
    name text NOT NULL,
    description text,
    logo_file_id text,
    logo_path text,
    status text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE brand_members (
    id uuid PRIMARY KEY,
    brand_id uuid NOT NULL REFERENCES brands (id),
    user_id uuid NOT NULL REFERENCES users (id),
    role text NOT NULL CHECK (role IN ('OWNER', 'MANAGER')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (brand_id, user_id)
);

CREATE TABLE brand_invitations (
    id uuid PRIMARY KEY,
    brand_id uuid NOT NULL REFERENCES brands (id),
    email text NOT NULL,
    role text NOT NULL CHECK (role IN ('OWNER', 'MANAGER')),
    token_hash text NOT NULL,
    expires_at timestamptz NOT NULL,
    accepted_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

-- 15.2 Catalog

CREATE TABLE categories (
    id uuid PRIMARY KEY,
    slug text NOT NULL UNIQUE,
    name text NOT NULL,
    parent_id uuid REFERENCES categories (id),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE materials (
    id uuid PRIMARY KEY,
    code text NOT NULL UNIQUE,
    name_es text NOT NULL,
    kind text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE products (
    id uuid PRIMARY KEY,
    brand_id uuid NOT NULL REFERENCES brands (id),
    category_id uuid NOT NULL REFERENCES categories (id),
    slug text NOT NULL UNIQUE,
    name text NOT NULL,
    description text,
    status text NOT NULL CHECK (status IN ('DRAFT', 'ACTIVE', 'ARCHIVED')),
    origin_country text,
    transport_mode text CHECK (transport_mode IN ('ROAD', 'SEA', 'AIR', 'RAIL')),
    no_packaging boolean NOT NULL DEFAULT false,
    declared_footprint_kg_co2e numeric(14, 3),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE product_materials (
    id uuid PRIMARY KEY,
    product_id uuid NOT NULL REFERENCES products (id),
    material_code text NOT NULL REFERENCES materials (code),
    mass_kg numeric(12, 3) NOT NULL CHECK (mass_kg > 0),
    is_packaging boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE product_skus (
    id uuid PRIMARY KEY,
    product_id uuid NOT NULL REFERENCES products (id),
    sku_code text NOT NULL UNIQUE,
    attributes jsonb NOT NULL DEFAULT '{}'::jsonb,
    stock_on_hand integer NOT NULL DEFAULT 0,
    stock_reserved integer NOT NULL DEFAULT 0,
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CHECK (stock_reserved >= 0 AND stock_reserved <= stock_on_hand)
);

CREATE TABLE product_prices (
    id uuid PRIMARY KEY,
    sku_id uuid NOT NULL REFERENCES product_skus (id),
    country text NOT NULL,
    currency text NOT NULL,
    amount numeric(14, 2) NOT NULL CHECK (amount >= 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (sku_id, country)
);

CREATE TABLE product_images (
    id uuid PRIMARY KEY,
    product_id uuid NOT NULL REFERENCES products (id),
    file_id text NOT NULL,
    file_path text NOT NULL,
    width integer,
    height integer,
    alt text NOT NULL,
    position integer NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE shipping_rates (
    id uuid PRIMARY KEY,
    brand_id uuid NOT NULL REFERENCES brands (id),
    country text NOT NULL,
    amount numeric(14, 2) NOT NULL CHECK (amount >= 0),
    free_over numeric(14, 2) CHECK (free_over IS NULL OR free_over >= 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (brand_id, country)
);

-- 15.3 Impact

CREATE TABLE emission_factor_sets (
    id uuid PRIMARY KEY,
    version text NOT NULL UNIQUE,
    status text NOT NULL CHECK (status IN ('DRAFT', 'ACTIVE', 'RETIRED')),
    published_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_emission_factor_sets_one_active
    ON emission_factor_sets ((true))
    WHERE status = 'ACTIVE';

CREATE TABLE emission_factors (
    id uuid PRIMARY KEY,
    set_version text NOT NULL REFERENCES emission_factor_sets (version),
    code text NOT NULL,
    kind text NOT NULL CHECK (kind IN ('MATERIAL', 'TRANSPORT')),
    unit text NOT NULL,
    value numeric(18, 6) NOT NULL CHECK (value >= 0),
    source_name text NOT NULL,
    source_year integer NOT NULL,
    notes text,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (set_version, code, kind)
);

CREATE TABLE country_distances (
    id uuid PRIMARY KEY,
    origin_country text NOT NULL,
    destination_country text NOT NULL,
    mode text NOT NULL CHECK (mode IN ('ROAD', 'SEA', 'AIR', 'RAIL')),
    distance_km numeric(12, 2) NOT NULL CHECK (distance_km >= 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (origin_country, destination_country, mode)
);

CREATE TABLE impact_config (
    id uuid PRIMARY KEY,
    key text NOT NULL UNIQUE,
    value text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE category_baselines (
    id uuid PRIMARY KEY,
    category_id uuid NOT NULL REFERENCES categories (id),
    factor_set_version text NOT NULL REFERENCES emission_factor_sets (version),
    kg_co2e_per_unit numeric(14, 3) NOT NULL CHECK (kg_co2e_per_unit > 0),
    source_name text NOT NULL,
    source_year integer NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (category_id, factor_set_version)
);

CREATE TABLE product_impact (
    id uuid PRIMARY KEY,
    product_id uuid NOT NULL REFERENCES products (id),
    country text NOT NULL,
    footprint_kg_co2e numeric(14, 3) NOT NULL CHECK (footprint_kg_co2e > 0),
    kg_materials numeric(14, 3) NOT NULL,
    kg_packaging numeric(14, 3) NOT NULL,
    kg_transport numeric(14, 3) NOT NULL,
    quality text NOT NULL CHECK (quality IN ('ESTIMATED', 'DECLARED', 'VERIFIED')),
    level text NOT NULL CHECK (level IN ('LOW_IMPACT', 'MEDIUM_IMPACT', 'HIGH_IMPACT', 'NEUTRAL', 'UNRATED')),
    baseline_kg_co2e numeric(14, 3),
    factor_set_version text NOT NULL REFERENCES emission_factor_sets (version),
    computed_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (product_id, country)
);

-- 15.4 Certifications

CREATE TABLE certifications (
    id uuid PRIMARY KEY,
    brand_id uuid NOT NULL REFERENCES brands (id),
    type text NOT NULL CHECK (type IN ('FAIR_TRADE', 'CARBON_NEUTRAL', 'ECOLABEL', 'LCA_REPORT')),
    status text NOT NULL CHECK (status IN ('PENDING_REVIEW', 'VERIFIED', 'REJECTED', 'EXPIRED')),
    issuer text,
    certificate_number text,
    valid_until date,
    document_file_id text,
    document_path text,
    reject_reason text CHECK (reject_reason IN ('ILLEGIBLE', 'EXPIRED_DOCUMENT', 'NOT_MATCHING_BRAND', 'NOT_MATCHING_TYPE', 'OTHER')),
    reviewed_by uuid REFERENCES users (id),
    reviewed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE product_certifications (
    id uuid PRIMARY KEY,
    product_id uuid NOT NULL REFERENCES products (id),
    certification_id uuid NOT NULL REFERENCES certifications (id),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (product_id, certification_id)
);

CREATE TABLE certification_review_history (
    id uuid PRIMARY KEY,
    certification_id uuid NOT NULL REFERENCES certifications (id),
    sequence integer NOT NULL,
    decision text NOT NULL,
    snapshot jsonb NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT now(),
    actor_id uuid REFERENCES users (id),
    UNIQUE (certification_id, sequence)
);

-- 15.5 Orders, payments and inventory

CREATE TABLE orders (
    id uuid PRIMARY KEY,
    order_number text NOT NULL UNIQUE,
    user_id uuid NOT NULL REFERENCES users (id),
    country text NOT NULL,
    currency text NOT NULL,
    status text NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'PAID', 'CANCELLED', 'EXPIRED', 'REFUNDED')),
    items_total numeric(14, 2) NOT NULL,
    shipping_total numeric(14, 2),
    total numeric(14, 2),
    shipping_address jsonb NOT NULL,
    impact_footprint_kg_co2e numeric(14, 3),
    impact_avoided_kg_co2e numeric(14, 3),
    factor_set_version text,
    reservation_expires_at timestamptz,
    refund_reason text CHECK (refund_reason IN (
        'CUSTOMER_REQUEST', 'BRAND_UNABLE_TO_FULFILL', 'LATE_PAYMENT_NO_STOCK', 'CHARGEBACK', 'OTHER'
    )),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE order_items (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES orders (id),
    sku_id uuid NOT NULL,
    product_id uuid NOT NULL,
    brand_id uuid NOT NULL,
    name text NOT NULL,
    sku_attributes jsonb,
    quantity integer NOT NULL CHECK (quantity BETWEEN 1 AND 20),
    unit_price numeric(14, 2) NOT NULL,
    line_total numeric(14, 2) NOT NULL,
    footprint_kg_co2e_unit numeric(14, 3),
    baseline_kg_co2e numeric(14, 3),
    impact_level text,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE order_fulfillments (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES orders (id),
    brand_id uuid NOT NULL REFERENCES brands (id),
    status text NOT NULL CHECK (status IN ('PENDING', 'PROCESSING', 'SHIPPED', 'DELIVERED', 'CANCELLED')),
    shipping_cost numeric(14, 2),
    tracking_code text,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (order_id, brand_id)
);

CREATE TABLE payments (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES orders (id),
    provider text NOT NULL CHECK (provider IN ('MERCADO_PAGO')),
    status text NOT NULL CHECK (status IN (
        'PENDING', 'APPROVED', 'REJECTED', 'CANCELLED', 'REFUNDED', 'CHARGED_BACK'
    )),
    provider_preference_id text,
    provider_payment_id text,
    method text,
    amount numeric(14, 2) NOT NULL,
    approved_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE refund_operations (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES orders (id),
    payment_id uuid NOT NULL REFERENCES payments (id),
    idempotency_key text NOT NULL UNIQUE,
    status text NOT NULL CHECK (status IN ('REQUESTED', 'CONFIRMED', 'FAILED')),
    provider_refund_id text,
    attempts integer NOT NULL DEFAULT 0,
    last_error_code text,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (order_id)
);

CREATE TABLE provider_events (
    id uuid PRIMARY KEY,
    provider text NOT NULL,
    provider_payment_id text NOT NULL,
    provider_status text NOT NULL,
    provider_updated_at timestamptz NOT NULL,
    processing_result text,
    received_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (provider, provider_payment_id, provider_status, provider_updated_at)
);

CREATE TABLE stock_reservations (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES orders (id),
    sku_id uuid NOT NULL REFERENCES product_skus (id),
    quantity integer NOT NULL CHECK (quantity > 0),
    status text NOT NULL CHECK (status IN ('HELD', 'CONSUMED', 'RELEASED')),
    expires_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE idempotency_keys (
    id uuid PRIMARY KEY,
    key text NOT NULL,
    user_id uuid NOT NULL REFERENCES users (id),
    request_hash text NOT NULL,
    response_snapshot jsonb,
    expires_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (user_id, key)
);

CREATE TABLE account_deletion_jobs (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES users (id),
    status text NOT NULL CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED')),
    attempts integer NOT NULL DEFAULT 0,
    last_error_code text,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

-- 15.6 Content, agent and support

CREATE TABLE faq_entries (
    id uuid PRIMARY KEY,
    question text NOT NULL,
    answer text NOT NULL,
    country_scope text,
    published boolean NOT NULL DEFAULT false,
    search_vector tsvector GENERATED ALWAYS AS (
        to_tsvector('spanish', coalesce(question, '') || ' ' || coalesce(answer, ''))
    ) STORED,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_faq_entries_search ON faq_entries USING gin (search_vector);

CREATE TABLE articles (
    id uuid PRIMARY KEY,
    slug text NOT NULL UNIQUE,
    title text NOT NULL,
    body_markdown text NOT NULL,
    published_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE support_requests (
    id uuid PRIMARY KEY,
    email text NOT NULL,
    name text NOT NULL,
    message text NOT NULL,
    country text,
    status text NOT NULL CHECK (status IN ('OPEN', 'CLOSED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE agent_interactions (
    id uuid PRIMARY KEY,
    occurred_at timestamptz NOT NULL DEFAULT now(),
    country text,
    intent text,
    confidence_global numeric(4, 3),
    status text,
    escalation_reasons jsonb,
    latency_ms integer,
    message_redacted text
);

CREATE TABLE email_outbox (
    id uuid PRIMARY KEY,
    type text NOT NULL,
    to_address text NOT NULL,
    payload jsonb NOT NULL,
    priority integer NOT NULL DEFAULT 0,
    status text NOT NULL CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    attempts integer NOT NULL DEFAULT 0,
    next_attempt_at timestamptz,
    last_error_code text,
    sent_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE catalog_state (
    singleton smallint PRIMARY KEY DEFAULT 1 CHECK (singleton = 1),
    dirty_at timestamptz,
    last_build_triggered_at timestamptz
);

INSERT INTO catalog_state (singleton) VALUES (1);

CREATE TABLE audit_log (
    id uuid PRIMARY KEY,
    actor_id uuid,
    action text NOT NULL,
    entity_type text NOT NULL,
    entity_id uuid,
    metadata jsonb,
    occurred_at timestamptz NOT NULL DEFAULT now()
);

CREATE TRIGGER trg_users_updated_at BEFORE UPDATE ON users FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_addresses_updated_at BEFORE UPDATE ON addresses FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_brands_updated_at BEFORE UPDATE ON brands FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_brand_members_updated_at BEFORE UPDATE ON brand_members FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_brand_invitations_updated_at BEFORE UPDATE ON brand_invitations FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_categories_updated_at BEFORE UPDATE ON categories FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_materials_updated_at BEFORE UPDATE ON materials FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_products_updated_at BEFORE UPDATE ON products FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_product_materials_updated_at BEFORE UPDATE ON product_materials FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_product_skus_updated_at BEFORE UPDATE ON product_skus FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_product_prices_updated_at BEFORE UPDATE ON product_prices FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_product_images_updated_at BEFORE UPDATE ON product_images FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_shipping_rates_updated_at BEFORE UPDATE ON shipping_rates FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_emission_factor_sets_updated_at BEFORE UPDATE ON emission_factor_sets FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_emission_factors_updated_at BEFORE UPDATE ON emission_factors FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_country_distances_updated_at BEFORE UPDATE ON country_distances FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_impact_config_updated_at BEFORE UPDATE ON impact_config FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_category_baselines_updated_at BEFORE UPDATE ON category_baselines FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_product_impact_updated_at BEFORE UPDATE ON product_impact FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_certifications_updated_at BEFORE UPDATE ON certifications FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_product_certifications_updated_at BEFORE UPDATE ON product_certifications FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_orders_updated_at BEFORE UPDATE ON orders FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_order_fulfillments_updated_at BEFORE UPDATE ON order_fulfillments FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_payments_updated_at BEFORE UPDATE ON payments FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_refund_operations_updated_at BEFORE UPDATE ON refund_operations FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_stock_reservations_updated_at BEFORE UPDATE ON stock_reservations FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_account_deletion_jobs_updated_at BEFORE UPDATE ON account_deletion_jobs FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_faq_entries_updated_at BEFORE UPDATE ON faq_entries FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_articles_updated_at BEFORE UPDATE ON articles FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_support_requests_updated_at BEFORE UPDATE ON support_requests FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_email_outbox_updated_at BEFORE UPDATE ON email_outbox FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE INDEX idx_addresses_user_id ON addresses (user_id);
CREATE INDEX idx_products_brand_id ON products (brand_id);
CREATE INDEX idx_products_category_id ON products (category_id);
CREATE INDEX idx_products_status ON products (status);
CREATE INDEX idx_product_skus_product_id ON product_skus (product_id);
CREATE INDEX idx_orders_user_id ON orders (user_id);
CREATE INDEX idx_orders_status_reservation_expires_at ON orders (status, reservation_expires_at);
CREATE INDEX idx_stock_reservations_order_id ON stock_reservations (order_id);
CREATE INDEX idx_payments_order_id ON payments (order_id);
CREATE INDEX idx_payments_provider_payment_id ON payments (provider, provider_payment_id);
