"use client";

import { useEffect, useRef, useState } from "react";
import {
  AlertTriangle,
  CheckCircle2,
  Cpu,
  RefreshCw,
  Settings
} from "lucide-react";
import {
  Area,
  AreaChart,
  CartesianGrid,
  XAxis,
  YAxis
} from "recharts";
import {
  ChartContainer,
  ChartTooltip,
  ChartTooltipContent
} from "@/components/ui/chart";
import { apiFetch, getAuthHeaders } from "../lib/api";
import { Button, StatusPill } from "./ui";

const TELEMETRY_CHART_CONFIG = {
  ram: {
    label: "RAM %",
    color: "hsl(var(--chart-2))"
  },
  cpu: {
    label: "CPU %",
    color: "hsl(var(--chart-1))"
  }
};

const DEMO_TELEMETRY_SERIES = [
  { t: "00s", cpu: 18, ram: 42 },
  { t: "10s", cpu: 24, ram: 43 },
  { t: "20s", cpu: 21, ram: 44 },
  { t: "30s", cpu: 32, ram: 46 },
  { t: "40s", cpu: 27, ram: 45 },
  { t: "50s", cpu: 22, ram: 44 }
];

const EXIT_ANIMATION_MS = 450;
const SYNC_COOLDOWN_SECONDS = 10;
const POLL_INTERVAL_MS = 1500;

function statusPillClass(status) {
  switch (status) {
    case "PROCESSING":
      return "border-blue-200 bg-blue-50 text-blue-700";
    case "SENT":
      return "border-emerald-200 bg-emerald-50 text-emerald-700";
    case "FAILED":
      return "border-rose-200 bg-rose-50 text-rose-700";
    default:
      return "border-zinc-200 bg-zinc-50 text-zinc-700";
  }
}

