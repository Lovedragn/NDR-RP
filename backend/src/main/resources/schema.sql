-- Dellivery NDR Rescue — Canonical Normalized PostgreSQL Schema (No Flyway)
-- Apply identically to local PostgreSQL (dev) and Supabase PostgreSQL (prod).
-- Hibernate runs with ddl-auto=validate in prod.

-- =====================================================================
-- Lookup / Reference Tables
-- =====================================================================

CREATE TABLE IF NOT EXISTS brand_configs (
    brand_name  VARCHAR(128) PRIMARY KEY,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS ndr_reasons (
    code  VARCHAR(64) PRIMARY KEY,
    label VARCHAR(128) NOT NULL
);

CREATE TABLE IF NOT EXISTS languages (
    code  VARCHAR(16) PRIMARY KEY,
    label VARCHAR(64) NOT NULL
);

CREATE TABLE IF NOT EXISTS cities (
    name VARCHAR(100) PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS ai_models (
    model_name VARCHAR(64) PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS payment_modes (
    code VARCHAR(24) PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS shipment_statuses (
    code VARCHAR(40) PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS conversation_statuses (
    code VARCHAR(40) PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS queue_statuses (
    code VARCHAR(24) PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS message_templates (
    id           SMALLSERIAL PRIMARY KEY,
    template_key VARCHAR(80) NOT NULL UNIQUE
);

CREATE TABLE IF NOT EXISTS event_types (
    code VARCHAR(64) PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS outcome_types (
    code VARCHAR(48) PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS action_types (
    code VARCHAR(48) PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS pending_actions (
    code VARCHAR(40) PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS operation_types (
    code VARCHAR(64) PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS escalation_reasons (
    code VARCHAR(128) PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS ai_classifications (
    code VARCHAR(64) PRIMARY KEY
);

-- =====================================================================
-- Core Operational Tables
-- =====================================================================

CREATE TABLE IF NOT EXISTS shipments (
    id                    BIGSERIAL PRIMARY KEY,
    awb                   VARCHAR(64) NOT NULL UNIQUE,
    brand_name            VARCHAR(128) NOT NULL REFERENCES brand_configs(brand_name),
    customer_name         VARCHAR(160),
    customer_phone_masked VARCHAR(32),
    preferred_language    VARCHAR(16) NOT NULL DEFAULT 'en' REFERENCES languages(code),
    payment_mode          VARCHAR(24) NOT NULL DEFAULT 'COD' REFERENCES payment_modes(code),
    cod_amount            NUMERIC(12, 2) NOT NULL DEFAULT 0.00 CHECK (cod_amount >= 0),
    attempt_no            INTEGER NOT NULL DEFAULT 1 CHECK (attempt_no >= 1),
    reason_code           VARCHAR(64) NOT NULL REFERENCES ndr_reasons(code),
    courier_remark        VARCHAR(255),
    pincode               VARCHAR(16),
    city                  VARCHAR(100) REFERENCES cities(name),
    status                VARCHAR(40) NOT NULL DEFAULT 'NDR_OPEN' REFERENCES shipment_statuses(code),
    last_ndr_event_id     VARCHAR(128),
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_shipments_brand_name ON shipments(brand_name);
CREATE INDEX IF NOT EXISTS idx_shipments_city ON shipments(city);
CREATE INDEX IF NOT EXISTS idx_shipments_reason_code ON shipments(reason_code);
CREATE INDEX IF NOT EXISTS idx_shipments_status ON shipments(status);
CREATE INDEX IF NOT EXISTS idx_shipments_language ON shipments(preferred_language);
CREATE INDEX IF NOT EXISTS idx_shipments_created_at ON shipments(created_at);
CREATE INDEX IF NOT EXISTS idx_shipments_updated_at ON shipments(updated_at DESC);

CREATE TABLE IF NOT EXISTS conversations (
    id                        BIGSERIAL PRIMARY KEY,
    shipment_id               BIGINT NOT NULL REFERENCES shipments(id),
    attempt_no                INTEGER NOT NULL DEFAULT 1 CHECK (attempt_no >= 1),
    status                    VARCHAR(40) NOT NULL DEFAULT 'CREATED' REFERENCES conversation_statuses(code),
    language                  VARCHAR(16) NOT NULL DEFAULT 'en' REFERENCES languages(code),
    human_takeover            BOOLEAN NOT NULL DEFAULT FALSE,
    sla_reminder_sent_at      TIMESTAMPTZ,
    last_customer_message_at  TIMESTAMPTZ,
    last_outbound_at          TIMESTAMPTZ,
    pending_action            VARCHAR(40) REFERENCES pending_actions(code),
    pending_action_payload    JSONB,
    last_ai_classification    VARCHAR(64) REFERENCES ai_classifications(code),
    last_ai_confidence        NUMERIC(5, 4),
    escalation_reason         VARCHAR(128) REFERENCES escalation_reasons(code),
    resolved_at               TIMESTAMPTZ,
    created_at                TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_conversations_shipment_id ON conversations(shipment_id);
CREATE INDEX IF NOT EXISTS idx_conversations_status ON conversations(status);
CREATE INDEX IF NOT EXISTS idx_conversations_shipment_created ON conversations(shipment_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_conversations_open_sla ON conversations(status, sla_reminder_sent_at, last_outbound_at) WHERE resolved_at IS NULL;

CREATE TABLE IF NOT EXISTS messages (
    id              BIGSERIAL PRIMARY KEY,
    conversation_id BIGINT NOT NULL REFERENCES conversations(id),
    direction       VARCHAR(16) NOT NULL CHECK (direction IN ('INBOUND', 'OUTBOUND')),
    sender_type     VARCHAR(24) NOT NULL CHECK (sender_type IN ('BOT', 'CUSTOMER', 'OPERATOR')),
    content_type    VARCHAR(24) NOT NULL DEFAULT 'TEXT' CHECK (content_type IN ('TEXT', 'IMAGE', 'BUTTON', 'TEMPLATE', 'INTERACTIVE', 'ADDRESS_FORM')),
    body_masked     TEXT NOT NULL,
    language        VARCHAR(16) NOT NULL DEFAULT 'en' REFERENCES languages(code),
    template_id     SMALLINT REFERENCES message_templates(id),
    model_name      VARCHAR(64) REFERENCES ai_models(model_name),
    ai_confidence   NUMERIC(5, 4),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_messages_conv_created ON messages(conversation_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_messages_outbound_conv ON messages(conversation_id) WHERE direction = 'OUTBOUND';
CREATE INDEX IF NOT EXISTS idx_messages_template_id ON messages(template_id);
CREATE INDEX IF NOT EXISTS idx_messages_model_name ON messages(model_name);

CREATE TABLE IF NOT EXISTS shipment_events (
    id              BIGSERIAL PRIMARY KEY,
    shipment_id     BIGINT NOT NULL REFERENCES shipments(id),
    conversation_id BIGINT REFERENCES conversations(id),
    event_type      VARCHAR(64) NOT NULL REFERENCES event_types(code),
    event_source    VARCHAR(32) NOT NULL CHECK (event_source IN ('WEBHOOK', 'SLA_SCHEDULER', 'OPERATOR', 'POLICY_GATE', 'TMS_CLIENT', 'CUSTOMER')),
    summary         TEXT NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_shipment_events_shipment_id ON shipment_events(shipment_id);
CREATE INDEX IF NOT EXISTS idx_shipment_events_conv ON shipment_events(conversation_id);

CREATE TABLE IF NOT EXISTS rescue_outcomes (
    id                  BIGSERIAL PRIMARY KEY,
    shipment_id         BIGINT NOT NULL REFERENCES shipments(id),
    conversation_id     BIGINT NOT NULL UNIQUE REFERENCES conversations(id),
    brand_name          VARCHAR(128) NOT NULL REFERENCES brand_configs(brand_name),
    reason_code         VARCHAR(64) NOT NULL REFERENCES ndr_reasons(code),
    language            VARCHAR(16) NOT NULL REFERENCES languages(code),
    outcome             VARCHAR(48) NOT NULL REFERENCES outcome_types(code),
    action_taken        VARCHAR(48) REFERENCES action_types(code),
    idempotency_key     VARCHAR(160),
    resolution_seconds  BIGINT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_rescue_outcomes_shipment_id ON rescue_outcomes(shipment_id);

CREATE TABLE IF NOT EXISTS idempotency_records (
    id                BIGSERIAL PRIMARY KEY,
    idempotency_key   VARCHAR(160) NOT NULL UNIQUE,
    operation_type    VARCHAR(64) NOT NULL REFERENCES operation_types(code),
    awb               VARCHAR(64) NOT NULL,
    request_hash      VARCHAR(128),
    response_status   INTEGER,
    response_body     TEXT,
    state             VARCHAR(24) NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING', 'COMPLETED', 'FAILED')),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS ai_usage_logs (
    id                    BIGSERIAL PRIMARY KEY,
    conversation_id       BIGINT REFERENCES conversations(id),
    awb                   VARCHAR(64),
    model_name            VARCHAR(64) NOT NULL REFERENCES ai_models(model_name),
    prompt_tokens         INTEGER NOT NULL DEFAULT 0 CHECK (prompt_tokens >= 0),
    cached_input_tokens   INTEGER NOT NULL DEFAULT 0 CHECK (cached_input_tokens >= 0),
    question_tokens       INTEGER NOT NULL DEFAULT 0 CHECK (question_tokens >= 0),
    output_tokens         INTEGER NOT NULL DEFAULT 0 CHECK (output_tokens >= 0),
    total_tokens          INTEGER NOT NULL DEFAULT 0 CHECK (total_tokens >= 0),
    cost_usd              NUMERIC(12, 8) NOT NULL DEFAULT 0.00000000 CHECK (cost_usd >= 0),
    fallback_mode         BOOLEAN NOT NULL DEFAULT FALSE,
    latency_ms            INTEGER NOT NULL DEFAULT 0 CHECK (latency_ms >= 0),
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ai_usage_logs_conv ON ai_usage_logs(conversation_id);
CREATE INDEX IF NOT EXISTS idx_ai_usage_logs_awb ON ai_usage_logs(awb);
CREATE INDEX IF NOT EXISTS idx_ai_usage_logs_model_name ON ai_usage_logs(model_name);

CREATE TABLE IF NOT EXISTS ndr_queue (
    id             BIGSERIAL PRIMARY KEY,
    dedup_key      VARCHAR(255) NOT NULL UNIQUE,
    source         VARCHAR(24) NOT NULL CHECK (source IN ('POLL', 'MANUAL_SYNC', 'WEBHOOK')),
    awb            VARCHAR(64) NOT NULL,
    attempt_no     INTEGER NOT NULL DEFAULT 1 CHECK (attempt_no >= 1),
    reason_code    VARCHAR(64) REFERENCES ndr_reasons(code),
    brand_name     VARCHAR(128),
    payload_json   JSONB NOT NULL,
    status         VARCHAR(24) NOT NULL DEFAULT 'QUEUED' REFERENCES queue_statuses(code),
    retry_count    INTEGER NOT NULL DEFAULT 0 CHECK (retry_count >= 0),
    last_error     TEXT,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    processed_at   TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_ndr_queue_status_created ON ndr_queue(status, created_at);
CREATE INDEX IF NOT EXISTS idx_ndr_queue_queued_fifo ON ndr_queue(created_at ASC, id ASC) WHERE status = 'QUEUED';
CREATE INDEX IF NOT EXISTS idx_ndr_queue_status_processed ON ndr_queue(status, processed_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_ndr_queue_reason_code ON ndr_queue(reason_code);

CREATE TABLE IF NOT EXISTS queue_control (
    id                   INTEGER PRIMARY KEY CHECK (id = 1),
    auto_dispatch_paused BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO queue_control (id, auto_dispatch_paused)
VALUES (1, FALSE)
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS ops_users (
    email       VARCHAR(160) PRIMARY KEY,
    password    VARCHAR(255) NOT NULL,
    role        VARCHAR(32) NOT NULL DEFAULT 'ADMIN' CHECK (role IN ('ADMIN', 'OPERATOR', 'VIEWER')),
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO ops_users (email, password, role, active)
VALUES ('admin@dellivery.demo', '$2a$10$3NlrfCDhweANYK8d7aZ3i.SY5jAGanUYBZ2VXqMdW8SdDMl5uPcnW', 'ADMIN', TRUE)
ON CONFLICT (email) DO NOTHING;

CREATE TABLE IF NOT EXISTS user_preferences (
    user_email             VARCHAR(160) PRIMARY KEY REFERENCES ops_users(email) ON DELETE CASCADE,
    country                VARCHAR(8) NOT NULL DEFAULT 'IN',
    currency               VARCHAR(8) NOT NULL DEFAULT 'INR',
    show_routing_inspector BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE OR REPLACE FUNCTION set_updated_at()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at = NOW();
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_shipments_updated_at ON shipments;
CREATE TRIGGER trg_shipments_updated_at BEFORE UPDATE ON shipments
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

DROP TRIGGER IF EXISTS trg_conversations_updated_at ON conversations;
CREATE TRIGGER trg_conversations_updated_at BEFORE UPDATE ON conversations
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

DROP TRIGGER IF EXISTS trg_ndr_queue_updated_at ON ndr_queue;
CREATE TRIGGER trg_ndr_queue_updated_at BEFORE UPDATE ON ndr_queue
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- Seed canonical languages
INSERT INTO languages (code, label) VALUES
    ('en', 'English'),
    ('hi', 'हिन्दी'),
    ('ta', 'தமிழ்')
ON CONFLICT (code) DO NOTHING;

-- Seed canonical NDR reasons
INSERT INTO ndr_reasons (code, label) VALUES
    ('CUSTOMER_NOT_REACHABLE', 'Customer Not Reachable'),
    ('COD_NOT_READY', 'COD Cash Not Ready'),
    ('CUSTOMER_REFUSED', 'Customer Refused'),
    ('FUTURE_DELIVERY_REQUESTED', 'Future Delivery Requested'),
    ('ADDRESS_ISSUE', 'Address Issue'),
    ('OTHERS_REASON', 'Others')
ON CONFLICT (code) DO NOTHING;

-- Seed canonical payment modes
INSERT INTO payment_modes (code) VALUES
    ('COD'),
    ('PREPAID')
ON CONFLICT (code) DO NOTHING;

-- Seed canonical shipment statuses
INSERT INTO shipment_statuses (code) VALUES
    ('NDR_OPEN'),
    ('ESCALATED'),
    ('OPTED_OUT'),
    ('RTO_INITIATED'),
    ('RTO_CONFIRMED'),
    ('RESCUED_REATTEMPT'),
    ('RESCUED_ADDRESS_UPDATE'),
    ('RESCUED_PREPAID_SWITCH'),
    ('ACTION_FAILED')
ON CONFLICT (code) DO NOTHING;

-- Seed canonical conversation statuses
INSERT INTO conversation_statuses (code) VALUES
    ('CREATED'),
    ('WAITING_FOR_CUSTOMER'),
    ('COLLECTING_DETAILS'),
    ('WAITING_FOR_CONFIRMATION'),
    ('ACTION_PENDING'),
    ('RESOLVED'),
    ('ESCALATED'),
    ('OPTED_OUT')
ON CONFLICT (code) DO NOTHING;

-- Seed canonical queue statuses
INSERT INTO queue_statuses (code) VALUES
    ('QUEUED'),
    ('PROCESSING'),
    ('SENT'),
    ('RETRY_WAIT'),
    ('FAILED')
ON CONFLICT (code) DO NOTHING;

-- Seed NDR enqueue operation type for idempotency_records deduplication
INSERT INTO operation_types (code) VALUES
    ('NDR_ENQUEUE')
ON CONFLICT (code) DO NOTHING;

-- Idempotently create pgmq queues (requires pgmq extension enabled first)
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pgmq.meta WHERE queue_name = 'ndr_events') THEN
        PERFORM pgmq.create('ndr_events');
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pgmq.meta WHERE queue_name = 'ndr_events_dlq') THEN
        PERFORM pgmq.create('ndr_events_dlq');
    END IF;
END;
$$;
