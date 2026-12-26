# ADR 0004: Pure-White Monochrome Hairline UI Redesign

## Status
Accepted

## Context
The original `NDR-RP` frontend used a light-slate canvas (`#f8fafc`), emerald-green brand accents, rounded pill chrome, subtle shadows, a top navigation bar, CSS progress bars for analytics, and a separate WhatsApp-themed Customer Chat Simulator (`#075e54` header, `#efeae2` canvas, `#d9fdd3` bubbles).

During design review against the `NDR-RIO-PIPELINE-AGENT` reference console, we chose to align the entire interface around a pure-white background with thin black/dark-hairline borders, zero drop shadows, a fixed left sidebar shell (`OpsShell`), interactive `Recharts` charts, and `Inter` + `JetBrains Mono` typography.

## Decision
1. Replace the light-slate/emerald palette and top navigation bar with a unified pure-white (`#ffffff`) + thin dark hairline (`#18181b` / `#09090b`) Operate-mode design system across every screen.
2. Unify the Customer Chat Simulator into the same monochrome hairline aesthetic instead of maintaining a separate WhatsApp color palette.
3. Retain single-page tab state inside the root page rather than splitting views into separate Next.js App Router routes.
4. Keep every backend API contract, ADR 0003 exact token ledger, and policy invariant unchanged (text-only attachment gate, pincode check before address update writes, STOP Opt-Out, and zero "Talk to human" buttons).

## Trade-Offs
- **Lost WhatsApp visual familiarity in simulator:** Customers chatting on WhatsApp recognize green/beige bubbles. We traded that familiarity for a single coherent, distraction-free architectural console where ops triage and simulation share one visual language.
- **Kept single-page tab state:** Deep-linking directly to `/ops/conversations/[id]` is not supported yet, in exchange for zero routing/auth regression risk during the visual redesign.

## Consequences
- All frontend styling, tokens, and `DESIGN.md` now enforce pure white + thin dark hairlines with zero shadows.
- `recharts` is used for interactive distribution charts on Analytics.
- `HeaderNav.jsx` is superseded by `OpsShell.jsx` (health polling preserved inside the sidebar footer).
