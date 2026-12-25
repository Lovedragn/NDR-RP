# DESIGN.md — NDR-RP (Rescue Operations)

> Durable design system for the **Ops Console**, **Analytics**, **Admin Demo Panel**, and **Customer Chat Simulator**.
> Mode: **Operate** (precision logistics — pure white background, light gray hairline borders, gently rounded corners, zero drop shadows, uniform `Inter` tabular typography).

## 1. Visual Direction & Principles
- **Pure White + Light Gray Hairlines:** Every surface sits on `#ffffff` framed by crisp `1px` light gray borders (`border-zinc-200`, `divide-zinc-200`) with gently rounded corners (`rounded-lg` on outer panels, KPI strips, cards, tables, login card, and toast; `rounded-md` on buttons, inputs, and controls). Zero drop shadows, zero gradient text, zero glassmorphism, zero thick colored side-stripe borders.
- **Restraint Over Decoration:** Primary ink is `#09090b`. `blue-600` (`#2563eb`) is reserved strictly for primary action buttons. Semantic colors appear only as thin outlined status pills (`StatusPill`) and chart series fills.
- **Earned Familiarity:** Fixed `w-60` left sidebar navigation shell (`OpsShell`) with sticky header (`min-h-16`) and mobile slide-over drawer. Single-page tab state switches cleanly across Overview, Shipments, Analytics, Chat Simulator, and Demo Panel. No sidebar DB/Redis health card or background health polling.
- **Unified Customer Simulator:** The Customer Chat Simulator uses the same pure-white + light-gray rounded language (solid `zinc-950` customer bubbles, crisp white outlined assistant bubbles) while strictly preserving every policy invariant (text-only gate, pincode serviceability check, and **never** renders a "Talk to human" button).

## 2. Color Tokens
| Role | Token / Tailwind | Hex | Usage |
|---|---|---|---|
| App Canvas | `bg-white` | `#ffffff` | Primary page background, panels, tables, inputs |
| Hairline Border & Divider | `border-zinc-200` / `divide-zinc-200` | `#e4e4e7` | Outer container borders, sidebar/header dividers, table rows, chart gridlines |
| Primary Ink | `text-zinc-950` | `#09090b` | Headings, AWBs, KPI values, logo mark |
| Secondary Ink | `text-zinc-600` | `#52525b` | Body copy, metadata, inactive nav descriptions |
| Muted Ink | `text-zinc-500` | `#71717a` | Table headers, secondary timestamps |
| Primary Action Accent | `bg-blue-600` | `#2563eb` | Primary CTA buttons only |
| Rescued / Semantic | `border-emerald-700 text-emerald-800` | `#047857` / `#065f46` | Outlined status pill for rescued outcomes |
| Escalated / Warning | `border-amber-700 text-amber-800` | `#b45309` / `#92400e` | Outlined status pill for escalated threads |
| RTO / Danger | `border-rose-700 text-rose-800` | `#be123c` / `#9f1239` | Outlined status pill for RTO outcomes |

## 3. Typography
- **UI & Data Sans:** `Inter` (`--font-inter` via `next/font/google`), fallback to system sans-serif stack. Used strictly across the entire layout—including KPI cards, dollar/rupee amounts, token ledgers, AWBs, pincodes, model identifiers, and codes.
- **Tabular Numerals:** `tabular-nums` applied to every KPI metric, rate percentage, attempt count, table count, AWB, pincode, and cost figure.

## 4. Layout & Navigation
- **Shell:** Fixed `w-60` left sidebar on `lg+`, slide-over drawer on mobile, sticky header (`min-h-16`) with title, subtitle, Refresh, and Launch Simulator actions. Brand title is **NDR-RP** with subtitle **Rescue Operations**.
- **Single-Page Tab State:** Root page manages `dashboard`, `shipments`, `analytics`, `simulator`, and `demo` without route splitting.
- **Shipments Split:** `lg:col-span-7` filterable table + `lg:col-span-5` conversation inspector.
- **Charts:** Interactive `Recharts` horizontal bar charts inside Analytics for Brand, Brand RTO Trends, NDR Reason, and Language distributions.

## 5. Browser Surface & Accessibility
- Selection themed to monochrome (`#18181b` bg, `#ffffff` text).
- Visible focus rings (`1.5px solid #a1a1aa` / `focus:ring-2 focus:ring-zinc-200`).
- Minimal `6px` hairline scrollbars.
- Skip-to-content link in `OpsShell`.
- `prefers-reduced-motion: reduce` disables transitions and animations.
- ≥4.5:1 contrast on body and placeholder text.

## 6. Policy Invariants Preserved in UI
- Text-only customer simulator with explicit non-text attachment test (`IMAGE` → `"Please reply in text"`, 0 AI tokens).
- **No "Talk to human" button** anywhere in the customer simulator.
- Structured address update form checks pincode serviceability before TMS writes.
- Hackathon demo admin credentials prefilled via `NEXT_PUBLIC_DEMO_ADMIN_EMAIL` / `NEXT_PUBLIC_DEMO_ADMIN_PASSWORD`.
