-- Protección de pagos tardíos (ARCHITECTURE §0.3, §7.2, §10.4, §11.3).
-- Registra el instante en que una reserva vencida pasó a EXPIRED, que es el ancla de la
-- ventana de pago tardío (LATE_PAYMENT_WINDOW_DAYS). Migración aditiva y compatible
-- hacia atrás: los pedidos ya EXPIRED conservan NULL y la ventana cae a created_at.

ALTER TABLE orders ADD COLUMN expired_at timestamptz;
