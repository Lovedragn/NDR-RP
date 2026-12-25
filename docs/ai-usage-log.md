# AI Usage Log — Dellivery NDR Rescue

| Model | Tier | Purpose | Billing Formula (configurable in `application.properties`) | Default Rate (USD / 1M) |
|---|---|---|---|---|
| `gemini-decision-2` | System One | Intent, opt-out, refusal, abuse, escalation, confirmation classification | `(shared_input_tokens + question_tokens) * r_dec / 1_000_000` | `$0.10` input (`0` output) |
| `gemini-3.5-flash-lite` | System Two | Multilingual replies (`en`, `hi`, `hinglish`, `ta`) when templates do not suffice | `((prompt - cached) * r_in + cached * r_cached + (output + thinking) * r_out) / 1_000_000` | `$0.30` input, `$0.03` cached, `$2.50` output+thinking |

All live calls persist raw token counts and exact USD cost (`numeric(12, 8)`) in `ai_usage_logs`. Offline fallback mode records `fallback_mode=true` and `cost_usd=0.00000000`.
