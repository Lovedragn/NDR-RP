# Dellivery NDR Rescue — Project Context & Specification

## 1. Objective & Deadline
- **Goal:** Build an AI-powered COD Shipment Rescue System (India AI Open — Round 2) to resolve preventable Non-Delivery Reports (NDRs) before shipments become irreversible RTOs (~18% first-attempt failure, ~₹150–₹200 RTO cost per return).
- **Rule:** Never create new orders for normal reattempts; always operate on the existing AWB via Dellivery TMS endpoints.
- **Deadline:** December 27, 2026, 11:59 PM IST.
- **Repository:** `https://github.com/Lovedragn/NDR-RP.git` (always `git pull` first; push to feature branches; never commit `.env` or live API keys).

---

## 2. Technology Stack & Tools
- **Backend (Modular Monolith):** Java 21, Spring Boot (Spring Web, Spring Data JPA / Hibernate, Spring RestClient, Resilience4j, JUnit 5, Mockito, Springdoc OpenAPI).
- **Frontend:** Next.js (JavaScript), Tailwind CSS, shadcn/ui, Lucide React.
- **AI Layer (Dual Model):**
  - **System One (`gemini-decision-2`):** Fast classification, intent, sentiment, escalation, workflow routing, and customer agreement (returns probabilities, 0 output tokens).
  - **System Two (`gemini-3.5-flash-lite`):** Selective multilingual understanding, clarification, and natural replies in English, Hindi, Hinglish, and Tamil.
- **Data & Memory (Free Tiers):**
  - **Supabase PostgreSQL (Source of Truth):** 7 canonical tables (`shipments`, `conversations`, `messages` with PII masking, `shipment_events`, `rescue_outcomes`, `idempotency_records` with unique `idempotency_key`, `brand_configs`).
  - **Redis Free Tier (Ephemeral Scratchpad — Short TTL):** Fast cache for last $N$ redacted turns, per-AWB dedup locks, 30 req/min TMS rate-limit counters, and `429 Retry-After` cooldowns. Always fall back to PostgreSQL on cache miss. Do **not** use `pgvector` for customer chats.
- **Required Agent Skills:**
  - `teng-lin/notebooklm-py` — Sync context from NotebookLM notebook `"NDR TMS PIPELINE"`
  - `mattpocock/skills` (`grill-me` only) — Stress-test edge cases and generate sharp tickets
  - `obra/superpowers` — Structured planning, TDD, debugging, and delivery
  - `pbakaus/impeccable` — UI/UX polish for Next.js Ops Console and chat simulator
  - `Graphify-Labs/graphify` — Codebase & architecture dependency mapping
  - `JuliusBrussee/caveman` — Concise status updates/logs when needed

---

## 3. Core Architecture & Golden Rule
**Golden Rule:** AI understands and recommends. **Java validates and executes.** Dellivery TMS performs the actual shipment write. Neither AI model may execute unchecked TMS operations.

### End-to-End Flow
1. **Ingestion:** Receive `ndr.created` webhook (`POST /v1/webhooks`) or poll `GET /v1/ndr?status=open&page=1&per_page=50`. Deduplicate per AWB.
2. **Deterministic Java Safety Gates (0 AI tokens):**
   - Block if `status == OPTED_OUT`.
   - **Explicit `STOP` / opt-out:** Immediately mark `OPTED_OUT`, call `POST /v1/shipments/{awb}/opt-out`, block all future messages.
   - **Natural-language refusal** (e.g., *"that's enough, just cancel my order"*): Route to Decision 2 (`REFUSE_DELIVERY`) → ask confirmation → call `POST /v1/shipments/{awb}/rto`.
   - **Max attempts (`attempt_no > 5`):** Auto-mark RTO via `POST /v1/shipments/{awb}/rto` using `Idempotency-Key: AUTO-RTO-MAX-ATTEMPTS-{awb}`, zero AI calls, optional single closing notice if not opted out.
   - **PII Firewall (`PiiProtectionService`):** Strip/redact phone numbers, raw street addresses, and uploaded files before calling either Gemini model.
   - **No-Response SLA Timer (Java Scheduler):** Initial message → wait → 1 reminder → still no reply → `ESCALATED`.
