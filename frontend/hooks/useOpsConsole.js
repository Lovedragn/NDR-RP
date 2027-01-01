"use client";

import { useCallback, useEffect, useState } from "react";
import { api } from "../lib/api";
import { OPS_POLL_INTERVAL_MS } from "../lib/config";

const INITIAL_FILTER_OPTIONS = {
  brands: [],
  reasons: [],
  statuses: [],
  languages: []
};

const INITIAL_FILTERS = {
  q: "",
  brand: "",
  reason: "",
  status: "",
  language: "",
  date: "",
  sortBy: "updatedAt",
  sortDir: "desc"
};

export function useOpsConsole({ token, activeTab, client = api, onNotify } = {}) {
  const [analytics, setAnalytics] = useState(null);
  const [shipments, setShipments] = useState([]);
  const [filterOptions, setFilterOptions] = useState(INITIAL_FILTER_OPTIONS);
  const [queueSnapshot, setQueueSnapshot] = useState(null);
  const [pauseBusy, setPauseBusy] = useState(false);
  const [filters, setFilters] = useState(INITIAL_FILTERS);
  const [selectedAwb, setSelectedAwb] = useState("");
  const [detail, setDetail] = useState(null);
  const [manualReply, setManualReply] = useState("");

  const refreshOps = useCallback(
    async (currentFilters = filters) => {
      if (!token) return;
      try {
        const [a, s, q, f] = await Promise.all([
          client.getAnalytics(),
          client.getShipments(currentFilters),
          client.getQueue().catch(() => null),
          client.getShipmentFilters().catch(() => null)
        ]);
        setAnalytics(a);
        setShipments(s || []);
        if (q) setQueueSnapshot(q);
        if (f) setFilterOptions(f);
        if (selectedAwb) {
          const d = await client.getShipmentDetail(selectedAwb);
          setDetail(d);
        }
      } catch (err) {
        if (err.status !== 401) onNotify?.(err.message);
      }
    },
    [token, client, filters, selectedAwb, onNotify]
  );

  useEffect(() => {
    if (!token) return;
    refreshOps();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [token]);

  // Lightweight 5s queue refresh on Overview tab
  useEffect(() => {
    if (!token || activeTab !== "dashboard") return;
    const interval = setInterval(() => {
      client
        .getQueue()
        .then((q) => {
          if (q) setQueueSnapshot(q);
        })
        .catch(() => {});
    }, OPS_POLL_INTERVAL_MS);
    return () => clearInterval(interval);
  }, [token, activeTab, client]);

  // Keep Analytics live when tab is opened and every 5s while viewing it
  useEffect(() => {
    if (!token || activeTab !== "analytics") return;
    const fetchAnalytics = () => {
      client
        .getAnalytics()
        .then((a) => {
          if (a) setAnalytics(a);
        })
        .catch(() => {});
    };
    fetchAnalytics();
    const interval = setInterval(fetchAnalytics, OPS_POLL_INTERVAL_MS);
    return () => clearInterval(interval);
  }, [token, activeTab, client]);

  async function handleTogglePause() {
    if (!token || pauseBusy) return;
    setPauseBusy(true);
    try {
      const nextPaused = !queueSnapshot?.paused;
      const res = await client.setQueuePaused(nextPaused);
      if (res?.snapshot) {
        setQueueSnapshot(res.snapshot);
      }
      onNotify?.(
        res?.paused
          ? "NDR Intake Pause enabled (polling & workers paused)"
          : "NDR Intake resumed"
      );
    } catch (err) {
      onNotify?.(err.message || "Failed to toggle pause");
    } finally {
      setPauseBusy(false);
    }
  }

  async function openShipment(awb) {
    setSelectedAwb(awb);
    try {
      const d = await client.getShipmentDetail(awb);
      setDetail(d);
    } catch (err) {
      if (err.status !== 401) onNotify?.(err.message);
    }
  }

  async function toggleTakeover(conv) {
    try {
      await client.setConversationTakeover(conv.id, !conv.humanTakeover);
      await openShipment(conv.awb);
      onNotify?.(
        !conv.humanTakeover
          ? "Human Takeover enabled (bot paused)"
          : "Bot resumed"
      );
    } catch (err) {
      if (err.status !== 401) onNotify?.(err.message);
    }
  }

  async function sendOperatorReply(conv) {
    if (!manualReply.trim()) return;
    try {
      await client.sendOperatorReply(conv.id, manualReply);
      setManualReply("");
      await openShipment(conv.awb);
      onNotify?.("Operator message sent");
    } catch (err) {
      if (err.status !== 401) onNotify?.(err.message);
    }
  }

  async function stepSla(conv) {
    try {
      await client.stepConversationSla(conv.id);
      await openShipment(conv.awb);
      await refreshOps();
      onNotify?.("SLA reminder stepped");
    } catch (err) {
      if (err.status !== 401) onNotify?.(err.message);
    }
  }

  return {
    analytics,
    shipments,
    filterOptions,
    queueSnapshot,
    setQueueSnapshot,
    pauseBusy,
    filters,
    setFilters,
    selectedAwb,
    detail,
    manualReply,
    setManualReply,
    refreshOps,
    handleTogglePause,
    openShipment,
    toggleTakeover,
    sendOperatorReply,
    stepSla
  };
}
