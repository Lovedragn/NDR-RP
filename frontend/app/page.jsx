"use client";

import { useEffect, useRef, useState } from "react";
import { ArrowUpRight, RefreshCw } from "lucide-react";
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
import LiveAgentView from "../components/LiveAgentView";
import OpsShell from "../components/OpsShell";
import ShipmentsTable from "../components/ShipmentsTable";
import { Button } from "../components/ui";

const VIEW_META = {
  dashboard: {
    title: "Operations Overview",
    subtitle: "COD rescue performance, active escalations, and language reach."
  },
  live: {
    title: "Live Agent",
    subtitle: "Monitor the PostgreSQL NDR queue, pause automated intake, or sync manually from TMS."
  },
  shipments: {
    title: "Shipments queue",
    subtitle: "Filter failed COD shipments by brand, NDR reason, conversation state, or language."
  },
  analytics: {
    title: "Analytics & unit economics",
    subtitle: "Brand-level RTO trends, NDR reason distribution, language reach, and exact AI token spend."
  },
  simulator: {
    title: "Customer Chat Simulator",
    subtitle: "Dual Gemini routing & Java policy gates with text-only privacy mode."
  },
  demo: {
    title: "Admin Demo Panel",
    subtitle: "Create live sandbox NDR Shipments for end-to-end evaluation."
  }
};

export default function HomePage() {
  const [token, setToken] = useState("");
  const [adminEmail, setAdminEmail] = useState(DEMO_ADMIN_EMAIL);
  const [adminPassword, setAdminPassword] = useState(DEMO_ADMIN_PASSWORD);
  const [loginError, setLoginError] = useState("");
  const [loginLoading, setLoginLoading] = useState(false);
  const [activeTab, setActiveTab] = useState("dashboard");

  const [analytics, setAnalytics] = useState(null);
  const [shipments, setShipments] = useState([]);
  const [queueSnapshot, setQueueSnapshot] = useState(null);
  const [filters, setFilters] = useState({
    brand: "",
    reason: "",
    status: "",
    language: "",
    date: ""
  });
  const [selectedAwb, setSelectedAwb] = useState("");
  const [showDetailView, setShowDetailView] = useState(false);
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

  // Lightweight 5s queue refresh on Overview tab
  useEffect(() => {
    if (!token || activeTab !== "dashboard") return;
    const interval = setInterval(() => {
      apiFetch("/v1/ops/queue", { headers: getAuthHeaders(token) })
        .then((q) => {
          if (q) setQueueSnapshot(q);
        })
        .catch(() => {});
    }, 5000);
    return () => clearInterval(interval);
  }, [token, activeTab]);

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
      const [a, s, q] = await Promise.all([
        apiFetch("/v1/ops/analytics", { headers: getAuthHeaders(token) }),
        apiFetch(`/v1/ops/shipments?${qs.toString()}`, {
          headers: getAuthHeaders(token)
        }),
        apiFetch("/v1/ops/queue", { headers: getAuthHeaders(token) }).catch(
          () => null
        )
      ]);
      setAnalytics(a);
      setShipments(s || []);
      if (q) setQueueSnapshot(q);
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

  async function openShipment(awb, switchToDetail = false) {
    setSelectedAwb(awb);
    setSimAwb(awb);
    if (switchToDetail) {
      setActiveTab("shipments");
      setShowDetailView(true);
    }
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
          ? "Human Takeover enabled (bot paused)"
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
      notify("SLA reminder stepped");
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
    if (tabId !== "shipments") {
      setShowDetailView(false);
    }
    if (tabId === "simulator" && simAwb) {
      loadSimChat(simAwb);
    }
  }

  function handleOpenInSimulator(awb) {
    setSimAwb(awb);
    setActiveTab("simulator");
    loadSimChat(awb);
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

  if (activeTab === "simulator") {
    return (
      <>
        {toast && (
          <div
            role="status"
            className="fixed bottom-4 right-4 z-50 rounded-lg border border-zinc-200 bg-zinc-950 px-4 py-2.5 text-xs font-medium text-white"
          >
            {toast}
          </div>
        )}
        <CustomerSimulator
          awb={simAwb}
          shipments={shipments}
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
          onBackToOps={() => handleSelectTab("dashboard")}
          onInspectInOps={(awb) => openShipment(awb, true)}
        />
      </>
    );
  }

  const meta = VIEW_META[activeTab] || VIEW_META.dashboard;

  return (
    <OpsShell
      activeTab={activeTab}
      onSelectTab={handleSelectTab}
      onLogout={logout}
      title={meta.title}
      subtitle={meta.subtitle}
      actions={
        <>
          <Button variant="secondary" size="sm" onClick={() => refreshOps()}>
            <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
            Refresh
          </Button>
          {activeTab === "dashboard" && (
            <Button
              variant="primary"
              size="sm"
              onClick={() => handleSelectTab("simulator")}
            >
              Launch Simulator
              <ArrowUpRight className="h-3.5 w-3.5" aria-hidden="true" />
            </Button>
          )}
        </>
      }
    >
      {toast && (
        <div
          role="status"
          className="fixed bottom-4 right-4 z-50 rounded-lg border border-zinc-200 bg-zinc-950 px-4 py-2.5 text-xs font-medium text-white"
        >
          {toast}
        </div>
      )}

      {activeTab === "dashboard" && (
        <DashboardView
          analytics={analytics}
          shipments={shipments}
          queueSnapshot={queueSnapshot}
          onNavigate={handleSelectTab}
          onOpenShipment={(awb) => openShipment(awb, true)}
        />
      )}

      {activeTab === "live" && (
        <LiveAgentView
          token={token}
          initialSnapshot={queueSnapshot}
          onSnapshotUpdate={setQueueSnapshot}
          onNotify={notify}
        />
      )}

      {activeTab === "analytics" && <AnalyticsView analytics={analytics} />}

      {activeTab === "shipments" &&
        (showDetailView ? (
          <ConversationView
            detail={detail}
            manualReply={manualReply}
            onManualReplyChange={setManualReply}
            onSendOperatorReply={sendOperatorReply}
            onToggleTakeover={toggleTakeover}
            onStepSla={stepSla}
            onBack={() => setShowDetailView(false)}
            onOpenInSimulator={handleOpenInSimulator}
          />
        ) : (
          <ShipmentsTable
            shipments={shipments}
            filters={filters}
            selectedAwb={selectedAwb}
            onFiltersChange={setFilters}
            onApplyFilters={refreshOps}
            onSelectShipment={(awb) => openShipment(awb, true)}
            onOpenDemo={() => handleSelectTab("demo")}
          />
        ))}

      {activeTab === "demo" && (
        <AdminDemoPanel
          demoForm={demoForm}
          onChange={setDemoForm}
          onSubmit={triggerDemoNdr}
        />
      )}
    </OpsShell>
  );
}
