# Schema Normalization, CHECK Constraints Over Native ENUMs, JSONB, and Bcrypt Credentials

After normalizing the canonical `schema.sql` for PostgreSQL and Supabase, we kept closed-set columns as `VARCHAR` + `CHECK` constraints rather than native PostgreSQL `ENUM` types, extracted bounded lookup tables (`ndr_reasons`, `cities`, `ai_models`, `message_templates`), moved structured payloads to `JSONB`, and enforced bcrypt-only verification on `ops_users`.

## Decisions
- **Lookup tables for extensible or joined reference data:** `ndr_reasons`, `cities`, `ai_models`, and `message_templates` normalize repeated strings while keeping REST payloads compatible by enriching display fields (`modelName`, `templateKey`) at the service/controller boundary without lazy JPA entity graphs (`open-in-view=false`).
- **`VARCHAR` + `CHECK` instead of native PostgreSQL `ENUM`:** Hibernate `ddl-auto=validate` (prod) and H2 PostgreSQL-mode `create-drop` (tests) interoperate cleanly with `VARCHAR` + `CHECK` constraints, whereas native PostgreSQL `ENUM` types require provider-specific DDL and Hibernate type overrides that break H2 compatibility and complicate value additions.
- **`JSONB` payloads with Hibernate JSON mapping:** Structured payloads (`ndr_queue.payload_json`, `conversations.pending_action_payload`) use `JSONB` on PostgreSQL while remaining readable/writable in H2 PostgreSQL-mode integration tests.
- **Database-level integrity and timestamps:** `rescue_outcomes` enforces `UNIQUE (conversation_id)` so one conversation produces at most one outcome row; `user_preferences.user_email` references `ops_users(email) ON DELETE CASCADE`; `set_updated_at()` triggers keep `updated_at` current on `shipments`, `conversations`, and `ndr_queue`.
- **Portable bcrypt seed:** `ops_users` accepts only bcrypt hashes (`$2a$`/`$2b$`/`$2y$`). The canonical `schema.sql` seeds the demo admin with a precomputed bcrypt hash literal (`cost = 10`) instead of Supabase's `extensions.crypt(...)` so local plain PostgreSQL and Supabase initialize identically.

## Invariants Preserved
- `human_takeover`, `pending_action`, `pending_action_payload`, and `customer_phone_masked` remain intact; raw customer phone numbers are never persisted or searched.
- No Flyway migrations are introduced (see ADR 0002); `schema.sql`, live Supabase, JPA entities, and H2 test DDL stay in lockstep.
