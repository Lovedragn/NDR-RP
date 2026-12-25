# Dellivery NDR Rescue — Discovery Summary

## Problem
Indian D2C Brands shipping Cash-on-Delivery (COD) parcels face ~18% first-attempt NDR failures and roughly ₹150–₹200 RTO cost per returned parcel. Manual follow-ups are slow, while naive LLM bots risk unsafe TMS writes, spam after opt-out, PII leakage, and unmeasured AI spend.

## Key Constraints & Decisions
1. **Always operate on existing AWB** via Dellivery TMS (`reattempt`, `address`, `payment-mode`, `rto`, `opt-out`) — never create duplicate orders for normal reattempts.
2. **Webhook-only in production** (`app.tms.polling.enabled=false`) to protect the 30 req/min TMS rate limit.
3. **Text-only customer chat** — non-text uploads immediately reply `"Please reply in text"` with 0 AI tokens spent.
4. **Explicit `STOP` vs Refusal** — `STOP` triggers zero-AI permanent `/opt-out` (even during Human Takeover); natural-language refusal (*"please cancel my order"*) asks explicit confirmation before `/rto`.
5. **PII Firewall** — phone numbers, emails, and raw street addresses are stripped before AI calls and DB logs.
6. **Exact Token Cost Ledger** — real per-call USD cost (`numeric(12, 8)`) calculated from configurable rates with zero mock/flat prices.
