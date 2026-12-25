# Webhook-Only Production and Manual Schema SQL (No Flyway)

Production on Render runs strictly webhook-only (`app.tms.polling.enabled=false`) while sandbox demos run from the Admin Panel, avoiding background polling pressure against the 30 req/min TMS limit in prod. Database changes live in one canonical `schema.sql` without Flyway migrations, validated by Hibernate (`ddl-auto=validate`) in prod so both local Postgres and Supabase Postgres share a single transparent schema.
