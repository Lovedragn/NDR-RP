"use client";

import { BrandRescueChart, DistributionBarChart } from "./Charts";
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle
} from "@/components/ui/card";
import { Progress } from "@/components/ui/progress";
import { formatDisplayCost, getCurrencyMeta } from "../lib/preferences";

export default function AnalyticsView({ analytics, currency = "INR" }) {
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

  const reasonData = analytics?.reasonBreakdown || [];
  const languageData = analytics?.languageBreakdown || [];
  const brandRows = analytics?.brandPerformance || [];

  return (
    <div className="space-y-6">
      {/* Hairline-divided KPI strip */}
      <section
        aria-label="Conversion summary"
        className="grid grid-cols-1 divide-y divide-zinc-200 overflow-hidden rounded-md border border-zinc-200 bg-white sm:grid-cols-2 sm:divide-x lg:grid-cols-4 lg:divide-y-0"
      >
        <Stat
          title="Rescue rate"
          value={`${rescueRate}%`}
          detail={`${rescued} rescued of ${total} NDRs`}
          tone="text-blue-600"
        />
        <Stat
          title="Median resolution"
          value={`${medianResolutionSec}s`}
          detail={`Avg ${avgResolutionSec}s`}
        />
        <Stat
          title="Cost per rescue"
          value={formatDisplayCost(costPerRescueUsd, costPerRescueInr, currency)}
          detail={`Per rescued shipment (${currency})`}
        />
        <Stat
          title="RTO / Opt-Out"
          value={`${rto} / ${optOut}`}
          detail="Irreversible returns vs STOP"
          tone={rto > 0 ? "text-emerald-700" : "text-zinc-950"}
        />
      </section>

      {/* 2-col horizontal distribution charts (matches localhost:3001) */}
      <div className="grid gap-6 lg:grid-cols-2">
        <ChartPanel
          title="NDR reason distribution"
          subtitle="Count of failed COD shipments by failure category"
        >
          <DistributionBarChart data={reasonData} barColor="hsl(var(--chart-1))" />
        </ChartPanel>

        <ChartPanel
          title="Language distribution"
          subtitle="Preferred script across active and resolved threads"
        >
          <DistributionBarChart data={languageData} barColor="hsl(var(--chart-2))" />
        </ChartPanel>
      </div>

      {/* Full-width grouped Brand NDR vs rescue volume chart */}
      <ChartPanel
        title="Brand NDR vs rescue volume"
        subtitle="Side-by-side comparison of total NDR, rescued shipments, and confirmed RTO"
      >
        <BrandRescueChart rows={brandRows} />
      </ChartPanel>

      {/* Brand-level performance table with inline thin emerald progress bar */}
      <section className="overflow-hidden rounded-md border border-zinc-200 bg-white">
        <div className="border-b border-zinc-200 px-5 py-3.5">
          <h2 className="text-sm font-semibold text-zinc-950">
            Brand-level performance
          </h2>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full min-w-[600px] text-left text-[13px]">
            <thead className="border-b border-zinc-200 bg-white text-[11px] font-medium uppercase tracking-wider text-zinc-500">
              <tr>
                <th className="px-5 py-3">Brand</th>
                <th className="px-5 py-3 text-right">Total NDR</th>
                <th className="px-5 py-3 text-right">Rescued</th>
                <th className="px-5 py-3 text-right">RTO confirmed</th>
                <th className="px-5 py-3">Rescue rate</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-zinc-200">
              {brandRows.map((row) => (
                <tr key={row.brand} className="hover:bg-zinc-50">
                  <td className="px-5 py-3 font-medium text-zinc-950">
                    {row.brand}
                  </td>
                  <td className="tabular-nums px-5 py-3 text-right text-zinc-700">
                    {row.totalNdr}
                  </td>
                  <td className="tabular-nums px-5 py-3 text-right font-medium text-emerald-700">
                    {row.rescued}
                  </td>
                  <td className="tabular-nums px-5 py-3 text-right text-rose-700">
                    {row.rtoConfirmed}
                  </td>
                  <td className="px-5 py-3">
                    <div className="flex items-center gap-3">
                      <Progress
                        value={row.rescueRate}
                        className="h-1.5 w-32 bg-zinc-100 [&>div]:bg-emerald-600"
                      />
                      <span className="tabular-nums text-xs font-medium text-zinc-700">
                        {row.rescueRate}%
                      </span>
                    </div>
                  </td>
                </tr>
              ))}
              {brandRows.length === 0 && (
                <tr>
                  <td colSpan={5} className="px-5 py-8 text-center text-xs text-zinc-500">
                    No brand performance data recorded yet.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </section>

      {/* Exact AI Token Cost Ledger (ADR 0003) */}
      <section className="overflow-hidden rounded-md border border-zinc-200 bg-white">
        <div className="border-b border-zinc-200 px-5 py-4">
          <h2 className="text-sm font-semibold text-zinc-950">
            Exact AI Token Cost Ledger (ADR 0003)
          </h2>
          <p className="mt-0.5 text-xs text-zinc-600">
            Computed strictly from reported model token counts stored in{" "}
            <span className="font-medium text-zinc-900">ai_usage_logs</span>. Zero mock or flat per-rescue prices.
          </p>
        </div>

        <div className="grid grid-cols-1 divide-y divide-zinc-200 border-b border-zinc-200 sm:grid-cols-3 sm:divide-x sm:divide-y-0">
          <div className="px-5 py-4">
            <p className="text-xs font-medium text-zinc-600">
              Total spend ({currency})
            </p>
            <p className="font-mono-data mt-1 text-base font-semibold text-zinc-950">
              {formatDisplayCost(totalCostUsd, totalCostInr, currency)}
            </p>
            <p className="mt-0.5 text-xs text-zinc-500">
              Converted from reported token counts
            </p>
          </div>
          <div className="px-5 py-4">
            <p className="text-xs font-medium text-zinc-600">
              Cost per Rescued Shipment ({currency})
            </p>
            <p className="font-mono-data mt-1 text-base font-semibold text-zinc-950">
              {formatDisplayCost(costPerRescueUsd, costPerRescueInr, currency)}
            </p>
            <p className="mt-0.5 text-xs text-zinc-500">
              Total spend divided by rescued count
            </p>
          </div>
          <div className="px-5 py-4">
            <p className="text-xs font-medium text-zinc-600">Logged AI calls</p>
            <p className="font-mono-data mt-1 text-base font-semibold text-zinc-950">
              {totalAiCalls}
            </p>
            <p className="mt-0.5 text-xs text-zinc-600">Decision 2 + Flash-Lite</p>
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full min-w-[440px] text-left text-[13px]">
            <thead className="border-b border-zinc-200 bg-white text-[11px] font-medium uppercase tracking-wider text-zinc-500">
              <tr>
                <th className="px-5 py-3">Model</th>
                <th className="px-5 py-3 text-right">Calls</th>
                <th className="px-5 py-3 text-right">
                  Cost ({getCurrencyMeta(currency).code})
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-zinc-200">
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
                  <tr key={model} className="hover:bg-zinc-50">
                    <td className="px-5 py-3 font-medium text-zinc-950">
                      {model}
                    </td>
                    <td className="px-5 py-3 text-right text-zinc-700 tabular-nums">
                      {calls}
                    </td>
                    <td className="font-mono-data px-5 py-3 text-right text-zinc-950">
                      {formatDisplayCost(usd, inr, currency)}
                    </td>
                  </tr>
                );
              })}
              {modelEntries.length === 0 && (
                <tr>
                  <td colSpan={3} className="px-5 py-8 text-center text-xs text-zinc-500">
                    No per-model usage recorded yet.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}

function Stat({ title, value, detail, tone = "text-zinc-950" }) {
  return (
    <div className="p-5">
      <p className="text-xs font-medium text-zinc-500">{title}</p>
      <p className={`tabular-nums mt-1.5 text-2xl font-semibold tracking-tight ${tone}`}>
        {value}
      </p>
      <p className="mt-1 text-xs text-zinc-500 tabular-nums">{detail}</p>
    </div>
  );
}

function ChartPanel({ title, subtitle, children }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle>{title}</CardTitle>
        <CardDescription>{subtitle}</CardDescription>
      </CardHeader>
      <CardContent>{children}</CardContent>
    </Card>
  );
}
