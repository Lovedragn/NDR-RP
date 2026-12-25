# Dellivery NDR Rescue — Specification

**Status:** `ready-for-agent`

## Problem Statement

Indian D2C **Brands** shipping Cash-on-Delivery **Shipments** lose significant revenue to preventable **NDR** events (~18% first-attempt failure, roughly ₹150–₹200 **RTO** cost per returned parcel). Without fast, multilingual, policy-safe outreach on the existing AWB, failed deliveries silently expire into irreversible **RTO** returns, or automated bots make unsafe writes, promise nonexistent discounts/refunds, spam opted-out customers, leak PII to AI models, or incur unmeasured AI costs.

## Solution

Build **Dellivery NDR Rescue**: a modular-monolith rescue system where dual Gemini AI models understand and recommend, deterministic Java validates and executes every policy gate and write, and Dellivery TMS performs the actual **Shipment** operation on the existing AWB. Customers interact in a text-only WhatsApp-style multilingual chat (`en`, `hi`, `hinglish`, `ta`) with explicit opt-out hints and confirmations, while operators monitor rescues, real token-based AI costs, and **Human Takeover** from a Next.js Ops Console with a built-in Admin Demo Panel.

## User Stories

1. As a **Brand** operations manager, I want incoming `ndr.created` webhooks deduplicated per AWB, so that duplicate **NDR** events never create duplicate conversations or duplicate TMS writes.
2. As a production operator deploying to Render, I want production ingestion to run strictly webhook-only (with background polling disabled), so that the backend never burns the 30 req/min TMS rate budget on idle polling.
3. As a hackathon judge or operator, I want to log into the Ops Console using a login screen with prefilled test admin credentials, so that I can test the console immediately without manual credential lookup.
4. As an operator in the Admin Demo Panel, I want to create and trigger sandbox **NDR** events via the TMS sandbox API, so that I can demonstrate end-to-end rescue flows live without requiring an external webhook tunnel.
5. As a customer receiving a first **NDR** message, I want the message written in my preferred language (`en`, `hi`, `ta`, falling back to `en` when blank or unknown, and supporting Roman-script Hinglish in replies), so that I can resolve my delivery effortlessly.
6. As a customer receiving any starter outreach message, I want a clear localized `"Reply STOP to stop messages"` footer, so that I always know how to **Opt-Out**.
7. As a customer, I want to reply `STOP` (or equivalent explicit opt-out keyword) at any time—even during **Human Takeover**—and immediately trigger **Opt-Out** with zero AI calls and permanent outbound blocking, so that I never receive unwanted messages again.
8. As a frustrated customer writing *"can you please stop it"* or *"stop texting me"*, I want the decision model to recognize my opt-out request so that high-confidence requests immediately trigger **Opt-Out** with one calm closing acknowledgment (or one clear disambiguation prompt when uncertain).
9. As a customer writing *"please cancel my order"*, I want the system to classify my intent as a **Refusal** (distinct from **Opt-Out**), ask for explicit confirmation, and call **RTO** only after I confirm.
10. As a customer writing *"cancel my order and stop messaging me"*, I want **Opt-Out** enforced first to block future messaging while logging my **Refusal** intent on the timeline for operators.
11. As a customer who is angry or abusive, I want the system never to argue back, to send one calm closing message, and to mark the conversation **Escalated** for a human operator.
12. As a customer whose **Shipment** has exceeded 5 delivery attempts (`attempt_no > 5`), I want deterministic auto-**RTO** executed with zero AI calls and an idempotent key (`AUTO-RTO-MAX-ATTEMPTS-{awb}`), with zero outbound messages if I have already opted out.
13. As a customer who uploads or sends an image/file/non-text message in chat, I want an immediate `"Please reply in text"` reply with zero AI tokens spent and zero media forwarded to AI models, so that my privacy is protected.
14. As a customer whose **Shipment** failed due to an address issue, I want to submit a structured address form (`line1`, `landmark`, `city`, `pincode`) whose pincode is checked for serviceability **before** any TMS address write, receiving a warm request for an alternate serviceable pincode if unserviceable.
15. As a customer rescheduling a **Reattempt**, I want date validation restricted to IST `today` through `+3 days` (excluding Sundays) and slots (`morning`, `afternoon`, `evening`), with explicit confirmation required before any TMS write.
16. As a customer who did not have COD cash ready, I want the option to switch payment mode to `prepaid` or choose a cash **Reattempt** slot, with explicit confirmation before any write.
17. As a customer who says I did not order the **Shipment**, I want a polite question asking if a family member ordered—never arguing—and confirmation before proceeding to **RTO**.
18. As a customer, I want my phone number, raw street address, and sensitive identifiers stripped or redacted before any AI model call or log write, so that my PII is never leaked.
19. As a customer, I want no proactive "Talk to human" button in the chat widget, so that automation escalates to **Escalated** only when I explicitly ask for a person/call, cross a safety/abuse threshold, or hit the second **SLA Reminder** timeout.
20. As a customer who ignores the initial outreach, I want at most one **SLA Reminder** after the configured wait (`4h` in prod, fast in demo) and escalation to **Escalated** after the second wait (`12h` in prod) with zero AI tokens spent while waiting.
21. As an operator, I want a **Shipment** that fails again on a later attempt after a prior **Rescued Shipment** **Reattempt** to open a new conversation linked to the same **Shipment** (preserving history), or auto-**RTO** immediately if `attempt_no > 5`.
22. As an operator in the Ops Console, I want a **Human Takeover** toggle inside the Conversation View that pauses automated replies and lets me send manual messages (unless the customer has triggered **Opt-Out**).
23. As an operator, I want a filterable Shipments table (by **Brand**, reason, status, language, and date) and a Conversation View showing masked messages, AI classification badge, state, collected details, timeline events, and exact token costs.
24. As a finance or ops stakeholder, I want every AI call's raw token counts and exact USD cost recorded in a persistent usage ledger using configurable rates—with zero mock or flat prices—and INR values derived from a configurable exchange rate.
25. As a **Brand** lead, I want Dashboard KPIs and an Analytics page displaying total **NDR**s, reached, **Rescued Shipment** rate, median resolution time, **Brand**/reason/language distributions, and exact cost per rescue.
26. As an engineer evaluating quality, I want a 300-conversation evaluation harness (240 dev / 60 holdout across `en`, `hi`, `hinglish`, `ta`) defaulting to offline deterministic mode (zero API cost) with an optional live flag logging exact USD cost.
27. As a reviewer or judge, I want concise architecture, discovery, glossary, ADR, test log, AI usage log, `.env.example`, and a clean repository with zero committed secrets.

