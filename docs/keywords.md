# Project Keywords Reference

Quick reference table of statuses, enums, intents, routes, events, templates, and tokens used across **Dellivery NDR Rescue**.

---

## 1. Conversation Statuses (`ConversationStatus`)

Stored in `conversations.status`. Source: [ConversationStatus.java](../backend/src/main/java/com/dellivery/ndr/domain/ConversationStatus.java).

| Keyword | Short Explanation |
|---|---|
| `CREATED` | Conversation just opened for an NDR attempt, before first outbound message. |
| `WAITING_FOR_CUSTOMER` | Starter message sent; waiting for customer to reply. |
| `COLLECTING_DETAILS` | Bot is gathering missing info (date/slot, address form, or clarifying intent). |
| `WAITING_FOR_CONFIRMATION` | Bot asked customer to confirm a `PendingAction` (reply `YES`/`NO`) before calling TMS. |
| `ACTION_PENDING` | Customer confirmed; backend is currently executing the TMS write call. |
| `RESOLVED` | Conversation ended cleanly (rescued action, confirmed RTO, or auto-RTO). |
| `ESCALATED` | Handed off to human ops (angry/abusive, asked for human, TMS failure, or SLA timeout). |
| `OPTED_OUT` | Customer permanently opted out; all future outbound messages blocked. |

---

## 2. Shipment Statuses (`shipments.status`)

| Keyword | Short Explanation |
|---|---|
| `NDR_OPEN` | Default status when an NDR event is ingested and awaiting rescue. |
| `RESCUED_REATTEMPT` | Shipment rescued via scheduled reattempt. |
| `RESCUED_ADDRESS_UPDATE` | Shipment rescued via serviceable address update. |
| `RESCUED_PREPAID_SWITCH` | Shipment rescued via COD → prepaid payment switch. |
| `RTO_INITIATED` | Auto-RTO triggered after exceeding max delivery attempts (`attempt_no > 5`). |
| `RTO_CONFIRMED` | Customer confirmed refusal / not-ordered RTO. |
| `OPTED_OUT` | Shipment permanently opted out of outbound messaging. |
| `ESCALATED` | Escalated to human support (AI gate or SLA timeout). |
| `ACTION_FAILED` | Confirmed TMS write call failed; flagged for operator follow-up. |

---

## 3. Rescue Outcomes (`rescue_outcomes.outcome`)

| Keyword | Short Explanation |
|---|---|
| `RESCUED_REATTEMPT` | Saved by rescheduling a delivery attempt on same AWB. |
| `RESCUED_ADDRESS_UPDATE` | Saved by updating delivery address to a serviceable pincode. |
| `RESCUED_PREPAID_SWITCH` | Saved by switching payment mode from COD to prepaid. |
| `RTO_CONFIRMED` | Return to Origin confirmed by customer. |
| `RTO_AUTO_MAX_ATTEMPTS` | Deterministic auto-RTO because `attempt_no > maxAttempts` (0 AI calls). |
| `OPTED_OUT` | Closed because customer opted out. |

---

## 4. Pending Actions (`PendingAction`)

Stored in `conversations.pending_action`. Source: [PendingAction.java](../backend/src/main/java/com/dellivery/ndr/domain/PendingAction.java).

| Keyword | Short Explanation |
|---|---|
| `REATTEMPT` | Awaiting `YES` to call TMS reattempt with date & slot. |
| `ADDRESS_UPDATE` | Awaiting `YES` to call TMS address update (after pincode check passed). |
| `PREPAID_SWITCH` | Awaiting `YES` to switch shipment from COD to prepaid. |
| `RTO` | Awaiting `YES` to trigger Return to Origin (refusal or not-ordered). |
| `OPT_OUT_DISAMBIGUATION` | AI saw uncertain opt-out; asking customer to confirm `STOP`. |
| `NOT_ORDERED_CHECK` | Enum value for "not ordered" confirmation flow (currently routes through `RTO`). |

---

## 5. AI Intents (`DecisionModels.Intent` — System One)

