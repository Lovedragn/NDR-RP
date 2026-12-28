"use client";

import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import { EMPTY_ADDR_FORM } from "../lib/data";

export function useChatSimulator({
  token,
  activeTab,
  client = api,
  onNotify,
  onTurnComplete
} = {}) {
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

  async function loadSimChat(awb = simAwb) {
    const trimmed = (awb || "").trim();
    if (!trimmed) return;
    const seq = ++chatLoadSeqRef.current;
    setSimChatLoading(true);
    try {
      const data = await client.getChat(trimmed);
      if (seq !== chatLoadSeqRef.current) return;
      setSimState(data);
    } catch (err) {
      if (seq !== chatLoadSeqRef.current) return;
      setSimState(null);
      onNotify?.(err.message || "Failed to load conversation");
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
      const list = await client.getChatThreads({ limit: 10, status: "NDR_OPEN" });
      if (seq !== threadsLoadSeqRef.current) return;
      const rows = Array.isArray(list) ? list : [];
      setSimThreads(rows);

      if (showToast) {
        onNotify?.(`Loaded ${rows.length} fresh NDR_OPEN thread(s)`);
      }

      if (autoLoadSelected) {
        const target =
          simAwb && rows.some((r) => r.awb === simAwb)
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
      onNotify?.(err.message || "Failed to load threads from database");
    } finally {
      if (seq === threadsLoadSeqRef.current) {
        setSimThreadsLoading(false);
      }
    }
  }

  async function sendSimTurn(payload) {
    const activeAwb = (simAwb || "").trim();
    if (!activeAwb || simSending) return;
    setSimSending(true);
    try {
      await client.sendChatTurn({ awb: activeAwb, ...payload });
      setSimInput("");
      if (payload.contentType === "ADDRESS_FORM") {
        setShowAddrForm(false);
        setAddrForm(EMPTY_ADDR_FORM);
      }
      await Promise.all([
        loadSimChat(activeAwb),
        loadSimThreads(),
        onTurnComplete?.()
      ]);
    } catch (err) {
      onNotify?.(err.message || "Failed to send message");
    } finally {
      setSimSending(false);
    }
  }

  function resetForAwb(awb) {
    setSimAwb(awb);
    setShowAddrForm(false);
    setAddrForm(EMPTY_ADDR_FORM);
  }

  useEffect(() => {
    if (token && activeTab === "simulator") {
      loadSimThreads({ autoLoadSelected: true });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [token, activeTab]);

  return {
    simThreads,
    simThreadsLoading,
    simAwb,
    setSimAwb,
    simState,
    simChatLoading,
    simSending,
    simInput,
    setSimInput,
    showAddrForm,
    setShowAddrForm,
    addrForm,
    setAddrForm,
    loadSimChat,
    loadSimThreads,
    sendSimTurn,
    resetForAwb
  };
}
