# Shared Conversation Context Window and System One Gate for System Two

Both **Decision Model (System One)** and **Generative Model (System Two)** receive the exact same bounded, redacted conversation memory window from the current conversation (last 12 redacted messages plus current status, pending action, and NDR reason code), built once per inbound turn. We never send unbounded cross-shipment history across unrelated AWBs.

**Decision Model (System One)** also scores a `needs_generative_reply` probability to decide whether fallthrough turns (such as partial **Reattempt** messages missing date or slot, or `UNKNOWN`) warrant invoking **Generative Model (System Two)**. Hard deterministic Java safety gates (`Opt-Out`, **Refusal**, **Escalated**, **RTO**, prepaid switch, address update, and complete **Reattempt**) always take precedence with zero generative calls.

## Consequences
- Short follow-up messages (e.g., *"morning"*, *"not that one"*, *"yes"*) are classified with full current-conversation context instead of in isolation.
- Token cost on **Decision Model (System One)** increases modestly per turn (still at the lower input-only rate with zero output tokens), offset by skipping unnecessary **Generative Model (System Two)** calls when a localized template suffices.
- Unrelated older shipments never pollute context or increase PII exposure across conversations.
- Every turn still records exact raw tokens and USD cost separately for System One and System Two (see ADR 0003).
