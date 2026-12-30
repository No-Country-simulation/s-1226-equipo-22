-- Alertas durables para pagos que requieren seguimiento operativo (ARCHITECTURE §18.2).
CREATE TABLE payment_operational_alerts (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES orders (id),
    alert_type text NOT NULL,
    status text NOT NULL CHECK (status IN ('OPEN', 'RESOLVED')),
    details jsonb NOT NULL DEFAULT '{}'::jsonb,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    resolved_at timestamptz,
    UNIQUE (order_id, alert_type)
);

CREATE INDEX idx_payment_operational_alerts_open
    ON payment_operational_alerts (updated_at)
    WHERE status = 'OPEN';
