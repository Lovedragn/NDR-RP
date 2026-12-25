# Exact Token-Based AI Cost Ledger in USD

Instead of flat mock per-call or per-rescue cost constants, every Gemini call records raw token counts and exact USD cost (`numeric(12, 8)`) in `ai_usage_logs` using rates configurable in `application.properties`.

## Consequences
- `gemini-3.5-flash-lite` bills non-cached prompt tokens, cached prompt tokens, and output + thinking tokens separately.
- `gemini-decision-2` bills `shared_input_tokens + sum(question_tokens)` at the configured input rate with zero output tokens.
- INR figures shown in the Ops Console are derived dynamically from `app.pricing.usd-to-inr`.