export default function LiveAgentView({
  token,
  initialSnapshot,
  onSnapshotUpdate,
  onNotify,
  onOpenSettings
}) {
  const [snapshot, setSnapshot] = useState(initialSnapshot || null);
  const [exitingItems, setExitingItems] = useState([]);
  const [syncBusy, setSyncBusy] = useState(false);
  const [cooldownSec, setCooldownSec] = useState(0);

  const prevActiveRef = useRef(new Map());
  const exitTimersRef = useRef([]);
  const mountedRef = useRef(true);
  const snapshotSeqRef = useRef(0);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      exitTimersRef.current.forEach((t) => clearTimeout(t));
    };
  }, []);

  function applySnapshot(data) {
    if (!data || !mountedRef.current) return;
    const nextActive = data.activeItems || [];
    const nextActiveIds = new Set(nextActive.map((item) => item.id));
    const sentIds = new Set(data.recentSentIds || []);

    const newlySent = [];
    prevActiveRef.current.forEach((prevItem, id) => {
      if (!nextActiveIds.has(id) && sentIds.has(id)) {
        newlySent.push({ ...prevItem, status: "SENT", _exiting: true });
      }
    });

    if (newlySent.length > 0) {
      setExitingItems((prev) => {
        const seen = new Set(prev.map((x) => x.id));
        const additions = newlySent.filter((x) => !seen.has(x.id));
        return additions.length ? [...additions, ...prev] : prev;
      });

      const removeIds = new Set(newlySent.map((x) => x.id));
      const timer = setTimeout(() => {
        if (mountedRef.current) {
          setExitingItems((prev) =>
            prev.filter((item) => !removeIds.has(item.id))
          );
        }
      }, EXIT_ANIMATION_MS);
      exitTimersRef.current.push(timer);
    }

    const nextMap = new Map();
    nextActive.forEach((item) => nextMap.set(item.id, item));
    prevActiveRef.current = nextMap;

    setSnapshot(data);
    if (onSnapshotUpdate) onSnapshotUpdate(data);
  }

  useEffect(() => {
    if (initialSnapshot && !snapshot) {
      setSnapshot(initialSnapshot);
    }
  }, [initialSnapshot, snapshot]);

  useEffect(() => {
    if (cooldownSec <= 0) return;
    const timer = setTimeout(() => {
      setCooldownSec((c) => Math.max(0, c - 1));
    }, 1000);
    return () => clearTimeout(timer);
  }, [cooldownSec]);

  useEffect(() => {
    if (!token) return;
    let cancelled = false;

    async function poll() {
      const seqAtStart = snapshotSeqRef.current;
      try {
        const data = await apiFetch("/v1/ops/queue", {
          headers: getAuthHeaders(token)
        });
        if (cancelled || seqAtStart !== snapshotSeqRef.current) return;
        applySnapshot(data);
      } catch (err) {
        if (!cancelled && err.status !== 401 && onNotify) {
          onNotify(err.message || "Failed to refresh queue snapshot");
        }
      }
    }

    poll();
    const interval = setInterval(poll, POLL_INTERVAL_MS);
    return () => {
      cancelled = true;
      clearInterval(interval);
    };
  }, [token]);

  async function handleManualSync() {
    if (!token || syncBusy || cooldownSec > 0) return;
    setSyncBusy(true);
    setCooldownSec(SYNC_COOLDOWN_SECONDS);
    try {
      const res = await apiFetch("/v1/ops/queue/sync", {
        method: "POST",
        headers: getAuthHeaders(token)
      });
      if (onNotify) {
        onNotify(
          `Synced TMS feed: ${res?.enqueued ?? 0} queued, ${res?.duplicates ?? 0} duplicate(s)`
        );
      }
      const snap = await apiFetch("/v1/ops/queue", {
        headers: getAuthHeaders(token)
      });
      applySnapshot(snap);
    } catch (err) {
      if (onNotify) onNotify(err.message || "TMS sync failed");
    } finally {
      setSyncBusy(false);
    }
  }

  const paused = Boolean(snapshot?.paused);
  const workerThreads = snapshot?.workerThreads ?? 2;
  const counts = snapshot?.counts || {};
  const queuedCount = counts.QUEUED ?? 0;
  const processingCount = counts.PROCESSING ?? 0;
  const sentCount = counts.SENT ?? 0;
  const failedCount = counts.FAILED ?? 0;
  const failedItems = snapshot?.failedItems || [];

  const activeItems = snapshot?.activeItems || [];
  const activeIds = new Set(activeItems.map((i) => i.id));
  const visibleRows = [
    ...activeItems,
    ...exitingItems.filter((i) => !activeIds.has(i.id))
  ];

  return (
    <div className="space-y-6">
      {/* Controls bar */}
      <section className="flex flex-wrap items-center justify-between gap-3 rounded-md border border-zinc-200 bg-white px-5 py-3.5">
        <div className="flex flex-wrap items-center gap-2.5">
          <StatusPill
            className={
              paused
                ? "border-amber-200 bg-amber-50 text-amber-800"
                : "border-emerald-200 bg-emerald-50 text-emerald-800"
            }
          >
            <span
              className={`mr-1.5 inline-block h-1.5 w-1.5 rounded-full ${
                paused ? "bg-amber-600" : "bg-emerald-600"
              }`}
              aria-hidden="true"
            />
            {paused ? "PAUSED" : "RUNNING"}
          </StatusPill>
          <StatusPill className="border-zinc-200 bg-zinc-50 text-zinc-700">
            <Cpu className="mr-1 h-3 w-3 text-zinc-500" aria-hidden="true" />
            {workerThreads} virtual threads
          </StatusPill>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {onOpenSettings && (
            <Button
              variant="secondary"
              size="sm"
              onClick={onOpenSettings}
            >
              <Settings className="h-3.5 w-3.5" aria-hidden="true" />
              Intake settings
            </Button>
          )}
          <Button
            variant="primary"
            size="sm"
            onClick={handleManualSync}
            disabled={syncBusy || cooldownSec > 0}
          >
            <RefreshCw
              className={`h-3.5 w-3.5 ${syncBusy ? "animate-spin" : ""}`}
              aria-hidden="true"
            />
            {cooldownSec > 0 ? `Sync in ${cooldownSec}s` : "Sync TMS feed"}
          </Button>
        </div>
      </section>

      {/* Queue KPI strip */}
      <section
        aria-label="Queue counters"
        className="grid grid-cols-2 divide-y divide-zinc-200 overflow-hidden rounded-md border border-zinc-200 bg-white sm:grid-cols-4 sm:divide-x sm:divide-y-0"
      >
        <QueueStat label="Queued" value={queuedCount} detail="Waiting for worker" />
        <QueueStat
          label="Processing"
          value={processingCount}
          detail="Claimed via SKIP LOCKED"
          tone={processingCount > 0 ? "text-blue-600" : "text-zinc-950"}
        />
        <QueueStat
          label="Starter sent"
          value={sentCount}
          detail="Completed dispatches"
          tone="text-emerald-700"
        />
        <QueueStat
          label="Failed"
          value={failedCount}
          detail="After 3 retries"
          tone={failedCount > 0 ? "text-rose-700" : "text-zinc-950"}
        />
      </section>

      <div className="grid gap-6 lg:grid-cols-12">
        {/* Live queue table */}
        <section className="overflow-hidden rounded-md border border-zinc-200 bg-white lg:col-span-8">
          <div className="flex items-center justify-between border-b border-zinc-200 px-5 py-3.5">
            <div>
              <h2 className="text-sm font-semibold text-zinc-950">
                PostgreSQL NDR queue
              </h2>
              <p className="mt-0.5 text-xs text-zinc-500">
                Completed items slide right and clear once their Starter Message is dispatched.
              </p>
            </div>
            <span className="tabular-nums text-xs font-medium text-zinc-500">
              {visibleRows.length} active
            </span>
          </div>

          {visibleRows.length > 0 ? (
            <div className="divide-y divide-zinc-200 overflow-x-hidden">
              {visibleRows.map((item) => (
                <div
                  key={item.id}
                  className={`flex flex-wrap items-center justify-between gap-3 px-5 py-3.5 transition-colors hover:bg-zinc-50 ${
                    item._exiting ? "queue-exit-slide-right" : ""
                  }`}
                >
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-mono-data text-sm font-semibold text-zinc-950">
                        {item.awb}
                      </span>
                      <span className="text-xs text-zinc-600">
                        {item.brandCode || "DEFAULT"}
                      </span>
                      <StatusPill className="border-zinc-200 bg-white text-zinc-600">
                        {item.source}
                      </StatusPill>
                    </div>
                    <p className="mt-1 text-xs text-zinc-500">
                      {item.reasonCode || "OTHERS_REASON"} · Attempt {item.attemptNo}
                    </p>
                  </div>

                  <StatusPill className={statusPillClass(item.status)}>
                    {item.status === "SENT" && (
                      <CheckCircle2 className="mr-1 h-3 w-3" aria-hidden="true" />
                    )}
                    {item.status}
                  </StatusPill>
                </div>
              ))}
            </div>
          ) : (
            <div className="flex flex-col items-center justify-center px-6 py-12 text-center">
              <div className="flex h-9 w-9 items-center justify-center rounded border border-emerald-200 bg-emerald-50 text-emerald-700">
                <CheckCircle2 className="h-4 w-4" aria-hidden="true" />
              </div>
              <p className="mt-3 text-sm font-medium text-zinc-950">
                Queue is empty
              </p>
              {paused && (
                <p className="mt-1 max-w-sm text-xs text-zinc-500">
                  Intake is paused. Click Sync TMS feed to queue new NDRs or Resume intake to drain.
                </p>
              )}
            </div>
          )}
        </section>

        {/* Demo telemetry CPU & RAM workload chart */}
        <section className="rounded-md border border-zinc-200 bg-white p-5 lg:col-span-4">
          <div>
            <h2 className="text-sm font-semibold text-zinc-950">
              CPU &amp; RAM workload
            </h2>
            <p className="mt-0.5 text-xs text-zinc-500">
              Static placeholder resource curve
            </p>
          </div>

          <div className="mt-3 flex items-center gap-4 text-xs">
            <span className="inline-flex items-center gap-1.5 text-zinc-700">
              <span className="h-2 w-2 rounded-full bg-blue-600" aria-hidden="true" />
              CPU: <strong className="tabular-nums text-zinc-950">22%</strong>
            </span>
            <span className="inline-flex items-center gap-1.5 text-zinc-700">
              <span className="h-2 w-2 rounded-full bg-emerald-600" aria-hidden="true" />
              RAM: <strong className="tabular-nums text-zinc-950">44%</strong>
            </span>
          </div>

          <ChartContainer
            config={TELEMETRY_CHART_CONFIG}
            className="mt-4 aspect-auto h-44 w-full"
          >
            <AreaChart
              accessibilityLayer
              data={DEMO_TELEMETRY_SERIES}
              margin={{ top: 6, right: 6, left: -24, bottom: 0 }}
            >
              <CartesianGrid strokeDasharray="3 3" vertical={false} />
              <XAxis
                dataKey="t"
                tickLine={false}
                axisLine={false}
                tick={{ fontSize: 10 }}
              />
              <YAxis
                domain={[0, 100]}
                tickLine={false}
                axisLine={false}
                tick={{ fontSize: 10 }}
              />
              <ChartTooltip content={<ChartTooltipContent indicator="dot" />} />
              <Area
                type="monotone"
                dataKey="ram"
                stroke="var(--color-ram)"
                fill="var(--color-ram)"
                fillOpacity={0.12}
                strokeWidth={2}
              />
              <Area
                type="monotone"
                dataKey="cpu"
                stroke="var(--color-cpu)"
                fill="var(--color-cpu)"
                fillOpacity={0.12}
                strokeWidth={2}
              />
            </AreaChart>
          </ChartContainer>
        </section>
      </div>

      {/* Failed items (only when present) */}
      {failedItems.length > 0 && (
        <section className="overflow-hidden rounded-md border border-rose-200 bg-white">
          <div className="flex items-center gap-2 border-b border-rose-200 bg-rose-50/50 px-5 py-3">
            <AlertTriangle className="h-4 w-4 text-rose-600" aria-hidden="true" />
            <h2 className="text-sm font-semibold text-rose-900">
              Recent failed queue items ({failedItems.length})
            </h2>
          </div>
          <div className="divide-y divide-zinc-200">
            {failedItems.map((item) => (
              <div
                key={item.id}
                className="flex flex-wrap items-center justify-between gap-3 px-5 py-3"
              >
                <div className="min-w-0">
                  <p className="font-mono-data text-xs font-semibold text-zinc-950">
                    {item.awb}{" "}
                    <span className="font-sans font-normal text-zinc-500">
                      · {item.brandCode} · retries {item.retryCount}
                    </span>
                  </p>
                  <p className="mt-0.5 truncate text-xs text-rose-700">
                    {item.lastError || "Unknown worker error"}
                  </p>
                </div>
                <StatusPill className={statusPillClass("FAILED")}>
                  FAILED
                </StatusPill>
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}

function QueueStat({ label, value, detail, tone = "text-zinc-950" }) {
  return (
    <div className="p-4 sm:p-5">
      <p className="text-xs font-medium text-zinc-500">{label}</p>
      <p className={`tabular-nums mt-1 text-2xl font-semibold tracking-tight ${tone}`}>
        {value}
      </p>
      <p className="mt-0.5 text-xs text-zinc-500">{detail}</p>
    </div>
  );
}