Classified by `gemini-decision-2` (or deterministic fallback). Source: [DecisionModels.java](../backend/src/main/java/com/dellivery/ndr/ai/DecisionModels.java).

| Keyword | Short Explanation |
|---|---|
| `OPT_OUT_REQUEST` | Natural-language ask to stop messages (e.g., *"stop texting"*). |
| `REFUSE_DELIVERY` | Customer wants to cancel/refuse shipment or return it (distinct from opt-out). |
| `ABUSIVE_OR_ANGRY` | Angry, abusive, or legal/police threat → calm close + escalate. |
| `REQUEST_HUMAN` | Customer asks for a human agent, manager, or phone call. |
| `NOT_ORDERED` | Customer says they never placed this order / fake order. |
| `CONFIRM_YES` | Customer confirms pending action (`yes`, `ok`, `haan`, `ஆம்`, `हाँ`). |
| `CONFIRM_NO` | Customer declines pending confirmation (`no`, `nahi`, `wait`). |
| `PREPAID_SWITCH` | Customer wants to pay online / UPI / card instead of COD. |
| `ADDRESS_UPDATE` | Customer wants to change address, landmark, or pincode. |
| `REATTEMPT` | Customer wants to reschedule delivery date or time slot. |
| `UNKNOWN` | Message unclear or does not match any defined intent. |

---

## 6. Turn Routing Keys (`TurnResponse.route`)

Returned by `InboundTurnOrchestrator.handleCustomerTurn`. Source: [InboundTurnOrchestrator.java](../backend/src/main/java/com/dellivery/ndr/service/InboundTurnOrchestrator.java).

| Keyword | Short Explanation |
|---|---|
| `OPTED_OUT_BLOCKED` | Already opted out; inbound ignored, 0 outbound, 0 AI. |
| `NON_TEXT_GATE` | Non-text attachment blocked; replied `"Please reply in text"` (0 AI). |
| `HUMAN_TAKEOVER_PAUSED` | Human operator owns chat; bot stayed silent (STOP still bypasses this). |
| `AUTO_RTO_MAX_ATTEMPTS` | Exceeded max attempts; deterministic auto-RTO (0 AI). |
| `OPTED_OUT` | Opt-out executed (explicit `STOP` or high-confidence AI opt-out). |
| `OPT_OUT_DISAMBIGUATION` | Uncertain opt-out; asking customer to confirm `STOP`. |
| `ABUSIVE_OR_ANGRY` | Escalated due to anger/abuse/threats. |
| `CUSTOMER_REQUESTED_HUMAN` | Escalated because customer asked for a person/call. |
| `ACTION_CANCELLED` | Customer replied `NO` to confirmation; pending action cleared. |
| `CONFIRM_RTO` | Asking confirmation before calling `/rto`. |
| `NOT_ORDERED_CHECK` | Polite family check + confirmation prompt before `/rto`. |
| `CONFIRM_PREPAID` | Asking confirmation before calling `/payment-mode`. |
| `ADDRESS_UPDATE_DETAILS` | Guiding customer to structured address form (so pincode is checked first). |
| `CONFIRM_ADDRESS` | Pincode serviceable; asking confirmation before `/address`. |
| `INVALID_PINCODE` | Pincode failed 6-digit format validation. |
| `PINCODE_UNSERVICEABLE` | Pincode unserviceable; blocked `/address` write. |
| `INVALID_DATE_OR_SLOT` | Date out of IST `today..+3d`, Sunday, or bad slot. |
| `CONFIRM_REATTEMPT` | Asking confirmation before calling `/reattempt`. |
| `RESCUED_REATTEMPT` | Reattempt succeeded on TMS. |
| `RESCUED_ADDRESS_UPDATE` | Address update succeeded on TMS. |
| `RESCUED_PREPAID_SWITCH` | Prepaid switch succeeded on TMS. |
| `RTO_CONFIRMED` | RTO succeeded on TMS. |
| `ACTION_FAILED` | TMS action call failed; escalated. |
| `ACTION_ERROR` | Unexpected pending-action error. |

---

## 7. Escalation Reasons (`conversations.escalation_reason`)

