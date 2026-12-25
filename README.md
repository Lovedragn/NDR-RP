# Dellivery NDR Rescue

Multilingual, policy-safe Cash-on-Delivery **NDR** rescue modular monolith (**Java 21 + Spring Boot 3.4**) with a **Next.js** Ops Console, Admin Demo Panel, and text-only WhatsApp-style customer simulator.

## Golden Rule (ADR 0001)
- **Dual Gemini AI** (`gemini-decision-2` + `gemini-3.5-flash-lite`) understands and recommends.
- **Deterministic Java** owns every safety gate, policy validator, confirmation gate, and cost calculation.
- **Dellivery TMS** executes the actual Shipment operation on the existing AWB.

## Layout
- `backend/` — Spring Boot 3.4.3 modular monolith (`mvnw.cmd`, PostgreSQL + canonical `schema.sql`, mandatory Redis Cloud scratchpad, Resilience4j, OpenAPI).
- `frontend/` — Next.js 15 (JS, Tailwind CSS, Lucide React) Ops Console + Customer Chat Simulator + Admin Demo Panel.
- `eval/run_eval.py` — Stratified 300-conversation evaluation harness (240 dev / 60 holdout across `en`, `hi`, `hinglish`, `ta`).
- `docs/` — Context summary, ADRs `0001`–`0003`, discovery doc, architecture overview, test log, AI usage log.

## Quick Start

### 1. Backend
```powershell
cd backend
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```
Apply `backend/src/main/resources/schema.sql` directly to PostgreSQL (local dev or Supabase prod). Production runs with `SPRING_PROFILES_ACTIVE=prod` (`app.tms.polling.enabled=false`, `ddl-auto=validate`).

### 2. Frontend
```powershell
cd frontend
npm install
npm run dev
```
Open http://localhost:3000. Demo admin login is prefilled from `NEXT_PUBLIC_DEMO_ADMIN_EMAIL` / `NEXT_PUBLIC_DEMO_ADMIN_PASSWORD`.

### 3. Evaluation Harness (Offline Deterministic, $0.00)
```powershell
python eval/run_eval.py
```

## Safety & Policy Highlights
- Strict evaluation order: already `OPTED_OUT` → non-text (`"Please reply in text"`, 0 AI) → explicit `STOP` (0 AI, beats Human Takeover) → `attempt_no > 5` auto-RTO (`AUTO-RTO-MAX-ATTEMPTS-{awb}`, 0 AI) → PII redaction → System One classifier → Java validators & confirmation gate → System Two reply.
- Exact token-based USD cost ledger (`ai_usage_logs`, `numeric(12, 8)`), zero mock prices.
- No "Talk to human" button in customer chat.
