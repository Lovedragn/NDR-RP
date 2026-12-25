"use client";

export default function AnalyticsView({ analytics }) {
  const total = analytics?.totalNdrs ?? 0;
  const rescued = analytics?.rescuedCount ?? 0;
  const rto = analytics?.rtoCount ?? 0;
  const optOut = analytics?.optOutCount ?? 0;
  const rescueRate = Number(analytics?.rescuedRatePercent ?? 0);
  const avgResolutionSec = Number(analytics?.averageResolutionSeconds ?? 0);
  const medianResolutionSec = Number(analytics?.medianResolutionSeconds ?? 0);
  const totalCostUsd = Number(analytics?.totalAiCostUsd ?? 0);
  const totalCostInr = Number(analytics?.totalAiCostInr ?? 0);
  const costPerRescueUsd = Number(analytics?.costPerRescueUsd ?? 0);
  const costPerRescueInr = Number(analytics?.costPerRescueInr ?? 0);
  const totalAiCalls = analytics?.totalAiCalls ?? 0;
  const modelEntries = Object.entries(analytics?.byModel || {});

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
            <div className="tabular mt-1 text-2xl font-semibold tracking-tight text-slate-900">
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

        <div className="mt-4 flex flex-wrap gap-6 border-t border-slate-100 pt-3 text-xs text-slate-600">
          <div className="tabular">
            <span className="text-slate-500">Average resolution time:</span>{" "}
            <span className="font-semibold text-slate-900">{avgResolutionSec}s</span>
          </div>
          <div className="tabular">
            <span className="text-slate-500">Median resolution time:</span>{" "}
            <span className="font-semibold text-slate-900">{medianResolutionSec}s</span>
          </div>
        </div>
      </div>

      {/* Distribution breakdowns */}
      <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-4">
        <DistributionCard
          title="By Brand"
          data={analytics?.byBrand}
          emptyText="No brand data recorded yet."
        />
        <DistributionCard
          title="Brand RTO Trends"
          data={analytics?.rtoByBrand}
          emptyText="No brand RTO data recorded yet."
          barColor="bg-rose-500/80"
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
            <div className="tabular mt-1 text-sm font-semibold text-slate-900">
              {totalAiCalls}
            </div>
            <div className="mt-0.5 text-xs text-slate-600">
              Decision 2 + Flash-Lite
            </div>
          </div>
        </div>

        {/* Per-model breakdown */}
        <div className="mt-4 border-t border-slate-100 pt-4">
          <h3 className="text-xs font-semibold text-slate-900">
            Per-Model Token Cost Breakdown
          </h3>
          {modelEntries.length === 0 ? (
            <p className="mt-2 text-xs text-slate-500">
              No per-model usage recorded yet.
            </p>
          ) : (
            <div className="mt-2 overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead>
                  <tr className="border-b border-slate-200 text-[11px] font-medium text-slate-500">
                    <th className="py-2 pr-4">Model</th>
                    <th className="py-2 pr-4 text-right">Calls</th>
                    <th className="py-2 pr-4 text-right">Cost (USD)</th>
                    <th className="py-2 text-right">Cost (INR)</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {modelEntries.map(([model, raw]) => {
                    const isObj = raw !== null && typeof raw === "object";
                    const calls = isObj ? Number(raw.calls ?? raw.count ?? 0) : 0;
                    const usd = isObj
                      ? Number(raw.costUsd ?? raw.totalCostUsd ?? 0)
                      : Number(raw) || 0;
                    const inr = isObj
                      ? Number(raw.costInr ?? raw.totalCostInr ?? 0)
                      : 0;
                    return (
                      <tr key={model}>
                        <td className="py-2 pr-4 font-mono text-[11px] font-medium text-slate-800">
                          {model}
                        </td>
                        <td className="tabular py-2 pr-4 text-right text-slate-600">
                          {calls}
                        </td>
                        <td className="tabular py-2 pr-4 text-right font-mono text-slate-900">
                          ${usd.toFixed(8)}
                        </td>
                        <td className="tabular py-2 text-right font-mono text-slate-600">
                          ₹{inr.toFixed(4)}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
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

function DistributionCard({ title, data, emptyText, uppercaseKeys, barColor = "bg-emerald-600/80" }) {
  const entries = Object.entries(data || {})
    .map(([key, rawVal]) => {
      if (rawVal !== null && typeof rawVal === "object") {
        const val = Number(rawVal.rtoCount ?? rawVal.count ?? rawVal.value ?? 0);
        const rate = rawVal.rtoRatePercent;
        const label =
          rate !== undefined && rate !== null ? `${val} (${rate}%)` : String(val);
        return [key, val, label];
      }
      const val = Number(rawVal) || 0;
      return [key, val, String(val)];
    })
    .sort((a, b) => b[1] - a[1]);
  const maxVal = entries.reduce((m, [, v]) => Math.max(m, v), 0);

  return (
    <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-panel">
      <h3 className="text-xs font-semibold text-slate-900">{title}</h3>
      <div className="mt-3 space-y-2.5 text-xs">
        {entries.length === 0 && (
          <p className="py-4 text-center text-slate-500">{emptyText}</p>
        )}
        {entries.map(([key, val, label]) => {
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
                <span className="tabular text-[11px] font-semibold text-slate-900">
                  {label}
                </span>
              </div>
              <div className="h-1.5 w-full overflow-hidden rounded-full bg-slate-100">
                <div
                  className={`h-full rounded-full ${barColor}`}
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
