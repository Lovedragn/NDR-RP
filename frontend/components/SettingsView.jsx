"use client";

import {
  Cpu,
  Eye,
  EyeOff,
  Globe,
  LogOut,
  Pause,
  Play,
  ShieldCheck
} from "lucide-react";
import { COUNTRY_OPTIONS, CURRENCY_OPTIONS } from "../lib/preferences";
import { Button, StatusPill } from "./ui";

export default function SettingsView({
  adminEmail,
  preferences,
  onUpdatePreferences,
  queueSnapshot,
  pauseBusy,
  onTogglePause,
  onLogout
}) {
  const paused = Boolean(queueSnapshot?.paused);
  const workerThreads = queueSnapshot?.workerThreads ?? 2;
  const showInspector = Boolean(preferences?.showRoutingInspector ?? true);

  function handleCountryChange(e) {
    const nextCountry = e.target.value;
    const match = COUNTRY_OPTIONS.find((c) => c.code === nextCountry);
    onUpdatePreferences({
      ...preferences,
      country: nextCountry,
      currency: match ? match.defaultCurrency : preferences.currency
    });
  }

  function handleCurrencyChange(e) {
    onUpdatePreferences({
      ...preferences,
      currency: e.target.value
    });
  }

  function handleToggleInspector() {
    onUpdatePreferences({
      ...preferences,
      showRoutingInspector: !showInspector
    });
  }

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      {/* Intake & Queue Control */}
      <section className="overflow-hidden rounded-md border border-zinc-200 bg-white">
        <div className="border-b border-zinc-200 px-5 py-3.5">
          <h2 className="text-sm font-semibold text-zinc-950">
            NDR intake control
          </h2>
          <p className="mt-0.5 text-xs text-zinc-500">
            Pause or resume automated TMS polling and PostgreSQL queue workers.
          </p>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-4 px-5 py-4">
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

          <Button
            variant={paused ? "success" : "secondary"}
            size="sm"
            onClick={onTogglePause}
            disabled={pauseBusy}
          >
            {paused ? (
              <>
                <Play className="h-3.5 w-3.5" aria-hidden="true" />
                Resume intake
              </>
            ) : (
              <>
                <Pause className="h-3.5 w-3.5" aria-hidden="true" />
                Pause intake
              </>
            )}
          </Button>
        </div>
      </section>

      {/* Chat Simulator Preferences */}
      <section className="overflow-hidden rounded-md border border-zinc-200 bg-white">
        <div className="border-b border-zinc-200 px-5 py-3.5">
          <h2 className="text-sm font-semibold text-zinc-950">
            Chat Simulator layout
          </h2>
          <p className="mt-0.5 text-xs text-zinc-500">
            Show or hide the Routing Inspector side panel inside Chat Simulator.
          </p>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-3">
            <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-md border border-zinc-200 bg-zinc-50 text-zinc-700">
              {showInspector ? (
                <Eye className="h-4 w-4" aria-hidden="true" />
              ) : (
                <EyeOff className="h-4 w-4" aria-hidden="true" />
              )}
            </div>
            <div>
              <p className="text-sm font-medium text-zinc-950">
                Routing inspector panel
              </p>
              <p className="text-xs text-zinc-500">
                Currently{" "}
                <span className="font-medium text-zinc-800">
                  {showInspector ? "visible" : "hidden"}
                </span>{" "}
                in Chat Simulator
              </p>
            </div>
          </div>

          <Button
            variant={showInspector ? "secondary" : "primary"}
            size="sm"
            onClick={handleToggleInspector}
            aria-pressed={showInspector}
          >
            {showInspector ? (
              <>
                <EyeOff className="h-3.5 w-3.5" aria-hidden="true" />
                Hide inspector
              </>
            ) : (
              <>
                <Eye className="h-3.5 w-3.5" aria-hidden="true" />
                Show inspector
              </>
            )}
          </Button>
        </div>
      </section>

      {/* Country & Currency */}
      <section className="overflow-hidden rounded-md border border-zinc-200 bg-white">
        <div className="border-b border-zinc-200 px-5 py-3.5">
          <div className="flex items-center gap-2">
            <Globe className="h-4 w-4 text-zinc-500" aria-hidden="true" />
            <h2 className="text-sm font-semibold text-zinc-950">
              Country &amp; currency
            </h2>
          </div>
          <p className="mt-0.5 text-xs text-zinc-500">
            Choose display region and currency for Overview, Analytics, and Shipment cost views.
          </p>
        </div>

        <div className="grid grid-cols-1 gap-4 px-5 py-4 sm:grid-cols-2">
          <div className="space-y-1.5">
            <label
              htmlFor="settings-country"
              className="block text-xs font-medium text-zinc-700"
            >
              Country
            </label>
            <select
              id="settings-country"
              value={preferences?.country || "IN"}
              onChange={handleCountryChange}
              className="h-9 w-full rounded-md border border-zinc-200 bg-white px-3 text-xs text-zinc-950 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
            >
              {COUNTRY_OPTIONS.map((c) => (
                <option key={c.code} value={c.code}>
                  {c.label} ({c.code})
                </option>
              ))}
            </select>
          </div>

          <div className="space-y-1.5">
            <label
              htmlFor="settings-currency"
              className="block text-xs font-medium text-zinc-700"
            >
              Currency
            </label>
            <select
              id="settings-currency"
              value={preferences?.currency || "INR"}
              onChange={handleCurrencyChange}
              className="h-9 w-full rounded-md border border-zinc-200 bg-white px-3 text-xs text-zinc-950 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
            >
              {CURRENCY_OPTIONS.map((c) => (
                <option key={c.code} value={c.code}>
                  {c.label}
                </option>
              ))}
            </select>
          </div>
        </div>
        <div className="border-t border-zinc-100 bg-zinc-50 px-5 py-2.5 text-[11px] text-zinc-500">
          Base token ledger in <span className="font-mono-data text-zinc-700">ai_usage_logs</span> remains exact USD (ADR 0003). INR values use the backend USD-to-INR rate.
        </div>
      </section>

      {/* Session / Logout */}
      <section className="overflow-hidden rounded-md border border-zinc-200 bg-white">
        <div className="border-b border-zinc-200 px-5 py-3.5">
          <h2 className="text-sm font-semibold text-zinc-950">
            Session &amp; account
          </h2>
          <p className="mt-0.5 text-xs text-zinc-500">
            Manage your active ops dashboard session.
          </p>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-3">
            <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-md border border-zinc-200 bg-zinc-50 text-zinc-700">
              <ShieldCheck className="h-4 w-4" aria-hidden="true" />
            </div>
            <div>
              <p className="text-sm font-medium text-zinc-950">
                Ops Lead Admin
              </p>
              <p className="text-xs text-zinc-500">
                {adminEmail || "Authenticated admin session"}
              </p>
            </div>
          </div>

          <Button variant="danger" size="sm" onClick={onLogout}>
            <LogOut className="h-3.5 w-3.5" aria-hidden="true" />
            Sign out
          </Button>
        </div>
      </section>
    </div>
  );
}
