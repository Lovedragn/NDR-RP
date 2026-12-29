-- Dellivery NDR Rescue — Supabase Schema Verification Query
-- Run in Supabase SQL Editor AFTER running backend/src/main/resources/schema.sql.
-- Expected: 28 tables present (17 lookup + 11 operational), queue_control row id=1,
-- languages = 3 rows, ndr_reasons = 6 rows, ops_users >= 1 row.
-- brand_configs starts empty (0 rows) and fills dynamically on NDR ingestion.

SELECT table_name
FROM information_schema.tables
WHERE table_schema = 'public'
  AND table_name IN (
      'brand_configs',
      'ndr_reasons',
      'languages',
      'cities',
      'ai_models',
      'payment_modes',
      'shipment_statuses',
      'conversation_statuses',
      'queue_statuses',
      'message_templates',
      'event_types',
      'outcome_types',
      'action_types',
      'pending_actions',
      'operation_types',
      'escalation_reasons',
      'ai_classifications',
      'shipments',
      'conversations',
      'messages',
      'shipment_events',
      'rescue_outcomes',
      'idempotency_records',
      'ai_usage_logs',
      'ndr_queue',
      'queue_control',
      'user_preferences',
      'ops_users'
  )
ORDER BY table_name;

SELECT
    (SELECT COUNT(*) FROM brand_configs) AS brand_configs_count,
    (SELECT COUNT(*) FROM languages) AS languages_count,
    (SELECT COUNT(*) FROM ndr_reasons) AS ndr_reasons_count,
    (SELECT COUNT(*) FROM queue_control WHERE id = 1) AS queue_control_row,
    (SELECT COUNT(*) FROM ops_users) AS ops_users_count,
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema = 'public'
        AND table_name = 'user_preferences'
        AND column_name IN ('user_email','country','currency','show_routing_inspector','updated_at')) AS user_preferences_cols;
