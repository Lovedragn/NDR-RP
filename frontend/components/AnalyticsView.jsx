"use client";

export default function AnalyticsView({ analytics }) {
  const total = analytics?.totalNdrs ?? 0;
  const rescued = analytics?.rescuedCount ?? 0;
  const rto = analytics?.rtoCount ?? 0;
  const optOut = analytics?.optOutCount ?? 0;
  const rescueRate = Number(analytics?.rescuedRatePercent ?? 0);
  const totalCostUsd = Number(analytics?.totalAiCostUsd ?? 0);
  const totalCostInr = Number(analytics?.totalAiCostInr ?? 0);
  const costPerRescueUsd = Number(analytics?.costPerRescueUsd ?? 0);
  const costPerRescueInr = Number(analytics?.costPerRescueInr ?? 0);
  const totalAiCalls = analytics?.totalAiCalls ?? 0;

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-xl font-semibold tracking-tight text-slate-900">
          Analytics &amp; Token Ledger
        </h1>
        <p className="mt-1 text-sm text-slate-600">
          Rescued shipment conversion, distribution across brands/reasons/languages, and exact USD/INR AI token spend.
        </p>
      </div>

      {/* Rescued Shipment rate summary */}
      <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-panel">
        <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
          <div>
            <div className="text-xs font-medium text-slate-500">
              Rescued Shipment Rate
            </div>
            <div className="tabular mt-1 text-3xl font-semibold tracking-tight text-slate-900">
              {rescueRate}%
            </div>
          </div>
          <div className="tabular flex flex-wrap gap-4 text-xs">
            <OutcomeStat label="Total NDRs" value={total} dot="bg-slate-400" />
            <OutcomeStat label="Rescued" value={rescued} dot="bg-emerald-600" />
            <OutcomeStat label="RTO" value={rto} dot="bg-rose-500" />
            <OutcomeStat label="Opt-Out" value={optOut} dot="bg-slate-600" />
          </div>
        </div>

        <div className="mt-4 h-2.5 w-full overflow-hidden rounded-full bg-slate-100">
          <div
            className="h-full rounded-full bg-emerald-600 transition-all duration-300"
            style={{ width: `${Math.min(100, Math.max(0, rescueRate))}%` }}
            role="progressbar"
            aria-valuenow={rescueRate}
            aria-valuemin={0}
            aria-valuemax={100}
            aria-label="Rescued shipment rate"
          />
        </div>
      </div>

      {/* Distribution breakdowns */}
      <div className="grid gap-4 md:grid-cols-3">
        <DistributionCard
          title="By Brand"
          data={analytics?.byBrand}
          emptyText="No brand data recorded yet."
        />
        <DistributionCard
          title="By NDR Reason"
          data={analytics?.byReason}
          emptyText="No reason data recorded yet."
        />
        <DistributionCard
          title="By Language"
          data={analytics?.byLanguage}
          emptyText="No language data recorded yet."
          uppercaseKeys
        />
      </div>

      {/* Exact token cost ledger */}
      <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-panel">
        <h2 className="text-sm font-semibold text-slate-900">
          Exact AI Token Cost Ledger (ADR 0003)
        </h2>
        <p className="mt-1 text-xs text-slate-500">
          Computed strictly from reported model token counts stored in <code className="font-mono text-slate-700">ai_usage_logs</code>. Zero mock or flat per-rescue prices.
        </p>

        <div className="mt-4 grid gap-4 sm:grid-cols-3">
          <div className="rounded-lg border border-slate-200 bg-slate-50 px-4 py-3">
            <div className="text-[11px] font-medium text-slate-500">Total Spend (USD / INR)</div>
            <div className="tabular mt-1 font-mono text-sm font-semibold text-slate-900">
              ${totalCostUsd.toFixed(8)}
            </div>
            <div className="tabular mt-0.5 font-mono text-xs text-slate-600">
              ₹{totalCostInr.toFixed(4)}
            </div>
          </div>

          <div className="rounded-lg border border-slate-200 bg-slate-50 px-4 py-3">
            <div className="text-[11px] font-medium text-slate-500">Cost per Rescued Shipment</div>
            <div className="tabular mt-1 font-mono text-sm font-semibold text-slate-900">
              ${costPerRescueUsd.toFixed(6)}
            </div>
            <div className="tabular mt-0.5 font-mono text-xs text-slate-600">
              ₹{costPerRescueInr.toFixed(4)}
            </div>
          </div>

          <div className="rounded-lg border border-slate-200 bg-slate-50 px-4 py-3">
            <div className="text-[11px] font-medium text-slate-500">Logged AI Calls</div>
            <div className="tabular mt-1 font-mono text-sm font-semibold text-slate-900">
              {totalAiCalls}
            </div>
            <div className="mt-0.5 text-xs text-slate-600">
              Decision 2 + Flash-Lite
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}

function OutcomeStat({ label, value, dot }) {
  return (
    <div className="flex items-center gap-1.5 text-slate-600">
      <span className={`h-2 w-2 rounded-full ${dot}`} aria-hidden="true" />
      <span>{label}:</span>
      <span className="font-semibold text-slate-900">{value}</span>
    </div>
  );
}

function DistributionCard({ title, data, emptyText, uppercaseKeys }) {
  const entries = Object.entries(data || {}).sort((a, b) => Number(b[1]) - Number(a[1]));
  const maxVal = entries.reduce((m, [, v]) => Math.max(m, Number(v) || 0), 0);

  return (
    <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-panel">
      <h3 className="text-xs font-semibold text-slate-900">{title}</h3>
      <div className="mt-3 space-y-2.5 text-xs">
        {entries.length === 0 && (
          <p className="py-4 text-center text-slate-400">{emptyText}</p>
        )}
        {entries.map(([key, rawVal]) => {
          const val = Number(rawVal) || 0;
          const pct = maxVal > 0 ? (val / maxVal) * 100 : 0;
          return (
            <div key={key} className="space-y-1">
              <div className="flex items-center justify-between gap-2">
                <span
                  className={`truncate font-medium text-slate-700 ${
                    uppercaseKeys ? "uppercase" : ""
                  }`}
                >
                  {key}
                </span>
                <span className="tabular font-mono text-[11px] font-semibold text-slate-900">
                  {val}
                </span>
              </div>
              <div className="h-1.5 w-full overflow-hidden rounded-full bg-slate-100">
                <div
                  className="h-full rounded-full bg-emerald-600/80"
                  style={{ width: `${pct}%` }}
                />
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}
