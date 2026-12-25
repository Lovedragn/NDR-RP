"use client";

import { useState } from "react";
import {
  Activity,
  BarChart3,
  FlaskConical,
  LayoutDashboard,
  LogOut,
  Menu,
  MessageSquareText,
  PackageSearch,
  ShieldCheck,
  X
} from "lucide-react";

const NAV_ITEMS = [
  { id: "dashboard", label: "Overview", icon: LayoutDashboard },
  { id: "live", label: "Live Agent", icon: Activity },
  { id: "shipments", label: "Shipments", icon: PackageSearch },
  { id: "analytics", label: "Analytics", icon: BarChart3 },
  { id: "simulator", label: "Chat Simulator", icon: MessageSquareText },
  { id: "demo", label: "Demo Panel", icon: FlaskConical }
];

export default function OpsShell({
  activeTab,
  onSelectTab,
  onLogout,
  title,
  subtitle,
  actions,
  children
}) {
  const [mobileOpen, setMobileOpen] = useState(false);

  function handleNav(tabId) {
    onSelectTab(tabId);
    setMobileOpen(false);
  }

  const sidebarContent = (
    <>
      <div className="flex h-16 items-center justify-between border-b border-zinc-200 px-5">
        <button
          type="button"
          onClick={() => handleNav("dashboard")}
          className="flex items-center gap-2.5 text-left"
        >
          <div className="flex h-7 w-7 items-center justify-center rounded border border-zinc-950 bg-zinc-950 text-white">
            <ShieldCheck className="h-4 w-4" aria-hidden="true" />
          </div>
          <div className="leading-tight">
            <p className="text-sm font-semibold tracking-tight text-zinc-950">
              Dellivery NDR
            </p>
            <p className="text-[11px] text-zinc-500">Rescue Operations</p>
          </div>
        </button>
        <button
          type="button"
          onClick={() => setMobileOpen(false)}
          aria-label="Close navigation menu"
          className="rounded-md border border-zinc-200 p-1.5 text-zinc-700 hover:border-zinc-300 hover:bg-zinc-50 lg:hidden"
        >
          <X className="h-4 w-4" aria-hidden="true" />
        </button>
      </div>

      <nav aria-label="Primary navigation" className="flex-1 space-y-1 p-3">
        {NAV_ITEMS.map(({ id, label, icon: Icon }) => {
          const active = activeTab === id;
          return (
            <button
              key={id}
              type="button"
              onClick={() => handleNav(id)}
              aria-current={active ? "page" : undefined}
              className={`flex w-full items-center gap-2.5 rounded-md border px-3 py-2 text-left text-sm transition-colors duration-150 ${
                active
                  ? "border-zinc-200 bg-zinc-50 font-medium text-zinc-950"
                  : "border-transparent font-normal text-zinc-600 hover:bg-zinc-50 hover:text-zinc-950"
              }`}
            >
              <Icon
                className={`h-4 w-4 shrink-0 ${active ? "text-zinc-950" : "text-zinc-400"}`}
                aria-hidden="true"
              />
              {label}
            </button>
          );
        })}
      </nav>

      <div className="px-3 pb-3">
        <div className="space-y-2 rounded-md border border-zinc-200 bg-white p-3 text-xs">
          <div className="flex items-center justify-between">
            <span className="text-zinc-500">TMS mode</span>
            <span className="inline-flex items-center gap-1.5 font-medium text-zinc-900">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-600" aria-hidden="true" />
              LIVE
            </span>
          </div>
          <div className="flex items-center justify-between">
            <span className="text-zinc-500">AI router</span>
            <span className="font-medium text-zinc-900">Dual Gemini</span>
          </div>
        </div>
      </div>

      <div className="border-t border-zinc-200 p-4">
        <div className="flex items-center justify-between gap-2">
          <div className="min-w-0">
            <p className="truncate text-xs font-medium text-zinc-950">Ops Lead Admin</p>
            <p className="truncate text-[11px] text-zinc-500">Admin</p>
          </div>
          <button
            type="button"
            onClick={onLogout}
            aria-label="Sign out"
            title="Sign out"
            className="rounded-md border border-zinc-200 p-2 text-zinc-700 transition-colors hover:border-zinc-300 hover:bg-zinc-50 hover:text-zinc-950"
          >
            <LogOut className="h-4 w-4" aria-hidden="true" />
          </button>
        </div>
      </div>
    </>
  );

  return (
    <div className="min-h-screen bg-white text-zinc-950">
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:fixed focus:left-4 focus:top-4 focus:z-50 focus:rounded-md focus:bg-zinc-950 focus:px-3 focus:py-2 focus:text-sm focus:font-medium focus:text-white"
      >
        Skip to content
      </a>

      {/* Desktop hairline sidebar */}
      <aside className="fixed inset-y-0 left-0 z-20 hidden w-60 flex-col border-r border-zinc-200 bg-white lg:flex">
        {sidebarContent}
      </aside>

      {/* Mobile slide-over drawer */}
      {mobileOpen && (
        <div className="fixed inset-0 z-40 lg:hidden">
          <div
            className="fixed inset-0 bg-zinc-950/25"
            onClick={() => setMobileOpen(false)}
            aria-hidden="true"
          />
          <aside className="fixed inset-y-0 left-0 flex w-64 flex-col border-r border-zinc-200 bg-white">
            {sidebarContent}
          </aside>
        </div>
      )}

      <div className="flex min-h-screen flex-col lg:pl-60">
        <header className="sticky top-0 z-10 flex min-h-16 flex-wrap items-center justify-between gap-3 border-b border-zinc-200 bg-white px-4 py-3 sm:px-6 lg:px-8">
          <div className="flex min-w-0 items-center gap-3">
            <button
              type="button"
              onClick={() => setMobileOpen(true)}
              aria-label="Open navigation menu"
              className="inline-flex h-9 w-9 items-center justify-center rounded-md border border-zinc-200 bg-white text-zinc-900 hover:bg-zinc-50 lg:hidden"
            >
              <Menu className="h-4 w-4" aria-hidden="true" />
            </button>
            <div className="min-w-0">
              <h1 className="truncate text-lg font-semibold tracking-[-0.02em] text-zinc-950">
                {title}
              </h1>
              {subtitle && (
                <p className="truncate text-xs text-zinc-600">{subtitle}</p>
              )}
            </div>
          </div>
          {actions && (
            <div className="flex flex-wrap items-center gap-2">{actions}</div>
          )}
        </header>

        <main
          id="main-content"
          className="mx-auto w-full max-w-[1440px] flex-1 px-4 py-6 sm:px-6 lg:px-8"
        >
          {children}
        </main>
      </div>
    </div>
  );
}
