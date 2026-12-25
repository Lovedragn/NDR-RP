"use client";

import {
  Activity,
  ArrowRight,
  CheckCircle2,
  FlaskConical,
  MessageSquare,
  Package,
  ShieldCheck,
  Sparkles
} from "lucide-react";

export default function DashboardView({ analytics, onNavigate }) {
  const total = analytics?.totalNdrs ?? 0;
  const reached = analytics?.reached ?? 0;
  const contacted = analytics?.contacted ?? 0;
  const rescued = analytics?.rescuedCount ?? 0;
  const rto = analytics?.rtoCount ?? 0;
  const optOut = analytics?.optOutCount ?? 0;
  const rescueRate = Number(analytics?.rescuedRatePercent ?? 0);
  const medianSec = analytics?.medianResolutionSeconds ?? 0;
  const costPerRescueUsd = Number(analytics?.costPerRescueUsd ?? 0);
  const costPerRescueInr = Number(analytics?.costPerRescueInr ?? 0);
  const totalAiCalls = analytics?.totalAiCalls ?? 0;

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-xl font-semibold tracking-tight text-slate-900">
            Operations Overview
          </h1>
          <p className="mt-1 text-sm text-slate-600">
            Live summary of Cash-on-Delivery NDR outreach, outcomes, and real token spend.
          </p>
        </div>
        <button
          type="button"
          onClick={() => onNavigate("analytics")}
          className="focus-ring inline-flex items-center gap-1.5 self-start rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 transition hover:bg-slate-50 sm:self-auto"
        >
          Open Analytics
          <ArrowRight className="h-3.5 w-3.5" />
        </button>
      </div>

      {/* Primary KPI strip */}
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <MetricTile
          label="Total NDRs"
          value={total}
          sub={`${reached} reached · ${contacted} contacted`}
          icon={Package}
        />
        <MetricTile
          label="Rescue Rate"
          value={`${rescueRate}%`}
          sub={`${rescued} rescued · ${rto} RTO`}
          icon={CheckCircle2}
          highlight
        />
        <MetricTile
          label="Median Resolution"
          value={`${medianSec}s`}
          sub={`${optOut} opt-outs`}
          icon={Activity}
        />
        <MetricTile
          label="Real Cost / Rescue"
          value={`$${costPerRescueUsd.toFixed(6)}`}
          sub={`₹${costPerRescueInr.toFixed(4)} · ${totalAiCalls} AI calls`}
          icon={Sparkles}
          mono
        />
      </div>

      {/* Action rail & policy posture */}
      <div className="grid gap-4 lg:grid-cols-12">
        <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-panel lg:col-span-7">
          <h2 className="text-sm font-semibold text-slate-900">
            Quick Workflows
          </h2>
          <p className="mt-1 text-xs text-slate-500">
            Jump directly into active triage, customer simulation, or sandbox NDR creation.
          </p>
          <div className="mt-4 divide-y divide-slate-100 border-t border-slate-100">
            <QuickRow
              icon={Package}
              title="Review Shipments & Conversations"
              desc="Filter by brand, reason, status, language, or date and inspect masked threads."
              actionLabel="Open Shipments"
              onClick={() => onNavigate("shipments")}
            />
            <QuickRow
              icon={MessageSquare}
              title="Test Customer Chat Simulator"
              desc="Verify text-only gate, pincode checks, multilingual replies, and STOP opt-out."
              actionLabel="Open Simulator"
              onClick={() => onNavigate("simulator")}
            />
            <QuickRow
              icon={FlaskConical}
              title="Trigger Sandbox NDR"
              desc="Create a live test shipment (attempt 6 exercises zero-AI auto-RTO)."
              actionLabel="Open Demo Panel"
              onClick={() => onNavigate("demo")}
            />
          </div>
        </div>

        <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-panel lg:col-span-5">
          <div className="flex items-center gap-2">
            <ShieldCheck className="h-4 w-4 text-emerald-600" />
            <h2 className="text-sm font-semibold text-slate-900">
              Active Policy Gates
            </h2>
          </div>
          <ul className="mt-4 space-y-2.5 text-xs text-slate-600">
            <PolicyItem label="Text-Only Gate" value="Non-text → 0 AI tokens" />
            <PolicyItem label="Explicit STOP" value="Immediate opt-out & block" />
            <PolicyItem label="Max Attempts" value="Attempt > 5 → Auto-RTO" />
            <PolicyItem label="Pincode Serviceability" value="Checked before TMS write" />
            <PolicyItem label="Confirmation Gate" value="Required before all writes" />
            <PolicyItem label="Customer Human Button" value="Disabled (policy rule)" />
          </ul>
        </div>
      </div>
    </div>
  );
}

function MetricTile({ label, value, sub, icon: Icon, highlight, mono }) {
  return (
    <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-panel">
      <div className="flex items-center justify-between text-xs font-medium text-slate-500">
        <span>{label}</span>
        <Icon className={`h-4 w-4 ${highlight ? "text-emerald-600" : "text-slate-400"}`} />
      </div>
      <div
        className={`tabular mt-2 text-2xl font-semibold tracking-tight text-slate-900 ${
          mono ? "font-mono text-xl" : ""
        }`}
      >
        {value}
      </div>
      <div className="tabular mt-1 text-xs text-slate-500">{sub}</div>
    </div>
  );
}

function QuickRow({ icon: Icon, title, desc, actionLabel, onClick }) {
  return (
    <div className="flex items-center justify-between gap-4 py-3.5 first:pt-3 last:pb-0">
      <div className="flex items-start gap-3">
        <div className="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-slate-100 text-slate-600">
          <Icon className="h-4 w-4" />
        </div>
        <div>
          <div className="text-xs font-semibold text-slate-900">{title}</div>
          <div className="mt-0.5 text-xs text-slate-500">{desc}</div>
        </div>
      </div>
      <button
        type="button"
        onClick={onClick}
        className="focus-ring shrink-0 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-700 transition hover:bg-slate-50"
      >
        {actionLabel}
      </button>
    </div>
  );
}

function PolicyItem({ label, value }) {
  return (
    <li className="flex items-center justify-between gap-3 border-b border-slate-100 pb-2 last:border-b-0 last:pb-0">
      <span className="font-medium text-slate-800">{label}</span>
      <span className="text-right text-slate-500">{value}</span>
    </li>
  );
}