| Keyword | Short Explanation |
|---|---|
| `ABUSIVE_OR_ANGRY` | Customer message was angry, abusive, or threatening. |
| `CUSTOMER_REQUESTED_HUMAN` | Customer explicitly requested a human agent or call. |
| `SLA_NO_RESPONSE_TIMEOUT` | Customer did not reply after single SLA reminder + escalation wait. |

---

## 8. NDR Reason Codes (`shipments.reason_code`)

Strict 6-value canonical set (mapped with `courier_remark` in [TemplateCatalogService.java](../backend/src/main/java/com/dellivery/ndr/safety/TemplateCatalogService.java)). Any incoming reason code outside the 5 known codes is stored as `OTHERS_REASON` (with the original raw string kept in the `NDR_CREATED` event summary).

| Keyword | Known `courier_remark` Variant(s) | Starter Template Key | Short Explanation |
|---|---|---|---|
| `CUSTOMER_NOT_REACHABLE` | `Phone switched off, no answer at door` | `TPL_CUSTOMER_UNAVAILABLE` | Customer unreachable or did not answer call/door. |
| `COD_NOT_READY` | `Customer did not have cash` | `TPL_COD_CASH_REATTEMPT` | Customer lacked cash; starter offers both reschedule day and COD → prepaid/UPI switch. |
| `CUSTOMER_REFUSED` | `Refused at door` | `TPL_REFUSAL_CONFIRM` | Customer refused parcel at the door. |
| `CUSTOMER_REFUSED` | `Customer says not ordered` | `TPL_NOT_ORDERED_CHECK` | Customer claimed they did not place the order (split by `courier_remark`). |
| `FUTURE_DELIVERY_REQUESTED` | `Customer asked to come later` | `TPL_FUTURE_DELIVERY` | Customer asked courier to deliver on a later date. |
| `ADDRESS_ISSUE` | `Address incomplete, house number missing` | `TPL_ADDRESS_INCOMPLETE` | Address missing house/flat/street details. |
| `ADDRESS_ISSUE` | `Could not locate, landmark needed` | `TPL_ADDRESS_LANDMARK` | Courier could not locate address; needs landmark. |
| `ADDRESS_ISSUE` | `Pincode mismatch` | `TPL_ADDRESS_PINCODE` | Pincode did not match delivery address. |
| `OTHERS_REASON` | *(any other / unknown / missing code)* | `TPL_OTHER_REASON` | Catch-all for any incoming `reason_code` not in the 5 known codes; neutral starter. |

---

## 9. Message Fields (`messages`)

| Column | Keyword | Short Explanation |
|---|---|---|
| `direction` | `INBOUND` | Message sent from customer to system. |
| `direction` | `OUTBOUND` | Message sent from bot or operator to customer. |
| `sender_type` | `CUSTOMER` | End customer. |
| `sender_type` | `BOT` | Automated template or Gemini reply. |
| `sender_type` | `OPERATOR` | Human ops agent replying manually during takeover. |
| `content_type` | `TEXT` | Normal text message. |
| `content_type` | `ADDRESS_FORM` | Structured address form payload (line1, landmark, city, pincode). |
| `ai_intent` | `EXPLICIT_OPT_OUT` | Set on inbound message when deterministic `STOP` matched. |

---

## 10. Event Types & Sources (`shipment_events`)

| Event Type | Short Explanation |
|---|---|
| `NDR_CREATED` | New NDR webhook/event ingested for an AWB. |
| `MESSAGE_BLOCKED_OPT_OUT` | Inbound ignored because shipment already opted out. |
| `OUTREACH_BLOCKED_OPT_OUT` | Starter message blocked because shipment already opted out. |
| `NON_TEXT_BLOCKED` | Non-text attachment rejected with 0 AI calls. |
| `REFUSAL_INTENT_LOGGED` | Customer combined refusal + `STOP`; opt-out enforced first, refusal logged. |
| `OPTED_OUT` | Permanent opt-out recorded and sent to TMS `/opt-out`. |
| `AUTO_RTO_MAX_ATTEMPTS` | Auto-RTO fired after exceeding max delivery attempts. |
| `HUMAN_TAKEOVER_ON` | Operator paused automated bot replies. |
| `HUMAN_TAKEOVER_OFF` | Operator resumed automated bot replies. |
| `HUMAN_TAKEOVER_INBOUND` | Customer replied while human takeover was active. |
| `CONVERSATION_ESCALATED` | Conversation escalated calmly by AI safety gate. |
| `PINCODE_UNSERVICEABLE` | Blocked TMS `/address` write for unserviceable pincode. |
| `TMS_ACTION_<ACTION>` | Audit log of executed TMS action (e.g. `TMS_ACTION_REATTEMPT`). |
| `SLA_REMINDER_SENT` | Single deterministic SLA follow-up sent. |
| `SLA_TIMEOUT_ESCALATED` | Escalated after second SLA wait with no reply. |

