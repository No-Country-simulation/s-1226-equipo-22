ALTER TABLE support_requests ADD COLUMN closed_at timestamptz;
ALTER TABLE support_requests ADD COLUMN closure_key text;
ALTER TABLE support_requests ADD COLUMN closure_hash text;
ALTER TABLE email_outbox ADD COLUMN event_key text UNIQUE;
ALTER TABLE email_outbox ADD COLUMN lease_token uuid;
ALTER TABLE email_outbox ADD COLUMN lease_until timestamptz;
ALTER TABLE email_outbox ADD COLUMN failed_at timestamptz;
CREATE INDEX ix_email_outbox_due ON email_outbox (next_attempt_at, priority) WHERE status = 'PENDING';
CREATE INDEX ix_support_open_age ON support_requests (created_at) WHERE status = 'OPEN';
CREATE TABLE support_rate_limits (
    bucket_key text PRIMARY KEY,
    window_start timestamptz NOT NULL,
    count integer NOT NULL
);
CREATE TABLE email_dispatch_gate (
    singleton smallint PRIMARY KEY CHECK (singleton = 1),
    next_at timestamptz NOT NULL
);
INSERT INTO email_dispatch_gate VALUES (1, now());
