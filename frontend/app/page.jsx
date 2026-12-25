"use client";

import { useEffect, useState } from "react";
import {
  Activity,
  BarChart3,
  CheckCircle2,
  FlaskConical,
  LogOut,
  MessageSquare,
  Package,
  Paperclip,
  Send,
  ShieldAlert,
  ShieldCheck,
  Sparkles,
  UserCheck
} from "lucide-react";
import {
  DEMO_ADMIN_EMAIL,
  DEMO_ADMIN_PASSWORD,
  apiFetch,
  getAuthHeaders
} from "../lib/api";

const TABS = [
  { id: "dashboard", label: "Dashboard & Analytics", icon: BarChart3 },
  { id: "shipments", label: "Shipments & Conversations", icon: Package },
  { id: "simulator", label: "Customer Chat Simulator", icon: MessageSquare },
  { id: "demo", label: "Admin Demo Panel", icon: FlaskConical }
];

const STATUS_BADGE = {
  RESOLVED: "bg-emerald-100 text-emerald-800 border-emerald-200",
  RESCUED_REATTEMPT: "bg-emerald-100 text-emerald-800 border-emerald-200",
  RESCUED_ADDRESS_UPDATE: "bg-emerald-100 text-emerald-800 border-emerald-200",
  RESCUED_PREPAID_SWITCH: "bg-emerald-100 text-emerald-800 border-emerald-200",
  OPTED_OUT: "bg-slate-200 text-slate-800 border-slate-300",
  ESCALATED: "bg-amber-100 text-amber-800 border-amber-200",
  RTO_INITIATED: "bg-rose-100 text-rose-800 border-rose-200",
  RTO_CONFIRMED: "bg-rose-100 text-rose-800 border-rose-200",
  WAITING_FOR_CONFIRMATION: "bg-sky-100 text-sky-800 border-sky-200",
  WAITING_FOR_CUSTOMER: "bg-indigo-100 text-indigo-800 border-indigo-200"
};

