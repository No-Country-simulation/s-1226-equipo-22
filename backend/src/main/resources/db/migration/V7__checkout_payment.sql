-- Checkout y creación de pago (ARCHITECTURE §3.2, §10, §15.5).
-- Migración aditiva y compatible hacia atrás: agrega la URL de redirección de la
-- preferencia de Mercado Pago, la secuencia del número legible de pedido y los
-- índices de consulta del historial y de los pagos.

-- Número legible del pedido (ECO-000123). Lo genera la base de datos para que dos
-- pedidos concurrentes nunca colisionen ni reutilicen un número.
CREATE SEQUENCE order_number_seq START 1;

ALTER TABLE orders
    ALTER COLUMN order_number SET DEFAULT 'ECO-' || lpad(nextval('order_number_seq')::text, 6, '0');

-- Conserva la secuencia por delante de los números ya existentes al aplicar esta
-- migración sobre una base persistente. El formato ECO-<número> es el que usa la app.
SELECT setval('order_number_seq', COALESCE((
    SELECT max(substring(order_number FROM '^ECO-([0-9]+)$')::bigint)
    FROM orders
    WHERE order_number ~ '^ECO-[0-9]+$'
), 0) + 1, false);

-- URL de la preferencia (Checkout Pro). Solo se expone mientras el pedido está en
-- PENDING_PAYMENT (ARCHITECTURE §6.2, §15.7).
ALTER TABLE payments ADD COLUMN preference_redirect_url text;

-- Historial del cliente paginado por fecha.
CREATE INDEX idx_orders_user_created_at ON orders (user_id, created_at DESC);

-- Búsqueda del pago por identificador de Mercado Pago (webhook y sync). El índice por
-- pedido ya existe en el esquema base (idx_payments_order_id).
CREATE UNIQUE INDEX uq_payments_provider_payment_id
    ON payments (provider_payment_id)
    WHERE provider_payment_id IS NOT NULL;
