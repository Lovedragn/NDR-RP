# Dellivery NDR Rescue

Resolves preventable Cash-on-Delivery **NDR** events for Indian D2C **Brands** before shipments turn into irreversible **RTO** returns.

## Language

**NDR (Non-Delivery Report)**:
A failed delivery attempt event on an existing **Shipment** identified by its AWB and categorized by a reason code and courier remark.
_Avoid_: Failed order, bounce

**Shipment**:
A physical COD parcel tracked by a unique AWB across delivery attempts and rescue actions.
_Avoid_: Order, package, ticket

**Brand**:
The D2C merchant shipping a **Shipment** (e.g., Wakefit, boAt, Mamaearth), identified by `brand_code` and `brand_name`; policy defaults are enforced globally in application configuration rather than per-brand.
_Avoid_: Tenant, client, seller

**Rescued Shipment**:
A **Shipment** whose **NDR** resolves to a confirmed actionable recovery (rescheduled **Reattempt**, serviceable address update, or prepaid switch) rather than an **RTO** or **Opt-Out**.
_Avoid_: Saved order, conversion

**Reattempt**:
A rescheduled delivery on the existing **Shipment** AWB for an approved IST date and slot (`morning`, `afternoon`, or `evening`).
_Avoid_: New order, redelivery order

**RTO (Return to Origin)**:
An irreversible return of a **Shipment** to the **Brand**, triggered either by explicit confirmed **Refusal** or deterministically after exceeding the maximum delivery attempts.
_Avoid_: Cancellation, refund

**Refusal**:
A customer's natural-language intent to decline a **Shipment** (e.g., *"cancel my order"*), distinct from an **Opt-Out** and requiring explicit confirmation before **RTO**.
_Avoid_: Opt-out, unsubscribe

**Opt-Out**:
A customer's explicit `STOP` instruction permanently blocking all outbound messages for that **Shipment**, distinct from a **Refusal**.
_Avoid_: Refusal, mute, cancel

**No-Reply Turn**:
An inbound customer message (such as a closing acknowledgment like *"ok"*, *"thanks"*, or *"welcome"*) that requires no outbound reply from the assistant, distinct from an **Opt-Out** or **Human Takeover**.
_Avoid_: Mute, silent skip, ignored message

**Escalated**:
A conversation handed over to a human operator because the customer asked for a person/call, crossed a safety threshold, or timed out after the **SLA Reminder**.
_Avoid_: Support ticket, fallback

**Human Takeover**:
An operator state that pauses automated replies on a conversation so a human can send manual responses directly.
_Avoid_: Escalated, override

**SLA Reminder**:
The single follow-up message sent when a customer does not reply to the initial outreach before moving the conversation to **Escalated**.
_Avoid_: Spam, nudge, ping

**Starter Message**:
The initial outbound message sent to a customer when an **NDR** is processed for a **Shipment**, distinct from an **SLA Reminder**.
_Avoid_: Ping, welcome message, blast

**NDR Intake Pause**:
An operator state that pauses automatic **NDR** polling and automated **Starter Message** dispatch while incoming events stay queued for later processing.
_Avoid_: Shutdown, mute, stop

**Decision Model (System One)**:
The classification step that interprets a customer's redacted message into a single recovery intent alongside safety probabilities for **Opt-Out**, **Refusal**, and escalation.
_Avoid_: Router bot, reply generator

**Generative Model (System Two)**:
The reply-generation step used when templates cannot cover a customer turn, producing a concise, policy-safe response grounded in recent redacted conversation history.
_Avoid_: Decision engine, classifier