export default function HomePage() {
  const [token, setToken] = useState("");
  const [adminEmail, setAdminEmail] = useState(DEMO_ADMIN_EMAIL);
  const [adminPassword, setAdminPassword] = useState(DEMO_ADMIN_PASSWORD);
  const [loginError, setLoginError] = useState("");
  const [activeTab, setActiveTab] = useState("dashboard");

  const [analytics, setAnalytics] = useState(null);
  const [shipments, setShipments] = useState([]);
  const [filters, setFilters] = useState({ brand: "", reason: "", status: "", language: "", date: "" });
  const [selectedAwb, setSelectedAwb] = useState("");
  const [detail, setDetail] = useState(null);
  const [manualReply, setManualReply] = useState("");
  const [toast, setToast] = useState("");

  // Customer simulator state
  const [simAwb, setSimAwb] = useState("");
  const [simState, setSimState] = useState(null);
  const [simInput, setSimInput] = useState("");
  const [showAddrForm, setShowAddrForm] = useState(false);
  const [addrForm, setAddrForm] = useState({ line1: "", landmark: "", city: "", pincode: "" });

  // Admin Demo Panel state
  const [demoForm, setDemoForm] = useState({
    brandCode: "WAKEFIT",
    reasonCode: "CUSTOMER_UNAVAILABLE",
    courierRemark: "Customer did not answer call",
    attemptNo: 1,
    preferredLanguage: "en",
    pincode: "560034",
    customerName: "Aarav Sharma",
    customerPhone: "9876543210"
  });

  useEffect(() => {
    const saved = window.localStorage.getItem("ndr_admin_token");
    if (saved) setToken(saved);
  }, []);

  useEffect(() => {
    if (token) {
      refreshOps();
    }
  }, [token]);

  function notify(msg) {
    setToast(msg);
    setTimeout(() => setToast(""), 3500);
  }

  async function handleLogin(e) {
    e.preventDefault();
    setLoginError("");
    try {
      const data = await apiFetch("/v1/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email: adminEmail, password: adminPassword })
      });
      setToken(data.token);
      window.localStorage.setItem("ndr_admin_token", data.token);
    } catch (err) {
      setLoginError(err.message || "Login failed");
    }
  }

  function logout() {
    setToken("");
    window.localStorage.removeItem("ndr_admin_token");
  }

  async function refreshOps(currentFilters = filters) {
    if (!token) return;
    try {
      const qs = new URLSearchParams();
      Object.entries(currentFilters).forEach(([k, v]) => {
        if (v) qs.set(k, v);
      });
      const [a, s] = await Promise.all([
        apiFetch("/v1/ops/analytics", { headers: getAuthHeaders(token) }),
        apiFetch(`/v1/ops/shipments?${qs.toString()}`, { headers: getAuthHeaders(token) })
      ]);
      setAnalytics(a);
      setShipments(s || []);
      if (!simAwb && s?.length) {
        setSimAwb(s[0].awb);
      }
      if (selectedAwb) {
        const d = await apiFetch(`/v1/ops/shipments/${selectedAwb}`, { headers: getAuthHeaders(token) });
        setDetail(d);
      }
    } catch (err) {
      if (err.status === 401) logout();
      else notify(err.message);
    }
  }

  async function openShipment(awb) {
    setSelectedAwb(awb);
    setSimAwb(awb);
    try {
      const d = await apiFetch(`/v1/ops/shipments/${awb}`, { headers: getAuthHeaders(token) });
      setDetail(d);
    } catch (err) {
      notify(err.message);
    }
  }

  async function toggleTakeover(conv) {
    try {
      await apiFetch(`/v1/ops/conversations/${conv.id}/takeover`, {
        method: "POST",
        headers: getAuthHeaders(token),
        body: JSON.stringify({ enabled: !conv.humanTakeover })
      });
      await openShipment(conv.awb);
      notify(!conv.humanTakeover ? "Human takeover enabled (bot paused)" : "Bot resumed");
    } catch (err) {
      notify(err.message);
    }
  }

  async function sendOperatorReply(conv) {
    if (!manualReply.trim()) return;
    try {
      await apiFetch(`/v1/ops/conversations/${conv.id}/reply`, {
        method: "POST",
        headers: getAuthHeaders(token),
        body: JSON.stringify({ text: manualReply })
      });
      setManualReply("");
      await openShipment(conv.awb);
      notify("Operator message sent");
    } catch (err) {
      notify(err.message);
    }
  }

  async function stepSla(conv) {
    try {
      await apiFetch(`/v1/ops/conversations/${conv.id}/sla-step`, {
        method: "POST",
        headers: getAuthHeaders(token)
      });
      await openShipment(conv.awb);
      await refreshOps();
      notify("SLA timer stepped");
    } catch (err) {
      notify(err.message);
    }
  }

  async function triggerDemoNdr(e) {
    e.preventDefault();
    try {
      const res = await apiFetch("/v1/ops/demo/sandbox-ndr", {
        method: "POST",
        headers: getAuthHeaders(token),
        body: JSON.stringify({
          ...demoForm,
          attemptNo: Number(demoForm.attemptNo)
        })
      });
      const newAwb = res.ingestion.awb;
      notify(`Created NDR ${newAwb} (${res.ingestion.status})`);
      setSimAwb(newAwb);
      await refreshOps();
      await loadSimChat(newAwb);
      setActiveTab("simulator");
    } catch (err) {
      notify(err.message);
    }
  }

  async function loadSimChat(awb = simAwb) {
    if (!awb) return;
    try {
      const data = await apiFetch(`/v1/chat/${awb}`);
      setSimState(data);
    } catch (err) {
      notify(err.message);
    }
  }

  async function sendSimTurn(payload) {
    if (!simAwb) return;
    try {
      await apiFetch("/v1/chat/turn", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ awb: simAwb, ...payload })
      });
      setSimInput("");
      setShowAddrForm(false);
      await loadSimChat(simAwb);
      await refreshOps();
    } catch (err) {
      notify(err.message);
    }
  }

  // Admin Login screen (prefilled hackathon demo credentials)
  if (!token) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-gradient-to-br from-emerald-950 via-slate-900 to-slate-950 p-4">
        <div className="w-full max-w-md rounded-2xl border border-emerald-800/40 bg-white p-8 shadow-2xl">
          <div className="mb-6 flex items-center gap-3">
            <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-emerald-600 text-white">
              <ShieldCheck className="h-6 w-6" />
            </div>
            <div>
              <h1 className="text-xl font-bold text-slate-900">Dellivery NDR Rescue</h1>
              <p className="text-xs text-slate-500">Ops Console — Hackathon Demo Login</p>
            </div>
          </div>

          <form onSubmit={handleLogin} className="space-y-4">
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Admin Email</label>
              <input
                type="email"
                value={adminEmail}
                onChange={(e) => setAdminEmail(e.target.value)}
                className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-200"
                required
              />
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Password</label>
              <input
                type="password"
                value={adminPassword}
                onChange={(e) => setAdminPassword(e.target.value)}
                className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-200"
                required
              />
            </div>
            {loginError && (
              <p className="rounded-lg bg-rose-50 px-3 py-2 text-xs text-rose-700">{loginError}</p>
            )}
            <button
              type="submit"
              className="w-full rounded-lg bg-emerald-600 py-2.5 text-sm font-semibold text-white transition hover:bg-emerald-700"
            >
              Sign in to Ops Console
            </button>
          </form>

          <p className="mt-4 rounded-lg bg-emerald-50 p-3 text-xs text-emerald-900">
            Test admin credentials are prefilled for immediate judge evaluation.
          </p>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-slate-50">
      {/* Header */}
      <header className="sticky top-0 z-20 border-b border-slate-200 bg-white/95 backdrop-blur">
        <div className="mx-auto flex max-w-7xl items-center justify-between px-4 py-3">
          <div className="flex items-center gap-3">
            <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-emerald-600 text-white">
              <ShieldCheck className="h-5 w-5" />
            </div>
            <div>
              <div className="text-sm font-bold text-slate-900">Dellivery NDR Rescue</div>
              <div className="text-[11px] text-slate-500">Dual Gemini AI • Java Policy Gates • Real Token Ledger</div>
            </div>
          </div>

          <nav className="flex items-center gap-1">
            {TABS.map((t) => {
              const Icon = t.icon;
              const active = activeTab === t.id;
              return (
                <button
                  key={t.id}
                  onClick={() => {
                    setActiveTab(t.id);
                    if (t.id === "simulator" && simAwb) loadSimChat(simAwb);
                  }}
                  className={`flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-medium transition ${
                    active ? "bg-emerald-50 text-emerald-800" : "text-slate-600 hover:bg-slate-100"
                  }`}
                >
                  <Icon className="h-4 w-4" />
                  <span className="hidden md:inline">{t.label}</span>
                </button>
              );
            })}
            <button
              onClick={logout}
              className="ml-2 flex items-center gap-1 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs text-slate-600 hover:bg-slate-100"
            >
              <LogOut className="h-3.5 w-3.5" />
              Logout
            </button>
          </nav>
        </div>
      </header>

      {toast && (
        <div className="fixed bottom-4 right-4 z-50 rounded-lg bg-slate-900 px-4 py-2.5 text-xs font-medium text-white shadow-lg">
          {toast}
        </div>
      )}

      <main className="mx-auto max-w-7xl px-4 py-6">
        {/* TAB 1: DASHBOARD & ANALYTICS */}
        {activeTab === "dashboard" && (
          <div className="space-y-6">
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <KpiCard label="Total NDRs" value={analytics?.totalNdrs ?? 0} sub={`Reached: ${analytics?.reached ?? 0}`} icon={Package} />
              <KpiCard label="Rescue Rate" value={`${analytics?.rescuedRatePercent ?? 0}%`} sub={`${analytics?.rescuedCount ?? 0} rescued • ${analytics?.rtoCount ?? 0} RTO`} icon={CheckCircle2} />
              <KpiCard label="Median Resolution" value={`${analytics?.medianResolutionSeconds ?? 0}s`} sub={`Opt-outs: ${analytics?.optOutCount ?? 0}`} icon={Activity} />
              <KpiCard
                label="Real Cost / Rescue"
                value={`$${Number(analytics?.costPerRescueUsd ?? 0).toFixed(6)}`}
                sub={`₹${Number(analytics?.costPerRescueInr ?? 0).toFixed(4)} • ${analytics?.totalAiCalls ?? 0} AI calls`}
                icon={Sparkles}
              />
            </div>

            <div className="grid gap-4 md:grid-cols-3">
              <BreakdownCard title="By Brand" data={analytics?.byBrand} />
              <BreakdownCard title="By NDR Reason" data={analytics?.byReason} />
              <BreakdownCard title="By Language" data={analytics?.byLanguage} />
            </div>

            <div className="rounded-xl border border-slate-200 bg-white p-5">
              <h2 className="mb-2 text-sm font-bold text-slate-900">Exact AI Token Cost Ledger (ADR 0003)</h2>
              <p className="text-xs text-slate-600">
                Total spend: <span className="font-mono font-semibold">${Number(analytics?.totalAiCostUsd ?? 0).toFixed(8)} USD</span> (
                <span className="font-mono font-semibold">₹{Number(analytics?.totalAiCostInr ?? 0).toFixed(4)} INR</span>). Zero mock or flat per-rescue prices.
              </p>
            </div>
          </div>
        )}

        {/* TAB 2: SHIPMENTS & CONVERSATION VIEW */}
        {activeTab === "shipments" && (
          <div className="grid gap-5 lg:grid-cols-12">
            <div className="lg:col-span-7 space-y-3">
              <div className="flex flex-wrap gap-2 rounded-xl border border-slate-200 bg-white p-3">
                <input
                  placeholder="Brand..."
                  value={filters.brand}
                  onChange={(e) => setFilters({ ...filters, brand: e.target.value })}
                  className="rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs"
                />
                <input
                  placeholder="Reason..."
                  value={filters.reason}
                  onChange={(e) => setFilters({ ...filters, reason: e.target.value })}
                  className="rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs"
                />
                <input
                  placeholder="Status..."
                  value={filters.status}
                  onChange={(e) => setFilters({ ...filters, status: e.target.value })}
                  className="rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs"
                />
                <input
                  type="date"
                  value={filters.date}
                  onChange={(e) => setFilters({ ...filters, date: e.target.value })}
                  className="rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs"
                />
                <select
                  value={filters.language}
                  onChange={(e) => setFilters({ ...filters, language: e.target.value })}
                  className="rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs"
                >
                  <option value="">All Lang</option>
                  <option value="en">en</option>
                  <option value="hi">hi</option>
                  <option value="hinglish">hinglish</option>
                  <option value="ta">ta</option>
                </select>
                <button
                  onClick={() => refreshOps(filters)}
                  className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800"
                >
                  Filter
                </button>
              </div>

              <div className="overflow-hidden rounded-xl border border-slate-200 bg-white">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-50 text-slate-500">
                    <tr>
                      <th className="px-3 py-2.5 font-semibold">AWB</th>
                      <th className="px-3 py-2.5 font-semibold">Brand</th>
                      <th className="px-3 py-2.5 font-semibold">Reason</th>
                      <th className="px-3 py-2.5 font-semibold">Att</th>
                      <th className="px-3 py-2.5 font-semibold">Lang</th>
                      <th className="px-3 py-2.5 font-semibold">Status</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {shipments.map((s) => (
                      <tr
                        key={s.id}
                        onClick={() => openShipment(s.awb)}
                        className={`cursor-pointer hover:bg-emerald-50/50 ${selectedAwb === s.awb ? "bg-emerald-50" : ""}`}
                      >
                        <td className="px-3 py-2.5 font-mono font-semibold text-slate-900">{s.awb}</td>
                        <td className="px-3 py-2.5">{s.brandName}</td>
                        <td className="px-3 py-2.5">{s.reasonCode}</td>
                        <td className="px-3 py-2.5">{s.attemptNo}</td>
                        <td className="px-3 py-2.5 uppercase">{s.preferredLanguage}</td>
                        <td className="px-3 py-2.5">
                          <span className={`inline-block rounded-full border px-2 py-0.5 text-[10px] font-semibold ${STATUS_BADGE[s.status] || "bg-slate-100 text-slate-700 border-slate-200"}`}>
                            {s.status}
                          </span>
                        </td>
                      </tr>
                    ))}
                    {shipments.length === 0 && (
                      <tr>
                        <td colSpan={6} className="px-4 py-8 text-center text-slate-500">
                          No shipments yet. Open Admin Demo Panel to trigger a sandbox NDR.
                        </td>
                      </tr>
                    )}
                  </tbody>
                </table>
              </div>
            </div>

            <div className="lg:col-span-5">
              {detail ? (
                <div className="rounded-xl border border-slate-200 bg-white p-4 space-y-4">
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <h3 className="font-mono text-sm font-bold">{detail.shipment.awb}</h3>
                      <p className="text-xs text-slate-500">
                        {detail.shipment.brandName} • {detail.shipment.customerPhoneMasked} • Cost: ${Number(detail.totalAiCostUsd || 0).toFixed(6)}
                      </p>
                    </div>
                    {detail.activeConversation && (
                      <div className="flex gap-1.5">
                        <button
                          onClick={() => stepSla(detail.activeConversation)}
                          className="rounded-lg border border-amber-300 bg-amber-50 px-2 py-1 text-[11px] font-semibold text-amber-800 hover:bg-amber-100"
                        >
                          Step SLA
                        </button>
                        <button
                          onClick={() => toggleTakeover(detail.activeConversation)}
                          className={`flex items-center gap-1 rounded-lg px-2.5 py-1 text-[11px] font-semibold ${
                            detail.activeConversation.humanTakeover
                              ? "bg-amber-600 text-white"
                              : "border border-slate-300 bg-white text-slate-700"
                          }`}
                        >
                          <UserCheck className="h-3.5 w-3.5" />
                          {detail.activeConversation.humanTakeover ? "Takeover ON" : "Takeover"}
                        </button>
                      </div>
                    )}
                  </div>

                  {detail.activeConversation?.lastAiClassification && (
                    <div className="flex items-center gap-2 text-xs">
                      <span className="rounded bg-indigo-50 px-2 py-0.5 font-mono text-[11px] font-semibold text-indigo-700">
                        AI: {detail.activeConversation.lastAiClassification}
                      </span>
                      <span className="text-slate-500">State: {detail.activeConversation.status}</span>
                    </div>
                  )}

                  <div className="max-h-64 space-y-2 overflow-y-auto rounded-lg bg-slate-50 p-3">
                    {(detail.messages || []).map((m) => (
                      <div
                        key={m.id}
                        className={`rounded-lg px-3 py-2 text-xs ${
                          m.direction === "INBOUND"
                            ? "bg-white border border-slate-200 mr-6"
                            : m.senderType === "OPERATOR"
                            ? "bg-amber-100 text-amber-950 ml-6"
                            : "bg-emerald-100 text-emerald-950 ml-6"
                        }`}
                      >
                        <div className="mb-0.5 text-[10px] font-semibold opacity-70">{m.senderType}</div>
                        <div className="whitespace-pre-wrap">{m.bodyMasked}</div>
                      </div>
                    ))}
                  </div>

                  {detail.activeConversation && !detail.shipment.optedOut && (
                    <div className="flex gap-2">
                      <input
                        placeholder="Manual operator reply..."
                        value={manualReply}
                        onChange={(e) => setManualReply(e.target.value)}
                        className="flex-1 rounded-lg border border-slate-300 px-3 py-1.5 text-xs"
                      />
                      <button
                        onClick={() => sendOperatorReply(detail.activeConversation)}
                        className="rounded-lg bg-amber-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-amber-700"
                      >
                        Send
                      </button>
                    </div>
                  )}

                  {detail.activeConversation?.pendingAction && (
                    <div className="rounded-lg border border-sky-200 bg-sky-50 px-3 py-2 text-[11px] text-sky-900">
                      <span className="font-bold">Pending Action:</span> {detail.activeConversation.pendingAction}
                    </div>
                  )}

                  {detail.aiUsage?.length > 0 && (
                    <div>
                      <h4 className="mb-1 text-[11px] font-bold uppercase tracking-wide text-slate-500">AI Token Calls</h4>
                      <div className="max-h-24 space-y-1 overflow-y-auto text-[10px]">
                        {detail.aiUsage.map((u) => (
                          <div key={u.id} className="flex items-center justify-between rounded bg-slate-50 px-2 py-1 font-mono">
                            <span>{u.modelName} ({u.totalTokens} tok{u.fallbackMode ? ", offline" : ""})</span>
                            <span>${Number(u.costUsd || 0).toFixed(8)}</span>
                          </div>
                        ))}
                      </div>
                    </div>
                  )}

                  <div>
                    <h4 className="mb-1.5 text-[11px] font-bold uppercase tracking-wide text-slate-500">Timeline</h4>
                    <div className="max-h-36 space-y-1.5 overflow-y-auto text-[11px]">
                      {(detail.events || []).map((ev) => (
                        <div key={ev.id} className="rounded border border-slate-100 bg-slate-50 px-2.5 py-1.5">
                          <span className="font-mono font-semibold text-slate-800">{ev.eventType}</span> — {ev.summary}
                        </div>
                      ))}
                    </div>
                  </div>
                </div>
              ) : (
                <div className="rounded-xl border border-dashed border-slate-300 bg-white p-8 text-center text-xs text-slate-500">
                  Select a shipment to inspect masked messages, AI badge, timeline, token cost, and Human Takeover.
                </div>
              )}
            </div>
          </div>
        )}

        {/* TAB 3: CUSTOMER WHATSAPP-STYLE SIMULATOR (NO "Talk to human" BUTTON!) */}
        {activeTab === "simulator" && (
          <div className="mx-auto max-w-lg">
            <div className="mb-3 flex gap-2">
              <input
                placeholder="Enter AWB (e.g. DLV123456)"
                value={simAwb}
                onChange={(e) => setSimAwb(e.target.value)}
                className="flex-1 rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs font-mono"
              />
              <button
                onClick={() => loadSimChat(simAwb)}
                className="rounded-lg bg-emerald-600 px-4 py-2 text-xs font-semibold text-white hover:bg-emerald-700"
              >
                Load Chat
              </button>
            </div>

            <div className="overflow-hidden rounded-2xl border border-slate-200 bg-[#efeae2] shadow-lg">
              <div className="flex items-center justify-between bg-[#075e54] px-4 py-3 text-white">
                <div>
                  <div className="text-sm font-bold">{simState?.brandName || "Dellivery NDR Assistant"}</div>
                  <div className="text-[11px] opacity-85">
                    {simState ? `${simState.awb} • ${simState.status} • lang: ${simState.language}` : "Text-only WhatsApp simulator"}
                  </div>
                </div>
                <span className="rounded bg-white/15 px-2 py-0.5 text-[10px] font-semibold">Text-Only</span>
              </div>

              <div className="h-[380px] space-y-2.5 overflow-y-auto p-4">
                {(simState?.messages || []).map((m) => (
                  <div
                    key={m.id}
                    className={`max-w-[85%] rounded-xl px-3.5 py-2 text-xs shadow-sm whitespace-pre-wrap ${
                      m.direction === "INBOUND"
                        ? "ml-auto bg-[#d9fdd3] text-slate-900"
                        : "mr-auto bg-white text-slate-900"
                    }`}
                  >
                    {m.bodyMasked}
                  </div>
                ))}
                {!simState && (
                  <div className="mt-16 text-center text-xs text-slate-600">
                    Load an AWB or trigger a sandbox NDR from the Admin Demo Panel.
                  </div>
                )}
              </div>

              {showAddrForm && (
                <div className="border-t border-slate-200 bg-white p-3 space-y-2">
                  <div className="text-[11px] font-bold text-slate-700">Structured Address Update (Pincode checked first)</div>
                  <div className="grid grid-cols-2 gap-2">
                    <input placeholder="Line 1" value={addrForm.line1} onChange={(e) => setAddrForm({ ...addrForm, line1: e.target.value })} className="rounded border px-2 py-1 text-xs" />
                    <input placeholder="Landmark" value={addrForm.landmark} onChange={(e) => setAddrForm({ ...addrForm, landmark: e.target.value })} className="rounded border px-2 py-1 text-xs" />
                    <input placeholder="City" value={addrForm.city} onChange={(e) => setAddrForm({ ...addrForm, city: e.target.value })} className="rounded border px-2 py-1 text-xs" />
                    <input placeholder="6-digit Pincode" value={addrForm.pincode} onChange={(e) => setAddrForm({ ...addrForm, pincode: e.target.value })} className="rounded border px-2 py-1 text-xs font-mono" />
                  </div>
                  <div className="flex justify-end gap-2">
                    <button onClick={() => setShowAddrForm(false)} className="text-xs text-slate-500">Cancel</button>
                    <button
                      onClick={() => sendSimTurn({ contentType: "ADDRESS_FORM", text: "", addressForm: addrForm })}
                      className="rounded bg-emerald-600 px-3 py-1 text-xs font-semibold text-white"
                    >
                      Check Pincode & Submit
                    </button>
                  </div>
                </div>
              )}

              {/* Explicit action shortcuts: NO "Talk to human" button */}
              <div className="flex flex-wrap gap-1.5 border-t border-slate-200 bg-slate-50 px-3 py-2">
                <button onClick={() => setShowAddrForm(!showAddrForm)} className="rounded-full border border-slate-300 bg-white px-2.5 py-1 text-[11px] hover:bg-slate-100">
                  Update Address
                </button>
                <button onClick={() => sendSimTurn({ contentType: "TEXT", text: "YES" })} className="rounded-full border border-emerald-300 bg-emerald-50 px-2.5 py-1 text-[11px] text-emerald-800 hover:bg-emerald-100">
                  Reply YES
                </button>
                <button onClick={() => sendSimTurn({ contentType: "TEXT", text: "STOP" })} className="rounded-full border border-rose-300 bg-rose-50 px-2.5 py-1 text-[11px] text-rose-800 hover:bg-rose-100">
                  Reply STOP
                </button>
                <button
                  onClick={() => sendSimTurn({ contentType: "IMAGE", text: "photo.png" })}
                  className="flex items-center gap-1 rounded-full border border-slate-300 bg-white px-2.5 py-1 text-[11px] text-slate-700 hover:bg-slate-100"
                  title="Test text-only privacy gate"
                >
                  <Paperclip className="h-3 w-3" /> Send Image Test
                </button>
              </div>

              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  if (!simInput.trim()) return;
                  sendSimTurn({ contentType: "TEXT", text: simInput });
                }}
                className="flex items-center gap-2 border-t border-slate-200 bg-white p-2.5"
              >
                <input
                  value={simInput}
                  onChange={(e) => setSimInput(e.target.value)}
                  placeholder="Type a message in English, Hindi, Hinglish, or Tamil..."
                  className="flex-1 rounded-full border border-slate-300 px-3.5 py-2 text-xs focus:border-emerald-500 focus:outline-none"
                />
                <button
                  type="submit"
                  className="flex h-9 w-9 items-center justify-center rounded-full bg-[#075e54] text-white hover:bg-[#064e46]"
                >
                  <Send className="h-4 w-4" />
                </button>
              </form>
            </div>
          </div>
        )}

        {/* TAB 4: ADMIN DEMO PANEL */}
        {activeTab === "demo" && (
          <div className="mx-auto max-w-xl rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
            <div className="mb-4 flex items-center gap-2">
              <ShieldAlert className="h-5 w-5 text-emerald-600" />
              <div>
                <h2 className="text-sm font-bold text-slate-900">Admin Demo Panel — Trigger Sandbox NDR</h2>
                <p className="text-xs text-slate-500">Creates a live NDR via sandbox endpoint and opens it in the Customer Simulator.</p>
              </div>
            </div>

            <form onSubmit={triggerDemoNdr} className="grid gap-3 sm:grid-cols-2">
              <div>
                <label className="mb-1 block text-xs font-semibold">Brand</label>
                <select value={demoForm.brandCode} onChange={(e) => setDemoForm({ ...demoForm, brandCode: e.target.value })} className="w-full rounded-lg border px-2.5 py-2 text-xs">
                  <option value="WAKEFIT">Wakefit</option>
                  <option value="BOAT">boAt</option>
                  <option value="MAMAEARTH">Mamaearth</option>
                  <option value="PLUM">Plum</option>
                  <option value="SUGAR_COSMETICS">Sugar Cosmetics</option>
                  <option value="BEWAKOOF">Bewakoof</option>
                  <option value="LENSKART_LITE">Lenskart Lite</option>
                  <option value="BOMBAY_SHAVING_CO">Bombay Shaving Co</option>
                  <option value="SNITCH">Snitch</option>
                  <option value="THE_SOULED_STORE">The Souled Store</option>
                </select>
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold">NDR Reason</label>
                <select value={demoForm.reasonCode} onChange={(e) => setDemoForm({ ...demoForm, reasonCode: e.target.value })} className="w-full rounded-lg border px-2.5 py-2 text-xs">
                  <option value="CUSTOMER_UNAVAILABLE">CUSTOMER_UNAVAILABLE</option>
                  <option value="ADDRESS_ISSUE">ADDRESS_ISSUE</option>
                  <option value="COD_NOT_READY">COD_NOT_READY</option>
                  <option value="NOT_ORDERED">NOT_ORDERED</option>
                  <option value="CUSTOMER_REFUSED">CUSTOMER_REFUSED</option>
                </select>
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold">Preferred Language</label>
                <select value={demoForm.preferredLanguage} onChange={(e) => setDemoForm({ ...demoForm, preferredLanguage: e.target.value })} className="w-full rounded-lg border px-2.5 py-2 text-xs">
                  <option value="en">English (en)</option>
                  <option value="hi">Hindi (hi)</option>
                  <option value="hinglish">Hinglish</option>
                  <option value="ta">Tamil (ta)</option>
                </select>
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold">Attempt No (6 = Auto-RTO)</label>
                <input type="number" min="1" max="10" value={demoForm.attemptNo} onChange={(e) => setDemoForm({ ...demoForm, attemptNo: e.target.value })} className="w-full rounded-lg border px-2.5 py-2 text-xs" />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold">Pincode</label>
                <input value={demoForm.pincode} onChange={(e) => setDemoForm({ ...demoForm, pincode: e.target.value })} className="w-full rounded-lg border px-2.5 py-2 text-xs font-mono" />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold">Courier Remark</label>
                <input value={demoForm.courierRemark} onChange={(e) => setDemoForm({ ...demoForm, courierRemark: e.target.value })} className="w-full rounded-lg border px-2.5 py-2 text-xs" />
              </div>
              <div className="sm:col-span-2 pt-2">
                <button type="submit" className="w-full rounded-lg bg-emerald-600 py-2.5 text-xs font-bold text-white hover:bg-emerald-700">
                  Trigger Sandbox NDR & Open Simulator
                </button>
              </div>
            </form>
          </div>
        )}
      </main>
    </div>
  );
}

function KpiCard({ label, value, sub, icon: Icon }) {
  return (
    <div className="rounded-xl border border-slate-200 bg-white p-4">
      <div className="flex items-center justify-between text-xs font-medium text-slate-500">
        <span>{label}</span>
        <Icon className="h-4 w-4 text-emerald-600" />
      </div>
      <div className="mt-2 text-2xl font-bold text-slate-900">{value}</div>
      <div className="mt-0.5 text-[11px] text-slate-500">{sub}</div>
    </div>
  );
}

function BreakdownCard({ title, data }) {
  const entries = Object.entries(data || {});
  return (
    <div className="rounded-xl border border-slate-200 bg-white p-4">
      <h3 className="mb-3 text-xs font-bold uppercase tracking-wide text-slate-500">{title}</h3>
      <div className="space-y-1.5 text-xs">
        {entries.length === 0 && <div className="text-slate-400">No data yet</div>}
        {entries.map(([k, v]) => (
          <div key={k} className="flex items-center justify-between">
            <span className="text-slate-700">{k}</span>
            <span className="rounded bg-slate-100 px-2 py-0.5 font-mono font-semibold">{v}</span>
          </div>
        ))}
      </div>
    </div>
  );
}
