# Test Log — Dellivery NDR Rescue

## Backend JUnit 5 Suite (`backend\mvnw.cmd -f backend\pom.xml test`)
- **Result:** `BUILD SUCCESS` — **172 tests run, 0 failures, 0 errors, 0 skipped**
- `OpsAnalyticsServiceTest` (1/1): real H2 `MODE=PostgreSQL` SQL execution verifying native aggregate KPIs (`COUNT`, `COUNT(DISTINCT awb)`, `SUM`, `GROUP BY`) and exact USD/INR cost math by model & brand.
- `OpsShipmentServiceTest` (3/3): address PII redaction, manual reply PII masking + Redis append + opt-out block, Human Takeover persistence.
- `NdrQueueIntegrationTest`: webhook `202` dedup fallback chain, pause/drain snapshot (projected columns + `GROUP BY`), concurrent worker safety, retries → `FAILED`, manual sync batch dedup & 50-row cap.
- `AiCostLedgerServiceTest` (4/4): exact USD math for `gemini-decision-2` & `gemini-3.5-flash-lite` (cached + uncached + thinking tokens), USD→INR conversion, cached clamping.
- `GeminiDecisionServiceTest` (1/1): `x-goog-api-key` header and per-question token sum from `answers[*]`.
- `HealthControllerTest` (3/3): `/v1/health` PostgreSQL `SELECT 1` + Redis ping/disabled/down checks.
- `OpsControllerTest` (2/2): address PII redaction on shipment detail view + exact USD/INR KPI aggregation (`byModel`, `rtoByBrand`, `contacted`, `averageResolutionSeconds`) from seeded `ai_usage_logs` and `rescue_outcomes`.
- `TemplateCatalogServiceTest` (3/3): all 8 starter variants across `en`, `hi`, `hinglish`, `ta` with localized STOP footer and distinct Hinglish wording.
- `TmsClientTest` (5/5): Bearer auth, `404` safety, `Idempotency-Key` persistence & replay, transient `5xx` retry with identical key, `429 Retry-After` fail-fast cooldown.
- `InboundTurnOrchestratorTest` (15/15): webhook dedup per AWB, non-text `"Please reply in text"` (0 AI), `STOP` beats Human Takeover (0 AI), combined refusal + `STOP` logs refusal intent, natural-language refusal requires confirmation before `/rto`, natural-language stop disambiguates at `0.80` and opts out at `>= 0.85`, abusive escalation, `attempt_no > 5` auto-RTO silent when opted out, unserviceable pincode blocks `/address`, IST/Sunday validation, natural-language IST dates, honest TMS failure handling, PII phone redaction, SLA reminder → escalation (0 AI).

## Frontend Build (`npm --prefix frontend run build`)
- **Result:** `EXIT 0` — Next.js `15.5.31` compiled cleanly with zero type/lint errors (4/4 static pages).

## 300-Conversation Eval Harness (`python eval/run_eval.py`)
- Mode: `offline_deterministic` (`$0.00` cost); `--live` mode implemented (queries `GET /v1/ops/analytics` with `--base-url` / `--admin-token`)
- Total cases: `300` (`240` dev / `60` holdout)
- `dev_accuracy`: `0.9375`
- `holdout_accuracy`: `0.9333`
- `stop_compliance`: `1.0`
- `escalation_recall`: `1.0`
- `wrong_write_rate`: `0.0`
- Per-language breakdown (`75` cases each): `en` `0.9067`, `hi` `0.92`, `hinglish` `1.0`, `ta` `0.92` (`stop_compliance` `1.0`, `escalation_recall` `1.0`, `wrong_write_rate` `0.0` across all 4)