| Event Source | Short Explanation |
|---|---|
| `WEBHOOK` | Triggered by inbound NDR event/webhook ingestion. |
| `POLICY_GATE` | Deterministic Java safety/policy rule (0 AI). |
| `AI_GATE` | System One classifier safety decision. |
| `TMS_CLIENT` | Outbound call to Dellivery TMS API. |
| `SLA_SCHEDULER` | Deterministic SLA timer job. |
| `OPERATOR` | Manual action from Ops Console. |
| `CUSTOMER` | Logged directly from customer turn. |

---

## 11. Queue Statuses (`ndr_queue.status`)

Source: [NdrQueueService.java](../backend/src/main/java/com/dellivery/ndr/service/NdrQueueService.java).

| Keyword | Short Explanation |
|---|---|
| `QUEUED` | Waiting in DB queue for a worker thread to pick up. |
| `PROCESSING` | Claimed by worker (`FOR UPDATE SKIP LOCKED`) and running. |
| `SENT` | Successfully ingested and starter message dispatched. |
| `FAILED` | Exhausted `maxRetries`; kept for inspection. |

---

## 12. AI Model Tiers & Purposes (`ai_usage_logs`)

Source: [AiCostLedgerService.java](../backend/src/main/java/com/dellivery/ndr/ai/AiCostLedgerService.java).

| Keyword | Short Explanation |
|---|---|
| `SYSTEM_ONE` | Classifier tier (`gemini-decision-2`), 0 output tokens. |
| `SYSTEM_TWO` | Generative reply tier (`gemini-3.5-flash-lite`). |
| `CLASSIFY_TURN` | Live System One classification call. |
| `CLASSIFY_TURN_FALLBACK` | Deterministic fallback when API key missing or call failed. |
| `GENERATE_REPLY` | Live System Two reply generation call. |
| `GENERATE_REPLY_FALLBACK` | Deterministic fallback reply (\$0.00). |
| `GENERATE_REPLY_TRUNCATED_FALLBACK` | Live reply incomplete (`finishReason != STOP`); fell back deterministically. |

---

## 13. Template Keys (`TemplateCatalogService`)

