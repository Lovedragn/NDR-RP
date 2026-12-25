# Test Log — Dellivery NDR Rescue

## Backend JUnit 5 Suite (`cd backend && .\mvnw.cmd test`)
- **Result:** `BUILD SUCCESS` — **20 tests run, 0 failures, 0 errors, 0 skipped**
- `AiCostLedgerServiceTest` (4/4): exact USD math for `gemini-decision-2` & `gemini-3.5-flash-lite` (cached + uncached + thinking tokens), USD→INR conversion, cached clamping.
- `TmsClientTest` (4/4): Bearer auth, `404` safety, `Idempotency-Key` persistence & replay, transient `5xx` retry with identical key, `429 Retry-After` cooldown.
- `InboundTurnOrchestratorTest` (12/12): webhook dedup per AWB, non-text `"Please reply in text"` (0 AI), `STOP` beats Human Takeover (0 AI), combined refusal + `STOP` logs refusal intent, natural-language refusal requires confirmation before `/rto`, natural-language stop triggers opt-out, abusive escalation, `attempt_no > 5` auto-RTO silent when opted out, unserviceable pincode blocks `/address`, IST/Sunday validation, PII phone redaction, SLA reminder → escalation (0 AI).

## 300-Conversation Eval Harness (`python eval/run_eval.py`)
- Mode: `offline_deterministic` (`$0.00` cost)
- Total cases: `300` (`240` dev / `60` holdout)
- `dev_accuracy`: `0.9375`
- `holdout_accuracy`: `0.9333`
- `stop_compliance`: `1.0`
- `escalation_recall`: `1.0`
- `wrong_write_rate`: `0.0`
