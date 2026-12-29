-- Puerta Backend para el agente de IA (ARCHITECTURE §18.1, §15.6).
-- Contadores durables de los límites de uso del chat: tope diario del agente y
-- límites por hora por sesión y por IP. El identificador de IP nunca se guarda en
-- claro: el Backend usa un hash como clave de cubo. Migración aditiva y compatible
-- hacia atrás.

CREATE TABLE agent_rate_limit_counters (
    bucket_key text PRIMARY KEY,
    window_start timestamptz NOT NULL,
    count integer NOT NULL DEFAULT 0,
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_agent_rate_limit_counters_updated_at
    ON agent_rate_limit_counters (updated_at);
