"use client";

import {
  BarChart3,
  FlaskConical,
  LayoutDashboard,
  LogOut,
  MessageSquare,
  Package,
  ShieldCheck
} from "lucide-react";

const TABS = [
  { id: "dashboard", label: "Dashboard", icon: LayoutDashboard },
  { id: "analytics", label: "Analytics", icon: BarChart3 },
  { id: "shipments", label: "Shipments", icon: Package },
  { id: "simulator", label: "Chat Simulator", icon: MessageSquare },
  { id: "demo", label: "Demo Panel", icon: FlaskConical }
];

export default function HeaderNav({ activeTab, onSelectTab, onLogout }) {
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