3. **Language Resolution:**
   - Map `customer.preferred_language`: `en` → English, `hi` → Hindi, `ta` → Tamil, `null`/blank/unknown → `en`.
   - Persist `conversations.language` across turns; support Roman-script **Hinglish** in live replies.
4. **System One (`gemini-decision-2`):** Evaluate intent, sentiment, escalation risk, and customer agreement on scrubbed context.
5. **Java Policy Validators:**
   - **Reschedule:** Validate IST date (`today` to `+3 days`, no Sundays) and slot (`morning`, `afternoon`, `evening`). Always require explicit customer confirmation before calling `/reattempt`.
   - **Address Change:** Check `GET /v1/pincodes/{pincode}` **before** calling `/address`. If unserviceable, block write and reply warmly asking for another serviceable pincode/landmark.
   - **No False Promises:** Never promise discounts, refunds, or free delivery.
6. **System Two (`gemini-3.5-flash-lite`):** Draft multilingual replies only when fixed Java templates do not suffice.
7. **Idempotent TMS Write & Commit:** Reuse the same `Idempotency-Key` on retries, respect `429 Retry-After`, retry `5xx` with backoff, and commit updated state, masked message, timeline event, and outcome to PostgreSQL.

---

## 4. TMS Integration Reference
- **Base URL:** `https://d2fx6o52qv8n2b.cloudfront.net`
- **Auth:** `Authorization: Bearer ${TMS_API_KEY}` (read from local `.env`, never committed)
- **Limits:** 30 requests/minute per key (`429` + `Retry-After`), flaky `5xx` requires retry with backoff.
- **Endpoints:**
  - `GET /v1/ndr?status=open|closed&page=1&per_page=50` (`?awb=` for single)
  - `GET /v1/shipments/{awb}`
  - `GET /v1/pincodes/{pincode}`
  - `POST /v1/shipments/{awb}/reattempt` `{"date":"YYYY-MM-DD","slot":"morning|afternoon|evening","note"}`
  - `POST /v1/shipments/{awb}/address` `{"line1","landmark","city","pincode"}`
  - `POST /v1/shipments/{awb}/payment-mode` `{"mode":"prepaid"}`
  - `POST /v1/shipments/{awb}/rto` `{"reason"}`
  - `POST /v1/shipments/{awb}/opt-out` `{}`
  - `POST /v1/webhooks` `{"url"}`
  - `POST /v1/sandbox/ndr` `{"reason_code","language","customer_name"}`

---

## 5. Starter & Closing Chat Variants (Java Templates — 0 AI Tokens)
- **`ADDRESS_ISSUE`**
  - *Address incomplete, house number missing* → Ask for house/flat number, street, landmark, city, pincode.
  - *Could not locate, landmark needed* → Ask for nearby landmark and confirm pincode.
  - *Pincode mismatch* → Ask to confirm correct 6-digit pincode and city.
- **`COD_NOT_READY`** (*Customer did not have cash*) → Offer prepaid switch or cash reattempt slot.
- **`CUSTOMER_NOT_REACHABLE`** (*Phone switched off, no answer at door*) → Ask preferred date (within 3 days IST, no Sunday) and slot.
- **`CUSTOMER_REFUSED`**
  - *Refused at door* → Ask to reschedule or confirm return (RTO).
  - *Customer says not ordered* → Politely ask if a family member ordered; if not, confirm immediate return (do not argue).
- **`FUTURE_DELIVERY_REQUESTED`** (*Customer asked to come later*) → Ask preferred date (within 3 days IST, no Sunday) and slot.

---

## 6. UI Requirements (Next.js)
- **Customer WhatsApp-Style Chat Widget:**
  - Explicit confirmation prompts for reschedules, prepaid switches, and RTOs.
  - Address change form (`line1`, `landmark`, `city`, `pincode`) + optional file/photo upload (processed locally, never sent to AI).
  - **No "Talk to human" button:** Escalate (`status = ESCALATED`) only when the customer explicitly asks for a person/call or hits safety/escalation thresholds.
- **Ops Console:**
  - Dashboard KPIs (total NDR, reached, rescued %, median resolution time, cost per rescue).
  - Filterable Shipments table (brand, reason, status, language, date).
  - Conversation View (masked messages, AI classification badge, state, shipment timeline, **Human Takeover** toggle to pause AI and send manual replies).
  - Analytics page (brand RTO trends, reason/language distribution, cost per rescue).