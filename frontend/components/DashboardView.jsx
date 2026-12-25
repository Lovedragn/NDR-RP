"use client";

import { ShieldAlert, ShieldCheck } from "lucide-react";
import { Button, StatusPill } from "./ui";

const LANG_LABELS = {
  en: "English",
  hi: "हिन्दी",
  hinglish: "Hinglish",
  ta: "தமிழ்"
};

function formatLangLabel(code) {
  if (!code) return "Unknown";
  return LANG_LABELS[code.toLowerCase()] || code.toUpperCase();
}

export default function DashboardView({
  analytics,
  shipments = [],
  queueSnapshot = null,
  onNavigate,
  onOpenShipment
}) {
  const total = analytics?.totalNdrs ?? 0;
  const reached = analytics?.reached ?? 0;
  const contacted = analytics?.contacted ?? 0;
  const rescued = analytics?.rescuedCount ?? 0;
  const rto = analytics?.rtoCount ?? 0;
  const optOut = analytics?.optOutCount ?? 0;
  const rescueRate = Number(analytics?.rescuedRatePercent ?? 0);
  const costPerRescueUsd = Number(analytics?.costPerRescueUsd ?? 0);
  const costPerRescueInr = Number(analytics?.costPerRescueInr ?? 0);
  const totalAiCalls = analytics?.totalAiCalls ?? 0;

  const escalatedShipments = shipments.filter(
    (s) => s.status === "ESCALATED"
  );

  const languageEntries = Object.entries(analytics?.byLanguage || {})
    .map(([lang, raw]) => {
      const count =
        raw !== null && typeof raw === "object"
          ? Number(raw.count ?? raw.value ?? 0)
          : Number(raw) || 0;
      const pct = total > 0 ? Math.round((count / total) * 100) : 0;
      return { lang, label: formatLangLabel(lang), count, pct };
    })
    .sort((a, b) => b.count - a.count);

  const langMaxTotal =
    languageEntries.reduce((acc, item) => acc + item.count, 0) || total || 1;

  const activeQueueItems = queueSnapshot?.activeItems || [];
  const queueCount =
    (queueSnapshot?.counts?.QUEUED ?? 0) +
    (queueSnapshot?.counts?.PROCESSING ?? 0);
  const topQueuedItems = activeQueueItems.slice(0, 5);
  const intakePaused = Boolean(queueSnapshot?.paused);

  return (
    <div className="space-y-6">
      {/* Hairline-divided 4-column KPI strip */}
      <section
        aria-label="Key rescue metrics"
        className="grid grid-cols-1 divide-y divide-zinc-200 overflow-hidden rounded-md border border-zinc-200 bg-white sm:grid-cols-2 sm:divide-x lg:grid-cols-4 lg:divide-y-0"
      >
        <StripStat
          label="Total NDR shipments"
          value={total}
          detail={`${contacted} contacted · ${reached} reached`}
        />
        <StripStat
          label="Rescued shipments"
          value={rescued}
          detail={`${rescueRate}% rescue rate`}
          tone="text-emerald-800"
        />
        <StripStat
          label="Real cost / rescue"
          value={`$${costPerRescueUsd.toFixed(6)}`}
          detail={`₹${costPerRescueInr.toFixed(4)} · ${totalAiCalls} AI calls`}
        />
        <StripStat
          label="Escalated to human"
          value={escalatedShipments.length}
          detail={`${rto} RTO · ${optOut} opted out`}
          tone={escalatedShipments.length > 0 ? "text-rose-700" : "text-zinc-950"}
        />
      </section>

      {/* Two-column asymmetric row (~2:1 split) — Recent NDR conversations table intentionally skipped */}
      <div className="grid gap-6 lg:grid-cols-12">
        {/* Left: Priority escalation queue */}
        <section className="overflow-hidden rounded-md border border-zinc-200 bg-white lg:col-span-8">
          <div className="flex items-center justify-between border-b border-zinc-200 px-5 py-3.5">
            <h2 className="text-sm font-semibold text-zinc-950">
              Priority escalation queue
            </h2>
            <button
              type="button"
              onClick={() => onNavigate("shipments")}
              className="text-xs font-medium text-blue-600 hover:text-blue-700 hover:underline"
            >
              View all shipments
            </button>
          </div>

          {escalatedShipments.length > 0 ? (
            <div className="divide-y divide-zinc-200">
              {escalatedShipments.map((s) => (
                <div
                  key={s.id || s.awb}
                  className="flex flex-wrap items-center justify-between gap-4 px-5 py-4 transition-colors hover:bg-zinc-50"
                >
                  <div className="flex min-w-0 items-start gap-3">
                    <div className="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded border border-rose-200 bg-rose-50 text-rose-600">
                      <ShieldAlert className="h-4 w-4" aria-hidden="true" />
                    </div>
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="font-mono-data text-sm font-semibold text-zinc-950">
                          {s.awb}
                        </span>
                        <span className="text-xs text-zinc-600">
                          {s.brandName}
                        </span>
                        <StatusPill className="border-zinc-200 bg-white text-zinc-700">
                          {formatLangLabel(s.preferredLanguage)}
                        </StatusPill>
                      </div>
                      <p className="mt-1 text-xs text-zinc-500">
                        {s.reasonCode} · Attempt {s.attemptNo} · Status:{" "}
                        <span className="font-semibold text-rose-700">
                          ESCALATED
                        </span>
                      </p>
                    </div>
                  </div>
                  <Button
                    size="sm"
                    variant="danger"
                    onClick={() =>
                      onOpenShipment
                        ? onOpenShipment(s.awb)
                        : onNavigate("shipments")
                    }
                    className="shrink-0"
                  >
                    Take over
                  </Button>
                </div>
              ))}
            </div>
          ) : (
            <div className="flex flex-col items-center justify-center px-6 py-12 text-center">
              <div className="flex h-9 w-9 items-center justify-center rounded border border-emerald-200 bg-emerald-50 text-emerald-700">
                <ShieldCheck className="h-4 w-4" aria-hidden="true" />
              </div>
              <p className="mt-3 text-sm font-medium text-zinc-950">
                No active escalations
              </p>
              <p className="mt-1 max-w-sm text-xs text-zinc-500">
                All active NDR threads are currently handled by automated policy gates and Dual Gemini routing.
              </p>
              <Button
                size="sm"
                variant="secondary"
                onClick={() => onNavigate("demo")}
                className="mt-4"
              >
                Trigger sandbox NDR
              </Button>
            </div>
          )}
        </section>

        {/* Right: Language distribution progress bars */}
        <section className="overflow-hidden rounded-md border border-zinc-200 bg-white lg:col-span-4">
          <div className="border-b border-zinc-200 px-5 py-3.5">
            <h2 className="text-sm font-semibold text-zinc-950">
              Language distribution
            </h2>
            <p className="mt-0.5 text-xs text-zinc-500">
              Preferred script across active and resolved threads
            </p>
          </div>
          <div className="space-y-4 p-5">
            {languageEntries.length > 0 ? (
              languageEntries.map((item) => {
                const widthPct = Math.round((item.count / langMaxTotal) * 100);
                return (
                  <div key={item.lang} className="space-y-1.5">
                    <div className="flex items-center justify-between text-xs">
                      <span className="font-medium text-zinc-800">
                        {item.label}
                      </span>
                      <span className="tabular-nums text-zinc-500">
                        {item.count} ({widthPct}%)
                      </span>
                    </div>
                    <div className="h-1.5 w-full overflow-hidden bg-zinc-100">
                      <div
                        className="h-full bg-blue-600"
                        style={{ width: `${widthPct}%` }}
                      />
                    </div>
                  </div>
                );
              })
            ) : (
              <p className="py-6 text-center text-xs text-zinc-500">
                No language usage recorded yet.
              </p>
            )}
          </div>
        </section>
      </div>

      {/* Compact Queued NDRs summary card */}
      <section className="overflow-hidden rounded-md border border-zinc-200 bg-white">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-zinc-200 px-5 py-3.5">
          <div className="flex items-center gap-2.5">
            <h2 className="text-sm font-semibold text-zinc-950">Queued NDRs</h2>
            <StatusPill className="border-zinc-200 bg-zinc-50 text-zinc-700 tabular-nums">
              {queueCount} active
            </StatusPill>
            {intakePaused && (
              <StatusPill className="border-amber-200 bg-amber-50 text-amber-800">
                PAUSED
              </StatusPill>
            )}
          </div>
          <button
            type="button"
            onClick={() => onNavigate("live")}
            className="text-xs font-medium text-blue-600 hover:text-blue-700 hover:underline"
          >
            Open Live Agent
          </button>
        </div>

        {topQueuedItems.length > 0 ? (
          <div className="divide-y divide-zinc-200">
            {topQueuedItems.map((item) => (
              <div
                key={item.id}
                className="flex flex-wrap items-center justify-between gap-3 px-5 py-3 text-xs hover:bg-zinc-50"
              >
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-mono-data font-semibold text-zinc-950">
                    {item.awb}
                  </span>
                  <span className="text-zinc-600">
                    {item.brandCode || "DEFAULT"}
                  </span>
                  <span className="text-zinc-500">
                    Attempt {item.attemptNo} · {item.reasonCode || "CUSTOMER_UNAVAILABLE"}
                  </span>
                </div>
                <StatusPill
                  className={
                    item.status === "PROCESSING"
                      ? "border-blue-200 bg-blue-50 text-blue-700"
                      : "border-zinc-200 bg-zinc-50 text-zinc-700"
                  }
                >
                  {item.status}
                </StatusPill>
              </div>
            ))}
          </div>
        ) : (
          <p className="px-5 py-6 text-center text-xs text-zinc-500">
            No NDRs currently queued in PostgreSQL.
          </p>
        )}
      </section>
    </div>
  );
}

function StripStat({ label, value, detail, tone = "text-zinc-950" }) {
  return (
    <div className="p-5">
      <p className="text-xs font-medium text-zinc-500">{label}</p>
      <p
        className={`tabular-nums mt-1.5 text-2xl font-semibold tracking-tight ${tone}`}
      >
        {value}
      </p>
      <p className="mt-1 text-xs text-zinc-500 tabular-nums">{detail}</p>
    </div>
  );
}