## Implementation Decisions

### Architecture & Module Boundaries
- **Modular Monolith Backend (Java 21, Spring Boot 3.x, Maven Wrapper):** Organized into domain-focused modules: TMS Integration Client, Ingestion (webhook-only in prod + Admin Demo sandbox triggers), Deterministic Safety & Policy Layer (opt-out detection, text-only gate, max-attempts auto-RTO, PII firewall, language resolver, IST/Sunday date validator, pincode gate, confirmation gate, 8 localized starter/closing templates, SLA scheduler), Dual AI Layer (System One decision classifier + System Two multilingual reply generator behind swappable interfaces with deterministic offline fallback), Persistence & Memory (PostgreSQL + mandatory Redis), Auth (hackathon Admin login), and Ops/Demo REST APIs.
- **Frontend (Next.js JS, Tailwind CSS, shadcn/ui, Lucide React):** Deployed to Vercel; houses the prefilled Admin Login, customer WhatsApp-style text-only chat simulator (no "Talk to human" button, structured address form), Ops Dashboard, filterable Shipments table, Conversation View with **Human Takeover**, Admin Demo Panel, and Analytics page.
- **State Machine:** `CREATED` → `WAITING_FOR_CUSTOMER` → `COLLECTING_DETAILS` → `WAITING_FOR_CONFIRMATION` → `ACTION_PENDING` → `RESOLVED` | `ESCALATED` | `OPTED_OUT`.
- **Golden Rule (ADR 0001):** AI understands and recommends; Java validates and executes; Dellivery TMS performs the shipment write. No `pgvector` for customer chats.

### Deployment, Configuration & Database (ADR 0002)
- Production backend on Render runs with polling disabled (`app.tms.polling.enabled=false`) and accepts `ndr.created` webhooks only.
- No Flyway migrations: one canonical SQL schema applied to both local PostgreSQL (`dev`) and Supabase PostgreSQL (`prod`), validated by Hibernate (`ddl-auto=validate`) in `prod`.
- **8 Canonical Tables:** `shipments`, `conversations`, `messages` (PII-masked), `shipment_events`, `rescue_outcomes`, `idempotency_records` (unique `idempotency_key`), `brand_configs` (seeded with Wakefit, boAt, Mamaearth, Plum, Sugar Cosmetics, Bewakoof, Lenskart Lite, Bombay Shaving Co, Snitch, The Souled Store, and `DEFAULT`), and `ai_usage_logs` (USD cost `numeric(12, 8)`).
- **Mandatory Redis Cloud Scratchpad (same DB for `dev` and `prod`):** Key prefix `ndr:<entity>:<id>`, mandatory TTL on every key, `SCAN` never `KEYS`. Stores redacted recent turns, per-AWB dedup locks, 30 req/min rate-limit counters, and `429 Retry-After` cooldowns, with automatic PostgreSQL fallback on cache miss.

