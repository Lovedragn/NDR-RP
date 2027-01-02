"use client";

import { useCallback, useRef, useState } from "react";
import { RefreshCw } from "lucide-react";
import { VIEW_META } from "../lib/data";
import { useOpsSession } from "../hooks/useOpsSession";
import { useOpsConsole } from "../hooks/useOpsConsole";
import { useChatSimulator } from "../hooks/useChatSimulator";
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
  const [activeTab, setActiveTab] = useState("dashboard");
  const [showDetailView, setShowDetailView] = useState(false);
  const [toast, setToast] = useState("");
  const toastTimerRef = useRef(null);

  const notify = useCallback((msg) => {
    setToast(msg);
    if (toastTimerRef.current) clearTimeout(toastTimerRef.current);
    toastTimerRef.current = setTimeout(() => setToast(""), 3500);
  }, []);

  const session = useOpsSession({ onNotify: notify });
  const ops = useOpsConsole({
    token: session.token,
    onUnauthorized: session.logout,
    onNotify: notify
  });
  const sim = useChatSimulator({
    token: session.token,
    activeTab,
    onNotify: notify,
    onTurnComplete: () => ops.refreshOps()
  });

  function handleSelectTab(tabId) {
    setActiveTab(tabId);
    if (tabId !== "shipments") {
      setShowDetailView(false);
    }
  }

  function handleOpenShipment(awb, switchToDetail = false) {
    if (switchToDetail) {
      setActiveTab("shipments");
      setShowDetailView(true);
    }
    ops.openShipment(awb);
  }

  function handleOpenInSimulator(awb) {
    sim.resetForAwb(awb);
    setActiveTab("simulator");
  }

  if (!session.token) {
    return (
      <AdminLogin
        email={session.adminEmail}
        password={session.adminPassword}
        error={session.loginError}
        loading={session.loginLoading}
        onEmailChange={session.setAdminEmail}
        onPasswordChange={session.setAdminPassword}
        onSubmit={session.handleLogin}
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
        <Button
          variant="secondary"
          size="sm"
          onClick={() =>
            activeTab === "simulator"
              ? sim.loadSimThreads({ autoLoadSelected: true, showToast: true })
              : ops.refreshOps()
          }
          disabled={activeTab === "simulator" && sim.simThreadsLoading}
        >
          <RefreshCw
            className={`h-3.5 w-3.5 ${
              activeTab === "simulator" && sim.simThreadsLoading ? "animate-spin" : ""
            }`}
            aria-hidden="true"
          />
          Refresh
        </Button>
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
          analytics={ops.analytics}
          shipments={ops.shipments}
          queueSnapshot={ops.queueSnapshot}
          currency={session.preferences.currency}
          onNavigate={handleSelectTab}
          onOpenShipment={(awb) => handleOpenShipment(awb, true)}
        />
      )}

      {activeTab === "live" && (
        <LiveAgentView
          token={session.token}
          queueSnapshot={ops.queueSnapshot}
          onSnapshotUpdate={ops.setQueueSnapshot}
          onNotify={notify}
          onOpenSettings={() => handleSelectTab("settings")}
        />
      )}

      {activeTab === "analytics" && (
        <AnalyticsView
          analytics={ops.analytics}
          currency={session.preferences.currency}
        />
      )}

      {activeTab === "shipments" &&
        (showDetailView ? (
          <ConversationView
            detail={ops.detail}
            currency={session.preferences.currency}
            manualReply={ops.manualReply}
            onManualReplyChange={ops.setManualReply}
            onSendOperatorReply={ops.sendOperatorReply}
            onToggleTakeover={ops.toggleTakeover}
            onStepSla={ops.stepSla}
            onBack={() => setShowDetailView(false)}
            onOpenInSimulator={handleOpenInSimulator}
          />
        ) : (
          <ShipmentsTable
            shipments={ops.shipments}
            filters={ops.filters}
            filterOptions={ops.filterOptions}
            selectedAwb={ops.selectedAwb}
            onFiltersChange={ops.setFilters}
            onApplyFilters={ops.refreshOps}
            onSelectShipment={(awb) => handleOpenShipment(awb, true)}
            onOpenLiveAgent={() => handleSelectTab("live")}
          />
        ))}

      {activeTab === "simulator" && (
        <CustomerSimulator
          awb={sim.simAwb}
          threads={sim.simThreads}
          threadsLoading={sim.simThreadsLoading}
          chatLoading={sim.simChatLoading}
          sending={sim.simSending}
          simState={sim.simState}
          simInput={sim.simInput}
          showAddrForm={sim.showAddrForm}
          addrForm={sim.addrForm}
          onAwbChange={sim.setSimAwb}
          onLoadChat={sim.loadSimChat}
          onRefreshThreads={() =>
            sim.loadSimThreads({ autoLoadSelected: true, showToast: true })
          }
          onSimInputChange={sim.setSimInput}
          onToggleAddrForm={sim.setShowAddrForm}
          onAddrFormChange={sim.setAddrForm}
          onSendTurn={sim.sendSimTurn}
          onInspectInOps={(awb) => handleOpenShipment(awb, true)}
          showRoutingInspector={session.preferences.showRoutingInspector}
        />
      )}

      {activeTab === "settings" && (
        <SettingsView
          adminEmail={session.adminEmail}
          preferences={session.preferences}
          onUpdatePreferences={session.handleUpdatePreferences}
          queueSnapshot={ops.queueSnapshot}
          pauseBusy={ops.pauseBusy}
          onTogglePause={ops.handleTogglePause}
          onLogout={session.logout}
        />
      )}
    </OpsShell>
  );
}
