-- Dellivery NDR Rescue — Canonical PostgreSQL Schema (No Flyway)
-- Apply identically to local PostgreSQL (dev) and Supabase PostgreSQL (prod).
-- Hibernate runs with ddl-auto=validate in prod.

CREATE TABLE IF NOT EXISTS brand_configs (
    brand_code            VARCHAR(64) PRIMARY KEY,
    brand_name            VARCHAR(128) NOT NULL,
    default_language      VARCHAR(16) NOT NULL DEFAULT 'en',
    max_attempts          INTEGER NOT NULL DEFAULT 5,
    allow_prepaid_switch  BOOLEAN NOT NULL DEFAULT TRUE,
    allow_address_change  BOOLEAN NOT NULL DEFAULT TRUE,
    sla_reminder_minutes  INTEGER NOT NULL DEFAULT 240,
    sla_escalation_minutes INTEGER NOT NULL DEFAULT 720,
    support_label         VARCHAR(128) NOT NULL DEFAULT 'Support Team',
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS shipments (
    id                 BIGSERIAL PRIMARY KEY,
    awb                VARCHAR(64) NOT NULL UNIQUE,
    brand_code         VARCHAR(64) NOT NULL REFERENCES brand_configs(brand_code),
    brand_name         VARCHAR(128) NOT NULL,
    customer_name      VARCHAR(160),
    customer_phone_hash VARCHAR(128),
    customer_phone_masked VARCHAR(32),
    preferred_language VARCHAR(16) NOT NULL DEFAULT 'en',
    payment_mode       VARCHAR(24) NOT NULL DEFAULT 'COD',
    cod_amount         NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    attempt_no         INTEGER NOT NULL DEFAULT 1,
    reason_code        VARCHAR(64) NOT NULL,
    courier_remark     VARCHAR(255),
    pincode            VARCHAR(16),
    city               VARCHAR(100),
    state              VARCHAR(100),
    opted_out          BOOLEAN NOT NULL DEFAULT FALSE,
    status             VARCHAR(40) NOT NULL DEFAULT 'NDR_OPEN',
    last_ndr_event_id  VARCHAR(128),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_shipments_brand_code ON shipments(brand_code);
CREATE INDEX IF NOT EXISTS idx_shipments_reason_code ON shipments(reason_code);
CREATE INDEX IF NOT EXISTS idx_shipments_status ON shipments(status);
CREATE INDEX IF NOT EXISTS idx_shipments_language ON shipments(preferred_language);
CREATE INDEX IF NOT EXISTS idx_shipments_created_at ON shipments(created_at);
CREATE INDEX IF NOT EXISTS idx_shipments_updated_at ON shipments(updated_at DESC);

CREATE TABLE IF NOT EXISTS conversations (
    id                        BIGSERIAL PRIMARY KEY,
    shipment_id               BIGINT NOT NULL REFERENCES shipments(id),
    awb                       VARCHAR(64) NOT NULL,
    attempt_no                INTEGER NOT NULL DEFAULT 1,
    status                    VARCHAR(40) NOT NULL DEFAULT 'CREATED',
    language                  VARCHAR(16) NOT NULL DEFAULT 'en',
    human_takeover            BOOLEAN NOT NULL DEFAULT FALSE,
    sla_reminder_sent         BOOLEAN NOT NULL DEFAULT FALSE,
    sla_reminder_sent_at      TIMESTAMPTZ,
    last_customer_message_at  TIMESTAMPTZ,
    last_outbound_at          TIMESTAMPTZ,
    pending_action            VARCHAR(40),
    pending_action_payload    TEXT,
    last_ai_classification    VARCHAR(64),
    last_ai_confidence        NUMERIC(5, 4),
    escalation_reason         VARCHAR(128),
    resolved_at               TIMESTAMPTZ,
    created_at                TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_conversations_awb ON conversations(awb);
CREATE INDEX IF NOT EXISTS idx_conversations_shipment_id ON conversations(shipment_id);
CREATE INDEX IF NOT EXISTS idx_conversations_status ON conversations(status);
CREATE INDEX IF NOT EXISTS idx_conversations_awb_created ON conversations(awb, created_at DESC);

CREATE TABLE IF NOT EXISTS messages (
    id                  BIGSERIAL PRIMARY KEY,
    conversation_id     BIGINT NOT NULL REFERENCES conversations(id),
    awb                 VARCHAR(64) NOT NULL,
    direction           VARCHAR(16) NOT NULL,
    sender_type         VARCHAR(24) NOT NULL,
    content_type        VARCHAR(24) NOT NULL DEFAULT 'TEXT',
    body_masked         TEXT NOT NULL,
    language            VARCHAR(16) NOT NULL DEFAULT 'en',
    template_key        VARCHAR(80),
    ai_model            VARCHAR(64),
    ai_intent           VARCHAR(64),
    ai_confidence       NUMERIC(5, 4),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_messages_conversation_id ON messages(conversation_id);
CREATE INDEX IF NOT EXISTS idx_messages_awb ON messages(awb);
CREATE INDEX IF NOT EXISTS idx_messages_conv_created ON messages(conversation_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_messages_direction_awb ON messages(direction, awb);

CREATE TABLE IF NOT EXISTS shipment_events (
    id              BIGSERIAL PRIMARY KEY,
    shipment_id     BIGINT NOT NULL REFERENCES shipments(id),
    conversation_id BIGINT REFERENCES conversations(id),
    awb             VARCHAR(64) NOT NULL,
    event_type      VARCHAR(64) NOT NULL,
    event_source    VARCHAR(32) NOT NULL,
    summary         TEXT NOT NULL,
    metadata_json   TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_shipment_events_awb ON shipment_events(awb);
CREATE INDEX IF NOT EXISTS idx_shipment_events_conv ON shipment_events(conversation_id);

CREATE TABLE IF NOT EXISTS rescue_outcomes (
    id                      BIGSERIAL PRIMARY KEY,
    shipment_id             BIGINT NOT NULL REFERENCES shipments(id),
    conversation_id         BIGINT NOT NULL REFERENCES conversations(id),
    awb                     VARCHAR(64) NOT NULL,
    brand_code              VARCHAR(64) NOT NULL,
    reason_code             VARCHAR(64) NOT NULL,
    language                VARCHAR(16) NOT NULL,
    outcome                 VARCHAR(48) NOT NULL,
    action_taken            VARCHAR(48),
    idempotency_key         VARCHAR(160),
    resolution_seconds      BIGINT,
    total_ai_cost_usd       NUMERIC(12, 8) NOT NULL DEFAULT 0.00000000,
    total_ai_calls          INTEGER NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_rescue_outcomes_brand ON rescue_outcomes(brand_code);
CREATE INDEX IF NOT EXISTS idx_rescue_outcomes_outcome ON rescue_outcomes(outcome);
CREATE INDEX IF NOT EXISTS idx_rescue_outcomes_created_at ON rescue_outcomes(created_at);

CREATE TABLE IF NOT EXISTS idempotency_records (
    id                BIGSERIAL PRIMARY KEY,
    idempotency_key   VARCHAR(160) NOT NULL UNIQUE,
    operation_type    VARCHAR(64) NOT NULL,
    awb               VARCHAR(64) NOT NULL,
    request_hash      VARCHAR(128),
    response_status   INTEGER,
    response_body     TEXT,
    state             VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_idempotency_awb ON idempotency_records(awb);

CREATE TABLE IF NOT EXISTS ai_usage_logs (
    id                    BIGSERIAL PRIMARY KEY,
    conversation_id       BIGINT REFERENCES conversations(id),
    awb                   VARCHAR(64),
    model_name            VARCHAR(64) NOT NULL,
    model_tier            VARCHAR(24) NOT NULL,
    purpose               VARCHAR(64) NOT NULL,
    prompt_tokens         INTEGER NOT NULL DEFAULT 0,
    cached_input_tokens   INTEGER NOT NULL DEFAULT 0,
    question_tokens       INTEGER NOT NULL DEFAULT 0,
    output_tokens         INTEGER NOT NULL DEFAULT 0,
    thought_tokens        INTEGER NOT NULL DEFAULT 0,
    total_tokens          INTEGER NOT NULL DEFAULT 0,
    cost_usd              NUMERIC(12, 8) NOT NULL DEFAULT 0.00000000,
    fallback_mode         BOOLEAN NOT NULL DEFAULT FALSE,
    latency_ms            INTEGER NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ai_usage_logs_conv ON ai_usage_logs(conversation_id);
CREATE INDEX IF NOT EXISTS idx_ai_usage_logs_awb ON ai_usage_logs(awb);
CREATE INDEX IF NOT EXISTS idx_ai_usage_logs_model ON ai_usage_logs(model_name);

CREATE TABLE IF NOT EXISTS ndr_queue (
    id             BIGSERIAL PRIMARY KEY,
    dedup_key      VARCHAR(255) NOT NULL UNIQUE,
    source         VARCHAR(24) NOT NULL,
    awb            VARCHAR(64) NOT NULL,
    attempt_no     INTEGER NOT NULL DEFAULT 1,
    reason_code    VARCHAR(64),
    brand_code     VARCHAR(64),
    payload_json   TEXT NOT NULL,
    status         VARCHAR(24) NOT NULL DEFAULT 'QUEUED',
    retry_count    INTEGER NOT NULL DEFAULT 0,
    last_error     TEXT,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    processed_at   TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_ndr_queue_status_created ON ndr_queue(status, created_at);
CREATE INDEX IF NOT EXISTS idx_ndr_queue_status_processed ON ndr_queue(status, processed_at DESC, id DESC);

CREATE TABLE IF NOT EXISTS queue_control (
    id                   INTEGER PRIMARY KEY,
    auto_dispatch_paused BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO queue_control (id, auto_dispatch_paused)
VALUES (1, FALSE)
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS user_preferences (
    user_email             VARCHAR(160) PRIMARY KEY,
    country                VARCHAR(8) NOT NULL DEFAULT 'IN',
    currency               VARCHAR(8) NOT NULL DEFAULT 'INR',
    show_routing_inspector BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS ops_users (
    email       VARCHAR(160) PRIMARY KEY,
    password    VARCHAR(255) NOT NULL,
    full_name   VARCHAR(128) NOT NULL DEFAULT 'Ops Admin',
    role        VARCHAR(32) NOT NULL DEFAULT 'ADMIN',
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO ops_users (email, password, full_name, role, active)
VALUES ('admin@dellivery.demo', 'demo-admin-2026', 'Demo Ops Admin', 'ADMIN', TRUE)
ON CONFLICT (email) DO NOTHING;

-- Seed 10 real Dellivery TMS brands + DEFAULT
INSERT INTO brand_configs (brand_code, brand_name, default_language, support_label) VALUES
    ('WAKEFIT', 'Wakefit', 'en', 'Wakefit Delivery Support'),
    ('BOAT', 'boAt', 'en', 'boAt Delivery Support'),
    ('MAMAEARTH', 'Mamaearth', 'en', 'Mamaearth Delivery Support'),
    ('PLUM', 'Plum', 'en', 'Plum Delivery Support'),
    ('SUGAR_COSMETICS', 'Sugar Cosmetics', 'en', 'Sugar Cosmetics Support'),
    ('BEWAKOOF', 'Bewakoof', 'en', 'Bewakoof Delivery Support'),
    ('LENSKART_LITE', 'Lenskart Lite', 'en', 'Lenskart Lite Support'),
    ('BOMBAY_SHAVING_CO', 'Bombay Shaving Co', 'en', 'Bombay Shaving Co Support'),
    ('SNITCH', 'Snitch', 'en', 'Snitch Delivery Support'),
    ('THE_SOULED_STORE', 'The Souled Store', 'en', 'The Souled Store Support'),
    ('DEFAULT', 'Dellivery Partner Brand', 'en', 'Delivery Support')
ON CONFLICT (brand_code) DO NOTHING;
