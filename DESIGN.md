# DESIGN.md — Dellivery NDR Rescue

> Durable design system for the **Ops Console**, **Analytics**, **Admin Demo Panel**, and **Customer Chat Simulator**.
> Mode: **Operate** (precision logistics — scannability, restraint, semantic clarity, and tabular data accuracy).

## 1. Visual Direction & Principles
- **Precision Logistics, Light Mode:** Calm, high-contrast light slate canvas designed for sustained NDR triage without visual fatigue.
- **Restraint Over Decoration:** Primary emerald accent marks active states, primary actions, and rescued outcomes only. No neon glows, no gradient text, no thick colored side-stripe borders, no kickers/eyebrows above headings.
- **Earned Familiarity:** Standard top navigation bar, crisp hairline-bordered panels, predictable button shapes, and consistent form controls across every tab.
- **Authentic Customer Surface:** The WhatsApp-style Customer Chat Simulator intentionally retains its recognizable light-mode chat palette (`#efeae2` canvas, `#075e54` header, `#d9fdd3` outbound customer bubbles) and **never** renders a "Talk to human" button.

## 2. Color Tokens
| Role | Token / Tailwind | Hex | Usage |
|---|---|---|---|
| App Canvas | `bg-slate-50` | `#f8fafc` | Primary page background |
| Surface | `bg-white` | `#ffffff` | Panels, tables, KPI tiles, forms |
| Subtle Surface | `bg-slate-100` | `#f1f5f9` | Table headers, secondary chips, meter tracks |
| Hairline Border | `border-slate-200` | `#e2e8f0` | Structural dividers and container edges |
| Strong Border | `border-slate-300` | `#cbd5e1` | Form inputs, inactive secondary controls |
| Primary Ink | `text-slate-900` | `#0f172a` | Headings, AWBs, primary KPI values |
| Secondary Ink | `text-slate-600` | `#475569` | Body copy, inactive nav labels |
| Muted Ink | `text-slate-500` | `#64748b` | Table column labels, supporting metadata |
| Brand Accent | `bg-emerald-600` | `#059669` | Primary CTAs, active indicators |
| Brand Accent Hover | `bg-emerald-700` | `#047857` | Primary CTA hover |
| Brand Accent Tint | `bg-emerald-50` | `#ecfdf5` | Active nav tab, selected row highlight |
| WhatsApp Header | `bg-[#075e54]` | `#075e54` | Customer simulator header & send button |
| WhatsApp Canvas | `bg-[#efeae2]` | `#efeae2` | Customer simulator message area |
| WhatsApp Customer Bubble | `bg-[#d9fdd3]` | `#d9fdd3` | Customer inbound message bubbles |

## 3. Semantic Status Badges
| Status Group | Values | Classes |
|---|---|---|
| Rescued | `RESOLVED`, `RESCUED_REATTEMPT`, `RESCUED_ADDRESS_UPDATE`, `RESCUED_PREPAID_SWITCH` | `bg-emerald-50 text-emerald-800 border-emerald-200` |
| Opt-Out | `OPTED_OUT` | `bg-slate-100 text-slate-700 border-slate-300` |
| Escalated | `ESCALATED` | `bg-amber-50 text-amber-800 border-amber-200` |
| RTO | `RTO_INITIATED`, `RTO_CONFIRMED` | `bg-rose-50 text-rose-800 border-rose-200` |
| Waiting (Confirmation) | `WAITING_FOR_CONFIRMATION` | `bg-sky-50 text-sky-800 border-sky-200` |
| Waiting (Customer / Details) | `WAITING_FOR_CUSTOMER`, `COLLECTING_DETAILS` | `bg-indigo-50 text-indigo-800 border-indigo-200` |

## 4. Typography
- **UI Sans:** `Inter` (`next/font/google`), fallback to system sans-serif stack. Single family across headings, labels, body, and controls.
- **Data Mono:** System monospace strictly for AWBs, AI classification codes, event types, pincodes, and exact USD/INR token ledger values.
- **Tabular Numerals:** `tabular-nums` applied to every KPI metric, rate percentage, attempt count, table count, and cost figure so columns align vertically.
- **Scale:** Fixed `rem` scale (`11px` metadata, `12px` dense table/control text, `14px` body/headings, `24px–28px` KPI numbers).

## 5. Layout & Spacing
- Max container width: `max-w-7xl mx-auto px-4 sm:px-6`.
- Sticky top bar (`h-14` / compact padding) with 5 distinct tabs: **Dashboard**, **Analytics**, **Shipments**, **Chat Simulator**, **Demo Panel**.
- Primary-detail split on Shipments: `lg:col-span-7` filterable table, `lg:col-span-5` conversation inspector.
- Responsive breakpoints stack columns cleanly below `lg`.

## 6. Browser Surface & Accessibility
- Text selection themed to emerald tint (`selection:bg-emerald-100 selection:text-emerald-900`).
- Visible focus rings (`focus-visible:ring-2 focus-visible:ring-emerald-500/40 focus-visible:outline-none`).
- Subtle custom scrollbars for dense message/timeline/table regions.
- All interactive controls include default, hover, focus, active, and disabled states with ≥4.5:1 contrast on body text.
- Short, functional transitions (`150ms–200ms`) conveying state change only.

## 7. Policy Invariants Preserved in UI
- Text-only customer simulator with explicit non-text test (`"Please reply in text"`).
- **No "Talk to human" button** anywhere in customer chat.
- Structured address update form explicitly indicates pincode serviceability is checked before TMS writes.
- Hackathon demo admin login credentials prefilled via `NEXT_PUBLIC_DEMO_ADMIN_EMAIL` / `NEXT_PUBLIC_DEMO_ADMIN_PASSWORD`.
