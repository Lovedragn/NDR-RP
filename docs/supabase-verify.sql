-- Dellivery NDR Rescue — Supabase Schema Verification Query
-- Run in Supabase SQL Editor AFTER running backend/src/main/resources/schema.sql.
-- Expected: 12 tables present, queue_control row id=1, brand_configs >= 11 rows, ops_users >= 1 row.

SELECT table_name
FROM information_schema.tables
WHERE table_schema = 'public'
  AND table_name IN (
      'brand_configs',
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
    (SELECT COUNT(*) FROM queue_control WHERE id = 1) AS queue_control_row,
    (SELECT COUNT(*) FROM ops_users) AS ops_users_count,
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema = 'public'
        AND table_name = 'user_preferences'
        AND column_name IN ('user_email','country','currency','show_routing_inspector','updated_at')) AS user_preferences_cols;
