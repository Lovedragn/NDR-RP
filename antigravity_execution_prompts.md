# Antigravity Step-by-Step Prompts — Dellivery NDR Rescue

> **Before Running:** Ensure your local `.env.example` and .env contains `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `REDIS_URL`, `TMS_BASE_URL`, `TMS_API_KEY`, `GEMINI_API_KEY`, `GEMINI_DECISION_MODEL=gemini-decision-2`, and `GEMINI_GENERATIVE_MODEL=gemini-3.5-flash-lite`. Keep  `.env`gitignored.

## Prompt 1 — Onboard Context, Pull Repo & Verify Skills

```
Read project-context.md in full before taking any action.
1. Pull the latest code from https://github.com/Lovedragn/NDR-RP.git and create a clean working branch.
2. Verify and initialize these skills/tools: notebooklm-py, obra/superpowers, mattpocock/skills (grill-me only), pbakaus/impeccable, Graphify-Labs/graphify, and JuliusBrussee/caveman.
3. Use notebooklm-py to read the NotebookLM notebook titled "NDR TMS PIPELINE" and reconcile any additional details into docs/context-summary.md.
4. Confirm .env is gitignored, create/update .env.example with placeholder keys only, and run a safe smoke test against TMS endpoints (GET /v1/ndr, GET /v1/pincodes/{pincode}) respecting 30 req/min, 429 Retry-After, and 5xx retry.

```

## Prompt 2 — Grill Edge Cases & Generate GitHub Issues (Tickets)

```
Using mattpocock/skills (grill-me) and obra/superpowers, review project-context.md, stress-test all edge cases, and generate structured GitHub Issues in https://github.com/Lovedragn/NDR-RP.git grouped by:
- Backend & TMS Integration
- Safety, Policy & Memory (Supabase Postgres + Redis Free Tier)
- Dual AI Layer (Gemini Decision 2 + Gemini 3.5 Flash-Lite)
- Frontend (Customer Simulator + Ops Console)
- Evaluation (300-conversation pack: 240 dev / 60 holdout) & Deployment

Ensure every ticket includes concrete acceptance criteria covering:
- Explicit STOP -> immediate Java /opt-out + permanent block; natural-language refusal -> Decision 2 REFUSE_DELIVERY -> confirmation -> /rto.
- attempt_no > 5 -> deterministic Java auto-RTO (Idempotency-Key: AUTO-RTO-MAX-ATTEMPTS-{awb}), 0 AI calls.
- preferred_language normalization (en/hi/ta, null -> en) + Hinglish support.
- IST date validation (today..+3d, no Sunday), pincode serviceability check BEFORE address writes, explicit confirmation before writes, and zero raw PII sent to AI.
- No "Talk to human" button in customer chat; escalate only on explicit person/call request or safety/escalation threshold.

Label tickets by priority and order them into a 2-day execution sprint.

```

## Prompt 3 — Build Backend, Memory, Safety Gates & Dual AI

```
Using obra/superpowers (plan + TDD) and the GitHub Issues in NDR-RP, implement the Java 21 + Spring Boot modular monolith backend:
1. Supabase PostgreSQL + Flyway migrations for: shipments, conversations, messages (PII-masked), shipment_events, rescue_outcomes, idempotency_records (unique idempotency_key), brand_configs.
2. Redis Free Tier integration (ephemeral cache with short TTLs and automatic Postgres fallback) for recent redacted turns, per-AWB dedup locks, 30 req/min rate limiting, and 429 Retry-After cooldowns.
3. Resilient TMS Client (RestClient + Resilience4j) covering all endpoints in project-context.md, webhook ingestion + guarded poller, and Idempotency-Key reuse on retries.
4. Deterministic Java Safety & Policy Layer: STOP fast-path, attempt_no > 5 auto-RTO, PiiProtectionService, 8 starter/closing templates by reason_code x courier_remark, language resolver, IST/Sunday validator, pincode gate, confirmation gate, and 1-reminder -> ESCALATED scheduler.
5. Dual AI Services: GeminiDecisionService (gemini-decision-2) and GeminiConversationService (gemini-3.5-flash-lite) operating strictly on scrubbed context.
6. Write JUnit 5 + Mockito tests for every gate and TMS failure mode, then commit and push to a feature branch on NDR-RP.

```

## Prompt 4 — Build Next.js UI, Evaluation Harness & Final Docs

```
Using pbakaus/impeccable for UI/UX polish and Graphify-Labs/graphify for codebase mapping, build the Next.js frontend and finalize submission deliverables in NDR-RP:
1. Customer WhatsApp-Style Chat Simulator:
   - Language-matched starter/replies and explicit confirmation prompts.
   - Address Change UI (line1, landmark, city, pincode + optional file/photo upload) that checks pincode serviceability first and shows a polite message if unserviceable.
   - Do NOT include a "Talk to human" button; trigger ESCALATED only when the customer asks for a person/call or hits safety thresholds.
2. Ops Console:
   - Dashboard KPIs, filterable Shipments table, Conversation View (AI badge, state, timeline, Human Takeover pause/manual-reply toggle), and Analytics page.
3. Run the 300-conversation evaluation harness (240 dev / 60 holdout across en, hi, hinglish, ta), generate the architecture map with graphify, and update README.md, AI usage log, and test log.
4. Verify no secrets are staged and push cleanly to NDR-RP.

```