"use client";

import { useEffect, useRef, useState } from "react";
import {
  DEMO_ADMIN_EMAIL,
  DEMO_ADMIN_PASSWORD,
  apiFetch,
  getAuthHeaders
} from "../lib/api";
import AdminDemoPanel from "../components/AdminDemoPanel";
import AdminLogin from "../components/AdminLogin";
import AnalyticsView from "../components/AnalyticsView";
import ConversationView from "../components/ConversationView";
import CustomerSimulator from "../components/CustomerSimulator";
import DashboardView from "../components/DashboardView";
import HeaderNav from "../components/HeaderNav";
import ShipmentsTable from "../components/ShipmentsTable";

export default function HomePage() {
  const [token, setToken] = useState("");
  const [adminEmail, setAdminEmail] = useState(DEMO_ADMIN_EMAIL);
  const [adminPassword, setAdminPassword] = useState(DEMO_ADMIN_PASSWORD);
  const [loginError, setLoginError] = useState("");
  const [loginLoading, setLoginLoading] = useState(false);
  const [activeTab, setActiveTab] = useState("dashboard");

  const [analytics, setAnalytics] = useState(null);
  const [shipments, setShipments] = useState([]);
  const [filters, setFilters] = useState({
    brand: "",
    reason: "",
    status: "",
    language: "",
    date: ""
  });
  const [selectedAwb, setSelectedAwb] = useState("");
  const [detail, setDetail] = useState(null);
  const [manualReply, setManualReply] = useState("");
  const [toast, setToast] = useState("");
  const toastTimerRef = useRef(null);

  // Customer simulator state
  const [simAwb, setSimAwb] = useState("");
  const [simState, setSimState] = useState(null);
  const [simInput, setSimInput] = useState("");
  const [showAddrForm, setShowAddrForm] = useState(false);
  const [addrForm, setAddrForm] = useState({
    line1: "",
    landmark: "",
    city: "",
    pincode: ""
  });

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
    if (toastTimerRef.current) clearTimeout(toastTimerRef.current);
    toastTimerRef.current = setTimeout(() => setToast(""), 3500);
  }

  async function handleLogin(e) {
    e.preventDefault();
    setLoginError("");
    setLoginLoading(true);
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
    } finally {
      setLoginLoading(false);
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
        apiFetch(`/v1/ops/shipments?${qs.toString()}`, {
          headers: getAuthHeaders(token)
        })
      ]);
      setAnalytics(a);
      setShipments(s || []);
      if (!simAwb && s?.length) {
        setSimAwb(s[0].awb);
      }
      if (selectedAwb) {
        const d = await apiFetch(`/v1/ops/shipments/${selectedAwb}`, {
          headers: getAuthHeaders(token)
        });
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
      const d = await apiFetch(`/v1/ops/shipments/${awb}`, {
        headers: getAuthHeaders(token)
      });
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
      notify(
        !conv.humanTakeover
          ? "Human takeover enabled (bot paused)"
          : "Bot resumed"
      );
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

  function handleSelectTab(tabId) {
    setActiveTab(tabId);
    if (tabId === "simulator" && simAwb) {
      loadSimChat(simAwb);
    }
  }

  if (!token) {
    return (
      <AdminLogin
        email={adminEmail}
        password={adminPassword}
        error={loginError}
        loading={loginLoading}
        onEmailChange={setAdminEmail}
        onPasswordChange={setAdminPassword}
        onSubmit={handleLogin}
      />
    );
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <HeaderNav
        activeTab={activeTab}
        onSelectTab={handleSelectTab}
        onLogout={logout}
      />

      {toast && (
        <div
          role="status"
          className="fixed bottom-4 right-4 z-50 rounded-lg bg-slate-900 px-4 py-2.5 text-xs font-medium text-white shadow-elevated"
        >
          {toast}
        </div>
      )}

      <main className="mx-auto max-w-7xl px-4 py-6 sm:px-6">
        {activeTab === "dashboard" && (
          <DashboardView analytics={analytics} onNavigate={handleSelectTab} />
        )}

        {activeTab === "analytics" && <AnalyticsView analytics={analytics} />}

        {activeTab === "shipments" && (
          <div className="space-y-4">
            <div>
              <h1 className="text-xl font-semibold tracking-tight text-slate-900">
                Shipments &amp; Conversations
              </h1>
              <p className="mt-1 text-sm text-slate-600">
                Filter active NDR shipments and inspect masked messages, AI decisions, token spend, and Human Takeover.
              </p>
            </div>
            <div className="grid gap-5 lg:grid-cols-12">
              <div className="lg:col-span-7">
                <ShipmentsTable
                  shipments={shipments}
                  filters={filters}
                  selectedAwb={selectedAwb}
                  onFiltersChange={setFilters}
                  onApplyFilters={refreshOps}
                  onSelectShipment={openShipment}
                  onOpenDemo={() => handleSelectTab("demo")}
                />
              </div>
              <div className="lg:col-span-5">
                <ConversationView
                  detail={detail}
                  manualReply={manualReply}
                  onManualReplyChange={setManualReply}
                  onSendOperatorReply={sendOperatorReply}
                  onToggleTakeover={toggleTakeover}
                  onStepSla={stepSla}
                />
              </div>
            </div>
          </div>
        )}

        {activeTab === "simulator" && (
          <div className="space-y-4">
            <div className="mx-auto max-w-lg">
              <h1 className="text-xl font-semibold tracking-tight text-slate-900">
                Customer Chat Simulator
              </h1>
              <p className="mt-1 text-sm text-slate-600">
                Light-mode text-only WhatsApp simulator with pincode verification and zero &ldquo;Talk to human&rdquo; button.
              </p>
            </div>
            <CustomerSimulator
              awb={simAwb}
              simState={simState}
              simInput={simInput}
              showAddrForm={showAddrForm}
              addrForm={addrForm}
              onAwbChange={setSimAwb}
              onLoadChat={loadSimChat}
              onSimInputChange={setSimInput}
              onToggleAddrForm={setShowAddrForm}
              onAddrFormChange={setAddrForm}
              onSendTurn={sendSimTurn}
            />
          </div>
        )}

        {activeTab === "demo" && (
          <div className="space-y-4">
            <div className="mx-auto max-w-xl">
              <h1 className="text-xl font-semibold tracking-tight text-slate-900">
                Admin Demo Panel
              </h1>
              <p className="mt-1 text-sm text-slate-600">
                Create live sandbox NDR shipments for end-to-end hackathon evaluation.
              </p>
            </div>
            <AdminDemoPanel
              demoForm={demoForm}
              onChange={setDemoForm}
              onSubmit={triggerDemoNdr}
            />
          </div>
        )}
      </main>
    </div>
  );
}