| Keyword | Short Explanation |
|---|---|
| `TPL_ADDRESS_LANDMARK` | Starter asking for nearby landmark. |
| `TPL_ADDRESS_PINCODE` | Starter asking for correct 6-digit pincode. |
| `TPL_ADDRESS_INCOMPLETE` | Starter asking for house/flat/street details. |
| `TPL_COD_PREPAID_SWITCH` | Starter offering UPI/online prepaid switch. |
| `TPL_COD_CASH_REATTEMPT` | Starter for `COD_NOT_READY` offering both reschedule day and COD → prepaid/UPI switch. |
| `TPL_DOOR_LOCKED` | Starter for door-locked attempt. |
| `TPL_FUTURE_DELIVERY` | Starter confirming future delivery request date. |
| `TPL_NOT_ORDERED_CHECK` | Starter asking if customer wants redelivery on "not ordered". |
| `TPL_REFUSAL_CONFIRM` | Starter asking whether to try again after refusal. |
| `TPL_CUSTOMER_UNAVAILABLE` | Starter for `CUSTOMER_NOT_REACHABLE` asking date and slot. |
| `TPL_OTHER_REASON` | Neutral starter for `OTHERS_REASON` asking how customer wants to proceed. |
| `TPL_NON_TEXT` | `"Please reply in text"` (0 AI). |
| `TPL_AUTO_RTO` | Auto-RTO notification after max attempts. |
| `TPL_OPT_OUT_CLOSING` | Final message confirming opt-out. |
| `TPL_OPT_OUT_DISAMBIGUATION` | Asking customer to confirm `STOP` on uncertain opt-out. |
| `TPL_ESCALATION_CLOSING` | Calm handover message to support team. |
| `TPL_SLA_REMINDER` | Single follow-up reminder before timeout escalation. |
| `TPL_CONFIRM_CANCELLED` | Acknowledges customer replied `NO` to confirmation. |
| `TPL_CONFIRM_RTO` | Confirmation prompt before RTO. |
| `TPL_CONFIRM_PREPAID` | Confirmation prompt before prepaid switch. |
| `TPL_CONFIRM_ADDRESS` | Confirmation prompt after pincode check passes. |
| `TPL_CONFIRM_REATTEMPT` | Confirmation prompt before reattempt. |
| `TPL_ADDRESS_DETAILS_PROMPT` | Directs customer to structured `Update Address` form. |
| `TPL_INVALID_PINCODE` | Rejects malformed pincode. |
| `TPL_UNSERVICEABLE_PINCODE` | Warm reply when pincode is not serviceable. |
| `TPL_INVALID_DATE_SLOT` | Rejects bad date/Sunday/invalid slot. |
| `TPL_ACTION_DONE` | Success message after TMS action completes. |
| `TPL_ACTION_FAILED` | Failure message after TMS action fails. |
| `TPL_CLARIFICATION_FALLBACK` | Generic prompt for date/slot or address when AI not invoked. |

---

## 14. Languages, Slots & Payment Modes

| Category | Keywords | Short Explanation |
|---|---|---|
| Languages | `en`, `hi`, `ta` *(normalized on ingestion; `null`/unknown → `en`; legacy `hinglish` → `hi`)* | Extracted from nested `customer.preferred_language` (or top-level fallback) on both webhook and TMS polling ingestion. Normalized by `LanguageSupport` with display labels (`English`, `हिन्दी`, `தமிழ்`) returned by backend. |
| Delivery Slots | `morning`, `afternoon`, `evening` | Only valid slots accepted by `DeliveryPolicyValidator`. |
| Payment Modes | `COD`, `PREPAID` | Cash on Delivery vs online prepaid. |

---

## 15. PII Redaction Tokens (`PiiProtectionService`)

Replaced **before** any AI call or persisted log write. Source: [PiiProtectionService.java](../backend/src/main/java/com/dellivery/ndr/safety/PiiProtectionService.java).

| Token | Replaces |
|---|---|
| `[REDACTED_PHONE]` | Indian 10-digit mobile numbers (with optional `+91`). |
| `[REDACTED_EMAIL]` | Email addresses. |
| `[REDACTED_ID]` | Generic 10–16 digit numeric identifiers. |
| `[REDACTED_ADDRESS]` | Street/flat/house/building/landmark address text. |
| `[PINCODE]` | 6-digit Indian pincodes inside free text. |

---

## 16. Idempotency & Redis Key Patterns

| Pattern | Short Explanation |
|---|---|
| `OPT-OUT-<awb>` | Idempotency key for TMS `/opt-out`. |
| `AUTO-RTO-MAX-ATTEMPTS-<awb>` | Idempotency key for deterministic max-attempt auto-RTO. |
| `<ACTION>-<awb>-C<convId>` | Idempotency key for confirmed customer actions. |
| `SANDBOX-<awb>-A<attempt>` | Idempotency key for demo sandbox NDR trigger. |
| `ndr:lock:<awb>:<eventId>` | Redis dedup lock key (TTL). |
| `ndr:conv:<awb>` | Redis cache of recent redacted turns (TTL). |
| `ndr:rl:tms:<bucket>` | Redis per-minute TMS rate limit counter (TTL). |
| `ndr:cooldown:tms` | Redis TMS backoff cooldown marker (TTL). |
