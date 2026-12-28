"use client";

import { useEffect, useRef, useState } from "react";
import { RefreshCw } from "lucide-react";
import { api } from "../lib/api";
import {
  DEFAULT_PREFERENCES,
  DEMO_ADMIN_EMAIL,
  DEMO_ADMIN_PASSWORD,
  EMPTY_ADDR_FORM,
  VIEW_META
} from "../lib/data";
import {
  loadPreferences,
  normalizePreferences,
  savePreferences
} from "../lib/utils";
import AdminLogin from "../components/AdminLogin";
import AnalyticsView from "../components/AnalyticsView";
import ConversationView from "../components/ConversationView";
import CustomerSimulator from "../components/CustomerSimulator";
import DashboardView from "../components/DashboardView";
import LiveAgentView from "../components/LiveAgentView";
import OpsShell from "../components/OpsShell";
import SettingsView from "../components/SettingsView";
import ShipmentsTable from "../components/ShipmentsTable";
import { Button } from "../components/ui";

export default function HomePage() {
  const [token, setToken] = useState("");
  const [adminEmail, setAdminEmail] = useState(DEMO_ADMIN_EMAIL);
  const [adminPassword, setAdminPassword] = useState(DEMO_ADMIN_PASSWORD);
  const [loginError, setLoginError] = useState("");
  const [loginLoading, setLoginLoading] = useState(false);
  const [activeTab, setActiveTab] = useState("dashboard");

  const [analytics, setAnalytics] = useState(null);
  const [shipments, setShipments] = useState([]);
  const [filterOptions, setFilterOptions] = useState({
    brands: [],
    reasons: [],
    statuses: [],
    languages: []
  });
  const [queueSnapshot, setQueueSnapshot] = useState(null);
  const [preferences, setPreferences] = useState(DEFAULT_PREFERENCES);
  const [pauseBusy, setPauseBusy] = useState(false);
  const [filters, setFilters] = useState({
    q: "",
    brand: "",
    reason: "",
    status: "",
    language: "",
    date: "",
    sortBy: "updatedAt",
    sortDir: "desc"
  });
  const [selectedAwb, setSelectedAwb] = useState("");
  const [showDetailView, setShowDetailView] = useState(false);
  const [detail, setDetail] = useState(null);
  const [manualReply, setManualReply] = useState("");
  const [toast, setToast] = useState("");
  const toastTimerRef = useRef(null);

  // Chat simulator state (top 10 Starter-Message-sent threads from PostgreSQL)
  const [simThreads, setSimThreads] = useState([]);
  const [simThreadsLoading, setSimThreadsLoading] = useState(false);
  const [simAwb, setSimAwb] = useState("");
  const [simState, setSimState] = useState(null);
  const [simChatLoading, setSimChatLoading] = useState(false);
  const [simSending, setSimSending] = useState(false);
  const [simInput, setSimInput] = useState("");
  const [showAddrForm, setShowAddrForm] = useState(false);
  const [addrForm, setAddrForm] = useState(EMPTY_ADDR_FORM);
  const chatLoadSeqRef = useRef(0);
  const threadsLoadSeqRef = useRef(0);

  useEffect(() => {
    const saved = api.getToken();
    if (saved) setToken(saved);
    setPreferences(loadPreferences());
    return api.setUnauthorizedHandler(() => {
      setToken("");
    });
  }, []);

  useEffect(() => {
    if (!token) return;
    refreshOps();
    api
      .getPreferences()
      .then((remote) => {
        if (remote && typeof remote === "object") {
          const next = normalizePreferences(remote);
          setPreferences(next);
          savePreferences(next);
        }
      })
      .catch(() => {});
  }, [token]);

  // Lightweight 5s queue refresh on Overview tab
  useEffect(() => {
    if (!token || activeTab !== "dashboard") return;
    const interval = setInterval(() => {
      api
        .getQueue()
        .then((q) => {
          if (q) setQueueSnapshot(q);
        })
        .catch(() => {});
    }, 5000);
    return () => clearInterval(interval);
  }, [token, activeTab]);

  // Keep Analytics live when tab is opened and every 5s while viewing it
  useEffect(() => {
    if (!token || activeTab !== "analytics") return;
    const fetchAnalytics = () => {
      api
        .getAnalytics()
        .then((a) => {
          if (a) setAnalytics(a);
        })
        .catch(() => {});
    };
    fetchAnalytics();
    const interval = setInterval(fetchAnalytics, 5000);
    return () => clearInterval(interval);
  }, [token, activeTab]);

  // Auto-load top 10 DB threads when entering Chat Simulator
  useEffect(() => {
    if (token && activeTab === "simulator") {
      loadSimThreads({ autoLoadSelected: true });
    }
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
      const data = await api.login(adminEmail, adminPassword);
      setToken(data.token);
    } catch (err) {
      setLoginError(err.message || "Login failed");
    } finally {
      setLoginLoading(false);
    }
  }

  async function handleUpdatePreferences(nextPrefs) {
    setPreferences(nextPrefs);
    savePreferences(nextPrefs);
    if (!token) return;
    try {
      const saved = await api.savePreferences(nextPrefs);
      if (saved && typeof saved === "object") {
        const synced = normalizePreferences(saved);
        setPreferences(synced);
        savePreferences(synced);
      }
      notify("Preferences saved to database");
    } catch (err) {
      notify(err.message || "Failed to save preferences to database");
    }
  }

  async function handleTogglePause() {
    if (!token || pauseBusy) return;
    setPauseBusy(true);
    try {
      const nextPaused = !queueSnapshot?.paused;
      const res = await api.setQueuePaused(nextPaused);
      if (res?.snapshot) {
        setQueueSnapshot(res.snapshot);
      }
      notify(
        res?.paused
          ? "NDR Intake Pause enabled (polling & workers paused)"
          : "NDR Intake resumed"
      );
    } catch (err) {
      notify(err.message || "Failed to toggle pause");
    } finally {
      setPauseBusy(false);
    }
  }

  function logout() {
    api.logout();
    setToken("");
  }

  async function refreshOps(currentFilters = filters) {
    if (!token) return;
    try {
      const [a, s, q, f] = await Promise.all([
        api.getAnalytics(),
        api.getShipments(currentFilters),
        api.getQueue().catch(() => null),
        api.getShipmentFilters().catch(() => null)
      ]);
      setAnalytics(a);
      setShipments(s || []);
      if (q) setQueueSnapshot(q);
      if (f) setFilterOptions(f);
      if (selectedAwb) {
        const d = await api.getShipmentDetail(selectedAwb);
        setDetail(d);
      }
    } catch (err) {
      if (err.status !== 401) notify(err.message);
    }
  }

  async function loadSimChat(awb = simAwb) {
    const trimmed = (awb || "").trim();
    if (!trimmed) return;
    const seq = ++chatLoadSeqRef.current;
    setSimChatLoading(true);
    try {
      const data = await api.getChat(trimmed);
      if (seq !== chatLoadSeqRef.current) return;
      setSimState(data);
    } catch (err) {
      if (seq !== chatLoadSeqRef.current) return;
      setSimState(null);
      notify(err.message || "Failed to load conversation");
    } finally {
      if (seq === chatLoadSeqRef.current) {
        setSimChatLoading(false);
      }
    }
  }

  async function loadSimThreads({ autoLoadSelected = false, showToast = false } = {}) {
    const seq = ++threadsLoadSeqRef.current;
    setSimThreadsLoading(true);
    try {
      const list = await api.getChatThreads({ limit: 10, status: "NDR_OPEN" });
      if (seq !== threadsLoadSeqRef.current) return;
      const rows = Array.isArray(list) ? list : [];
      setSimThreads(rows);

      if (showToast) {
        notify(`Loaded ${rows.length} fresh NDR_OPEN thread(s)`);
      }

      if (autoLoadSelected) {
        const target = simAwb && rows.some((r) => r.awb === simAwb)
          ? simAwb
          : rows[0]?.awb || simAwb;
        if (target) {
          setSimAwb(target);
          await loadSimChat(target);
        } else {
          setSimState(null);
        }
      }
    } catch (err) {
      if (seq !== threadsLoadSeqRef.current) return;
      notify(err.message || "Failed to load threads from database");
    } finally {
      if (seq === threadsLoadSeqRef.current) {
        setSimThreadsLoading(false);
      }
    }
  }

  async function openShipment(awb, switchToDetail = false) {
    setSelectedAwb(awb);
    if (switchToDetail) {
      setActiveTab("shipments");
      setShowDetailView(true);
    }
    try {
      const d = await api.getShipmentDetail(awb);
      setDetail(d);
    } catch (err) {
      if (err.status !== 401) notify(err.message);
    }
  }

  async function toggleTakeover(conv) {
    try {
      await api.setConversationTakeover(conv.id, !conv.humanTakeover);
      await openShipment(conv.awb);
      notify(
        !conv.humanTakeover
          ? "Human Takeover enabled (bot paused)"
          : "Bot resumed"
      );
    } catch (err) {
      if (err.status !== 401) notify(err.message);
    }
  }

  async function sendOperatorReply(conv) {
    if (!manualReply.trim()) return;
    try {
      await api.sendOperatorReply(conv.id, manualReply);
      setManualReply("");
      await openShipment(conv.awb);
      notify("Operator message sent");
    } catch (err) {
      if (err.status !== 401) notify(err.message);
    }
  }

  async function stepSla(conv) {
    try {
      await api.stepConversationSla(conv.id);
      await openShipment(conv.awb);
      await refreshOps();
      notify("SLA reminder stepped");
    } catch (err) {
      if (err.status !== 401) notify(err.message);
    }
  }

  async function sendSimTurn(payload) {
    const activeAwb = (simAwb || "").trim();
    if (!activeAwb || simSending) return;
    setSimSending(true);
    try {
      await api.sendChatTurn({ awb: activeAwb, ...payload });
      setSimInput("");
      if (payload.contentType === "ADDRESS_FORM") {
        setShowAddrForm(false);
        setAddrForm(EMPTY_ADDR_FORM);
      }
      await Promise.all([
        loadSimChat(activeAwb),
        loadSimThreads(),
        refreshOps()
      ]);
    } catch (err) {
      notify(err.message || "Failed to send message");
    } finally {
      setSimSending(false);
    }
  }

  function handleSelectTab(tabId) {
    setActiveTab(tabId);
    if (tabId !== "shipments") {
      setShowDetailView(false);
    }
  }

  function handleOpenInSimulator(awb) {
    setSimAwb(awb);
    setShowAddrForm(false);
    setAddrForm(EMPTY_ADDR_FORM);
    setActiveTab("simulator");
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

  const meta = VIEW_META[activeTab] || VIEW_META.dashboard;

  return (
    <OpsShell
      activeTab={activeTab}
      onSelectTab={handleSelectTab}
      title={meta.title}
      subtitle={meta.subtitle}
      actions={
        <>
          <Button
            variant="secondary"
            size="sm"
            onClick={() =>
              activeTab === "simulator"
                ? loadSimThreads({ autoLoadSelected: true, showToast: true })
                : refreshOps()
            }
            disabled={activeTab === "simulator" && simThreadsLoading}
          >
            <RefreshCw
              className={`h-3.5 w-3.5 ${
                activeTab === "simulator" && simThreadsLoading ? "animate-spin" : ""
              }`}
              aria-hidden="true"
            />
            Refresh
          </Button>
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
          currency={preferences.currency}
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
          onOpenSettings={() => handleSelectTab("settings")}
        />
      )}

      {activeTab === "analytics" && (
        <AnalyticsView analytics={analytics} currency={preferences.currency} />
      )}

      {activeTab === "shipments" &&
        (showDetailView ? (
          <ConversationView
            detail={detail}
            currency={preferences.currency}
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
            filterOptions={filterOptions}
            selectedAwb={selectedAwb}
            onFiltersChange={setFilters}
            onApplyFilters={refreshOps}
            onSelectShipment={(awb) => openShipment(awb, true)}
            onOpenLiveAgent={() => handleSelectTab("live")}
          />
        ))}

      {activeTab === "simulator" && (
        <CustomerSimulator
          awb={simAwb}
          threads={simThreads}
          threadsLoading={simThreadsLoading}
          chatLoading={simChatLoading}
          sending={simSending}
          simState={simState}
          simInput={simInput}
          showAddrForm={showAddrForm}
          addrForm={addrForm}
          onAwbChange={setSimAwb}
          onLoadChat={loadSimChat}
          onRefreshThreads={() =>
            loadSimThreads({ autoLoadSelected: true, showToast: true })
          }
          onSimInputChange={setSimInput}
          onToggleAddrForm={setShowAddrForm}
          onAddrFormChange={setAddrForm}
          onSendTurn={sendSimTurn}
          onInspectInOps={(awb) => openShipment(awb, true)}
          showRoutingInspector={preferences.showRoutingInspector}
        />
      )}

      {activeTab === "settings" && (
        <SettingsView
          adminEmail={adminEmail}
          preferences={preferences}
          onUpdatePreferences={handleUpdatePreferences}
          queueSnapshot={queueSnapshot}
          pauseBusy={pauseBusy}
          onTogglePause={handleTogglePause}
          onLogout={logout}
        />
      )}
    </OpsShell>
  );
}