### Dual AI Layer & Real Token Pricing (ADR 0003)
- **System One (`gemini-decision-2`):** Returns calibrated probabilities with zero output tokens. Token usage read from `total_input_tokens` / `initial_input_tokens` (fallback `usageMetadata.promptTokenCount`). Default configurable paid-tier rate: `$0.10 / 1M` input tokens.
- **System Two (`gemini-3.5-flash-lite`):** Never send custom `temperature`, `top-K`, or `top-P`; never end a request on a model turn. Token usage read from `usageMetadata` (`promptTokenCount`, `cachedContentTokenCount`, `candidatesTokenCount`, `thoughtsTokenCount`). Default configurable paid-tier rates: `$0.30 / 1M` non-cached input, `$0.03 / 1M` cached input, `$2.50 / 1M` output + thinking.
- **Pricing Formulas (all rates & USD→INR rate configurable in `application.properties`):**
  - `gemini-3.5-flash-lite`: `((prompt - cached) * r_in + cached * r_cached + (output + thinking) * r_out) / 1_000_000`
  - `gemini-decision-2`: `(shared_input_tokens + sum(question_tokens)) * r_dec / 1_000_000`

### Safety Routing Order & TMS Resilience
- Strict evaluation precedence on every inbound customer message: (1) block if already `OPTED_OUT`, (2) non-text → `"Please reply in text"` (0 AI), (3) explicit `STOP`/opt-out keyword → `OPTED_OUT` + `/opt-out` (0 AI, beats **Human Takeover**), (4) `attempt_no > 5` → auto-**RTO** (0 AI), (5) PII redaction, (6) System One (`OPT_OUT_REQUEST`, `REFUSE_DELIVERY`, abuse/escalation, intent, agreement), (7) Java policy validators + explicit confirmation gate, (8) System Two reply only when templates do not suffice.
- TMS client enforces 30 req/min rate limiting, honors `429 Retry-After`, retries transient `5xx` with exponential backoff, handles `404` on shipment lookup gracefully, and reuses the exact same `Idempotency-Key` on retries.
- **SLA Timer:** Prod defaults `4h` → 1 **SLA Reminder** → `12h` → **Escalated**; configurable for fast demo runs.

## Testing Decisions

- **What makes a good test:** Assert external behavior and contract outcomes (HTTP status, persisted state, TMS calls made/blocked, `Idempotency-Key` reuse, PII absent from outbound AI payloads, exact USD math, 0 AI calls on deterministic fast-paths), not internal private helpers.
- **Primary Testing Seams (highest level):**
  1. **Inbound Turn Orchestrator / Chat API seam:** Covers full turn lifecycle end-to-end (text-only gate, `STOP` during **Human Takeover**, natural-language `"can you please stop it"` vs `"please cancel my order"`, combined refusal + `STOP`, frustrated/abusive escalation, `attempt_no > 5` auto-**RTO**, IST/Sunday validation, unserviceable pincode block, confirmation gate, PII masking, SLA transitions).
  2. **TMS Client seam (mocked HTTP server):** Covers Bearer auth, `Idempotency-Key` persistence & reuse, 30 req/min bucket, `429 Retry-After` backoff, transient `5xx` retries, and `404` safety.
  3. **AI Cost Ledger seam:** Covers exact formula math for `gemini-decision-2` and `gemini-3.5-flash-lite` (cached + uncached + thinking tokens) against known inputs.
  4. **300-Conversation Eval Harness seam:** Stratified 240 dev / 60 holdout runner in offline deterministic mode (default, 0 USD) with optional live mode.
- **Prior Art:** Repo is greenfield; JUnit 5 + Mockito + Spring Boot test slices establish the backend test conventions.

## Out of Scope

- Creating new orders for normal delivery **Reattempts** (always operate on existing AWB).
- Customer file/image uploads in chat (text-only per owner decision; non-text returns `"Please reply in text"`).
- `pgvector` embeddings or vector search over customer chats.
- Flyway or automated schema migration tooling.
- Background polling in production (webhook-only on Render).
- Separate Python microservices, Kafka, or Kubernetes.
- Voice calling fallback (listed as optional stretch goal only).
- Proactive "Talk to human" button in the customer chat widget.
- Flat/mock per-rescue or per-call AI pricing.

## Further Notes

- Reconciled sources: [context-summary.md](context-summary.md), [GLOSSARY.md](../GLOSSARY.md), ADRs [0001](adr/0001-dual-model-java-executes.md)–[0003](adr/0003-real-token-cost-ledger.md), and NotebookLM **`NDR TMS PIPELINE`** (`122d0d63-5051-4c1b-a55f-ce4baeee7edb`).
- **Testing seams check:** Please confirm the 4 seams above look right before publishing tickets or starting implementation. If you want future specs/tickets published straight to GitHub Issues, run `/setup-matt-pocock-skills`.
