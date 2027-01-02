"use client";

import { useCallback, useEffect, useState } from "react";
import { api } from "../lib/api";
import { useOpsStream } from "./useOpsStream";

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

export function useOpsConsole({ token, client = api, onUnauthorized, onNotify } = {}) {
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

  const handleQueueSnapshot = useCallback((nextSnapshot) => {
    if (nextSnapshot) setQueueSnapshot(nextSnapshot);
  }, []);

  const handleAnalyticsDirty = useCallback(() => {
    if (!token) return;
    client
      .getAnalytics()
      .then((a) => {
        if (a) setAnalytics(a);
      })
      .catch(() => {});
  }, [token, client]);

  const { status: streamStatus } = useOpsStream({
    token,
    client,
    enabled: Boolean(token),
    onQueueSnapshot: handleQueueSnapshot,
    onAnalyticsDirty: handleAnalyticsDirty,
    onUnauthorized
  });

  useEffect(() => {
    if (!token) return;
    refreshOps();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [token]);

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
    streamStatus,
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
