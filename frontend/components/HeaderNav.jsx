"use client";

import { useEffect, useState } from "react";
import {
  BarChart3,
  Database,
  FlaskConical,
  LayoutDashboard,
  LogOut,
  MessageSquare,
  Package,
  ShieldCheck
} from "lucide-react";
import { fetchHealth } from "../lib/api";

const TABS = [
  { id: "dashboard", label: "Dashboard", icon: LayoutDashboard },
  { id: "analytics", label: "Analytics", icon: BarChart3 },
  { id: "shipments", label: "Shipments", icon: Package },
  { id: "simulator", label: "Chat Simulator", icon: MessageSquare },
  { id: "demo", label: "Demo Panel", icon: FlaskConical }
];

function getHealthSummary(health, error) {
  if (error) {
    return {
      tone: "offline",
      dot: "bg-rose-500",
      pill: "border-rose-200 bg-rose-50 text-rose-700",
      label: "Offline",
      title: `Backend unreachable: ${error}`
    };
  }
  if (!health) {
    return {
      tone: "loading",
      dot: "bg-slate-400",
      pill: "border-slate-200 bg-slate-50 text-slate-600",
      label: "Checking…",
      title: "Checking backend, database, and Redis health"
    };
  }

  const apiUp = String(health.status || "").toUpperCase() === "UP";
  const dbRaw = health.dbStatus ?? health.databaseStatus ?? health.dbPing ?? health.database;
  const dbUp =
    dbRaw === undefined || dbRaw === null
      ? apiUp
      : dbRaw === true || ["UP", "OK", "HEALTHY"].includes(String(dbRaw).toUpperCase());

  const redisEnabled = health.redisEnabled !== false;
  const redisPing = health.redisPing;
  const redisUp =
    !redisEnabled
      ? null
      : redisPing === true ||
        String(redisPing || "").toUpperCase().includes("PONG") ||
        String(redisPing || "").toUpperCase() === "UP";

  const dbText = dbUp ? "DB UP" : "DB ERR";
  const redisText = !redisEnabled ? "Redis Off" : redisUp ? "Redis UP" : "Redis ERR";

  const allGood = apiUp && dbUp && (redisUp === true || !redisEnabled);
  const dot = !apiUp || !dbUp ? "bg-rose-500" : allGood ? "bg-emerald-500" : "bg-amber-500";
  const pill =
    !apiUp || !dbUp
      ? "border-rose-200 bg-rose-50 text-rose-700"
      : allGood
        ? "border-emerald-200 bg-emerald-50 text-emerald-800"
        : "border-amber-200 bg-amber-50 text-amber-800";

  return {
    tone: allGood ? "ok" : "warn",
    dot,
    pill,
    label: `${dbText} · ${redisText}`,
    title: `Backend: ${health.status || "UNKNOWN"} | ${dbText} | ${redisText}${
      redisPing ? ` (${redisPing})` : ""
    }`
  };
}

export default function HeaderNav({ activeTab, onSelectTab, onLogout }) {
  const [health, setHealth] = useState(null);
  const [healthError, setHealthError] = useState("");

  useEffect(() => {
    let active = true;

    async function check() {
      try {
        const data = await fetchHealth();
        if (!active) return;
        setHealth(data);
        setHealthError("");
      } catch (err) {
        if (!active) return;
        setHealth(null);
        setHealthError(err?.message || "Unavailable");
      }
    }

    check();
    const timer = setInterval(check, 30000);
    return () => {
      active = false;
      clearInterval(timer);
    };
  }, []);

  const status = getHealthSummary(health, healthError);

  return (
    <header className="sticky top-0 z-20 border-b border-slate-200 bg-white">
      <div className="mx-auto flex max-w-7xl items-center justify-between gap-4 px-4 py-2.5 sm:px-6">
        <div className="flex shrink-0 items-center gap-2.5">
          <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-emerald-600 text-white">
            <ShieldCheck className="h-[18px] w-[18px]" />
          </div>
          <div className="leading-tight">
            <div className="text-sm font-semibold tracking-tight text-slate-900">
              Dellivery NDR Rescue
            </div>
            <div className="hidden text-[11px] text-slate-500 sm:block">
              Dual Gemini AI · Java Policy Gates · Token Ledger
            </div>
          </div>
        </div>

        <nav
          aria-label="Primary navigation"
          className="flex items-center gap-1 overflow-x-auto"
        >
          {TABS.map((tab) => {
            const Icon = tab.icon;
            const active = activeTab === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                onClick={() => onSelectTab(tab.id)}
                aria-current={active ? "page" : undefined}
                className={`focus-ring flex shrink-0 items-center gap-1.5 rounded-lg px-2.5 py-1.5 text-xs font-medium transition duration-150 ${
                  active
                    ? "bg-emerald-50 text-emerald-800"
                    : "text-slate-600 hover:bg-slate-100 hover:text-slate-900"
                }`}
              >
                <Icon className={`h-3.5 w-3.5 ${active ? "text-emerald-700" : "text-slate-500"}`} />
                <span className="hidden md:inline">{tab.label}</span>
              </button>
            );
          })}

          <div className="mx-1.5 h-5 w-px bg-slate-200" aria-hidden="true" />

          <div
            role="status"
            title={status.title}
            className={`hidden shrink-0 items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px] font-medium lg:flex ${status.pill}`}
          >
            <span className={`h-1.5 w-1.5 rounded-full ${status.dot}`} aria-hidden="true" />
            <Database className="h-3 w-3 opacity-80" aria-hidden="true" />
            <span>{status.label}</span>
          </div>

          <button
            type="button"
            onClick={onLogout}
            className="focus-ring flex shrink-0 items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-600 transition duration-150 hover:bg-slate-50 hover:text-slate-900"
          >
            <LogOut className="h-3.5 w-3.5" />
            <span className="hidden sm:inline">Logout</span>
          </button>
        </nav>
      </div>
    </header>
  );
}
