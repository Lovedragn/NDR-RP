"use client";

import { useEffect, useRef, useState } from "react";
import {
  ArrowUpRight,
  Loader2,
  Paperclip,
  RefreshCw,
  Send
} from "lucide-react";
import StatusBadge from "./StatusBadge";
import { Button, StatusPill } from "./ui";

const QUICK_SCENARIOS = [
  {
    label: "Confirm yes (YES)",
    tag: "JAVA_GATE",
    payload: { contentType: "TEXT", text: "YES" }
  },
  {
    label: "Explicit opt-out (STOP)",
    tag: "JAVA_GATE",
    payload: { contentType: "TEXT", text: "STOP" }
  },
  {
    label: "Image attachment gate",
    tag: "TEXT_ONLY",
    payload: { contentType: "IMAGE", text: "photo.png" }
  },
  {
    label: "Reschedule tomorrow (EN)",
    tag: "AI_ROUTE",
    payload: { contentType: "TEXT", text: "Please deliver tomorrow evening after 6pm" }
  },
  {
    label: "Reschedule tomorrow (HI)",
    tag: "AI_ROUTE",
    payload: { contentType: "TEXT", text: "कल शाम को डिलीवरी कर दीजिए" }
  },
  {
    label: "Reschedule Hinglish",
    tag: "AI_ROUTE",
    payload: { contentType: "TEXT", text: "Kal shaam ko deliver kar do please" }
  },
  {
    label: "Reschedule Tamil",
    tag: "AI_ROUTE",
    payload: { contentType: "TEXT", text: "நாளை மாலை டெலிவரி செய்யுங்கள்" }
  },
  {
    label: "Cash not ready / prepaid",
    tag: "AI_ROUTE",
    payload: { contentType: "TEXT", text: "Cash not ready today, can I pay online?" }
  },
  {
    label: "Wrong address report",
    tag: "AI_ROUTE",
    payload: { contentType: "TEXT", text: "My address is wrong, I need to update it" }
  },
  {
    label: "Order not recognized",
    tag: "AI_ROUTE",
    payload: { contentType: "TEXT", text: "I never placed this order" }
  }
];

const LANG_LABELS = {
  en: "English",
  hi: "हिन्दी",
  hinglish: "Hinglish",
  ta: "தமிழ்"
};

function formatMessageTime(iso) {
  if (!iso) return "";
  try {
    return new Date(iso).toLocaleTimeString([], {
      hour: "2-digit",
      minute: "2-digit"
    });
  } catch {
    return "";
  }
}

/**
 * 3-pane Chat Simulator inside OpsShell with gap-6 hairline cards matching Overview & Analytics.
 * Reads top 10 NDR shipments that already have a Starter Message saved in PostgreSQL.
 *
 * Policy invariants:
 * - Text-only gate ("Please reply in text", 0 AI tokens for attachments)
 * - Structured address form validates fields and checks pincode serviceability before TMS write
 * - NO "Talk to human" button anywhere in this component
 */
export default function CustomerSimulator({
  awb,
  threads = [],
  threadsLoading = false,
  chatLoading = false,
  sending = false,
  simState,
  simInput,
  showAddrForm,
  addrForm,
  onAwbChange,
  onLoadChat,
  onRefreshThreads,
  onSimInputChange,
  onToggleAddrForm,
  onAddrFormChange,
  onSendTurn,
  onInspectInOps
}) {
  const [rightTab, setRightTab] = useState("inspector");
  const [addrError, setAddrError] = useState("");
  const messagesEndRef = useRef(null);

  const messageCount = simState?.messages?.length ?? 0;

  useEffect(() => {
    if (messagesEndRef.current) {
      messagesEndRef.current.scrollIntoView({ behavior: "smooth", block: "end" });
    }
  }, [simState?.awb, messageCount]);

  function selectThread(nextAwb) {
    setAddrError("");
    onToggleAddrForm(false);
    onAddrFormChange({ line1: "", landmark: "", city: "", pincode: "" });
    onAwbChange(nextAwb);
    onLoadChat(nextAwb);
  }

  function handleLoadManual() {
    const trimmed = (awb || "").trim();
    if (!trimmed) return;
    setAddrError("");
    onToggleAddrForm(false);
    onAddrFormChange({ line1: "", landmark: "", city: "", pincode: "" });
    onAwbChange(trimmed);
    onLoadChat(trimmed);
  }

  function handleAddressSubmit() {
    const line1 = (addrForm.line1 || "").trim();
    const city = (addrForm.city || "").trim();
    const pincode = (addrForm.pincode || "").trim();

    if (!line1) {
      setAddrError("Address line 1 is required.");
      return;
    }
    if (!city) {
      setAddrError("City is required.");
      return;
    }
    if (!/^\d{6}$/.test(pincode)) {
      setAddrError("Enter a valid 6-digit pincode.");
      return;
    }

    setAddrError("");
    onSendTurn({
      contentType: "ADDRESS_FORM",
      text: "",
      addressForm: {
        line1,
        landmark: (addrForm.landmark || "").trim(),
        city,
        pincode
      }
    });
  }

  const activeLang =
    LANG_LABELS[simState?.language] ||
    (simState?.language || "en").toUpperCase();

  const hasConversation = Boolean(simState && simState.status && simState.status !== "NONE");
  const isOptedOut = Boolean(simState?.optedOut || simState?.status === "OPTED_OUT");
  const interactionsDisabled = !hasConversation || isOptedOut || chatLoading || sending;

  return (
    <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
      {/* Left Pane: Top 10 Starter-Message-sent Shipment threads from Postgres */}
      <aside className="flex flex-col overflow-hidden rounded-lg border border-zinc-200 bg-white lg:col-span-3 lg:h-[calc(100vh-8rem)] lg:min-h-[560px]">
        <div className="border-b border-zinc-200 px-5 py-3.5">
          <div className="flex items-center justify-between gap-2">
            <div>
              <h2 className="text-sm font-semibold text-zinc-950">
                Shipment threads
              </h2>
              <p className="mt-0.5 text-[11px] text-zinc-500">
                Latest 10 with Starter Message sent
              </p>
            </div>
            <Button
              variant="secondary"
              size="sm"
              onClick={onRefreshThreads}
              disabled={threadsLoading}
              aria-label="Refresh threads from database"
              title="Refresh top 10 threads from PostgreSQL"
              className="h-8 px-2.5"
            >
              <RefreshCw
                className={`h-3.5 w-3.5 ${threadsLoading ? "animate-spin" : ""}`}
                aria-hidden="true"
              />
            </Button>
          </div>

          <div className="mt-3 flex gap-1.5">
            <input
              aria-label="AWB number"
              placeholder="Enter AWB..."
              value={awb}
              onChange={(e) => onAwbChange(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") {
                  e.preventDefault();
                  handleLoadManual();
                }
              }}
              className="h-8 min-w-0 flex-1 rounded-md border border-zinc-200 bg-white px-2.5 text-xs text-zinc-950 placeholder:text-zinc-400 tabular-nums focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
            />
            <Button
              variant="secondary"
              size="sm"
              onClick={handleLoadManual}
              disabled={!awb?.trim() || chatLoading}
              className="h-8 px-2.5"
            >
              Load
            </Button>
          </div>
        </div>

        <div className="max-h-64 flex-1 divide-y divide-zinc-200 overflow-y-auto lg:max-h-none">
          {threadsLoading && threads.length === 0 ? (
            <div className="flex items-center justify-center gap-2 px-4 py-10 text-xs text-zinc-500">
              <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" />
              Loading threads...
            </div>
          ) : (
            threads.map((s) => {
              const active = awb === s.awb;
              return (
                <button
                  key={s.id || s.awb}
                  type="button"
                  onClick={() => selectThread(s.awb)}
                  className={`block w-full px-5 py-3 text-left transition-colors ${
                    active ? "bg-zinc-50" : "hover:bg-zinc-50/70"
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="flex items-center gap-1.5">
                      <span
                        className={`h-1.5 w-1.5 rounded-full ${
                          active ? "bg-blue-600" : "bg-zinc-300"
                        }`}
                        aria-hidden="true"
                      />
                      <span className="font-mono-data text-xs font-semibold text-zinc-950">
                        {s.awb}
                      </span>
                    </span>
                    <span className="text-[10px] font-medium uppercase text-zinc-500">
                      {s.preferredLanguage}
                    </span>
                  </div>
                  <p className="mt-1 truncate text-[11px] text-zinc-600">
                    {s.brandName} · {s.reasonCode}
                  </p>
                  <div className="mt-1.5">
                    <StatusBadge status={s.status} />
                  </div>
                </button>
              );
            })
          )}
          {!threadsLoading && threads.length === 0 && (
            <div className="px-5 py-10 text-center text-xs text-zinc-500">
              No Shipments with a saved Starter Message yet. Check Live Agent once workers send initial outreach.
            </div>
          )}
        </div>
      </aside>

      {/* Center Pane: Chat Window */}
      <section className="flex min-h-[520px] flex-col overflow-hidden rounded-lg border border-zinc-200 bg-white lg:col-span-6 lg:h-[calc(100vh-8rem)] lg:min-h-[560px]">
        {/* Chat header */}
        <div className="flex shrink-0 flex-wrap items-center justify-between gap-2 border-b border-zinc-200 px-5 py-3.5">
          <div className="min-w-0">
            <div className="flex items-center gap-2">
              <span
                className={`h-2 w-2 rounded-full ${
                  isOptedOut
                    ? "bg-rose-500"
                    : hasConversation
                    ? "bg-emerald-600"
                    : "bg-zinc-300"
                }`}
                aria-hidden="true"
              />
              <span className="truncate text-sm font-semibold text-zinc-950">
                {simState?.brandName || "Chat Simulator"}
              </span>
            </div>
            <p className="mt-0.5 truncate text-[11px] text-zinc-500 tabular-nums">
              {simState
                ? `${simState.awb} · ${simState.status} · lang: ${simState.language}`
                : "Select a Shipment thread to start simulating"}
            </p>
          </div>
          <div className="flex items-center gap-2">
            <StatusPill className="border-zinc-200 bg-zinc-50 text-zinc-800">
              Text-Only
            </StatusPill>
            {onInspectInOps && simState?.awb && (
              <Button
                size="sm"
                variant="secondary"
                onClick={() => onInspectInOps(simState.awb)}
                className="h-7 px-2.5 text-[11px]"
              >
                Inspect
                <ArrowUpRight className="h-3 w-3" aria-hidden="true" />
              </Button>
            )}
          </div>
        </div>

        {/* Status banners */}
        {simState && !hasConversation && (
          <div className="shrink-0 border-b border-amber-200 bg-amber-50 px-5 py-2 text-xs text-amber-900">
            No Starter Message conversation exists for <span className="font-mono-data font-medium">{simState.awb}</span> yet. Messaging is disabled until the queue worker creates it.
          </div>
        )}
        {isOptedOut && (
          <div className="shrink-0 border-b border-rose-200 bg-rose-50 px-5 py-2 text-xs text-rose-900">
            This Shipment is permanently <span className="font-semibold">OPTED_OUT</span>. Outbound replies are blocked by policy gate.
          </div>
        )}

        {/* Message canvas */}
        <div className="flex-1 space-y-3 overflow-y-auto bg-white p-5">
          {chatLoading ? (
            <div className="flex h-full items-center justify-center gap-2 text-xs text-zinc-500">
              <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
              Loading conversation...
            </div>
          ) : (simState?.messages || []).length > 0 ? (
            <>
              {(simState?.messages || []).map((m) => {
                const isCustomer = m.direction === "INBOUND";
                const senderLabel = isCustomer
                  ? "Customer"
                  : m.senderType === "OPERATOR"
                  ? "Operator"
                  : "AI Agent";
                const ts = formatMessageTime(m.createdAt);
                return (
                  <div
                    key={m.id}
                    className={`max-w-[82%] rounded-md border px-3.5 py-2.5 text-xs ${
                      isCustomer
                        ? "ml-auto border-zinc-950 bg-zinc-950 text-white"
                        : "mr-auto border-zinc-200 bg-zinc-50 text-zinc-950"
                    }`}
                  >
                    <div
                      className={`mb-1 flex items-center justify-between gap-3 text-[10px] font-medium uppercase tracking-wider ${
                        isCustomer ? "text-zinc-300" : "text-zinc-500"
                      }`}
                    >
                      <span>{senderLabel}</span>
                      <span className="flex items-center gap-1.5 font-mono-data normal-case tracking-normal">
                        {!isCustomer && m.templateKey && (
                          <span className="rounded border border-zinc-200 bg-white px-1 py-0.5 text-[9px] text-zinc-600">
                            {m.templateKey}
                          </span>
                        )}
                        {ts && <span>{ts}</span>}
                      </span>
                    </div>
                    <div className="whitespace-pre-wrap leading-relaxed">
                      {m.bodyMasked}
                    </div>
                  </div>
                );
              })}
              <div ref={messagesEndRef} />
            </>
          ) : (
            <div className="flex h-full items-center justify-center text-center text-xs text-zinc-500">
              {simState
                ? "No messages recorded in this conversation yet."
                : "Choose a Shipment thread on the left or load an AWB to begin."}
            </div>
          )}
        </div>

        {/* Structured address update form (pincode checked first) */}
        {showAddrForm && (
          <div className="shrink-0 space-y-2.5 border-t border-zinc-200 bg-zinc-50 p-4">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-zinc-700">
              Structured Address Update (pincode checked before write)
            </div>
            <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
              <input
                aria-label="Address line 1"
                placeholder="Line 1 *"
                value={addrForm.line1}
                onChange={(e) => {
                  setAddrError("");
                  onAddrFormChange({ ...addrForm, line1: e.target.value });
                }}
                className="h-9 rounded-md border border-zinc-200 bg-white px-2.5 text-xs focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
              />
              <input
                aria-label="Landmark"
                placeholder="Landmark"
                value={addrForm.landmark}
                onChange={(e) =>
                  onAddrFormChange({ ...addrForm, landmark: e.target.value })
                }
                className="h-9 rounded-md border border-zinc-200 bg-white px-2.5 text-xs focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
              />
              <input
                aria-label="City"
                placeholder="City *"
                value={addrForm.city}
                onChange={(e) => {
                  setAddrError("");
                  onAddrFormChange({ ...addrForm, city: e.target.value });
                }}
                className="h-9 rounded-md border border-zinc-200 bg-white px-2.5 text-xs focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
              />
              <input
                aria-label="6-digit Pincode"
                placeholder="6-digit Pincode *"
                maxLength={6}
                value={addrForm.pincode}
                onChange={(e) => {
                  setAddrError("");
                  onAddrFormChange({ ...addrForm, pincode: e.target.value });
                }}
                className="h-9 rounded-md border border-zinc-200 bg-white px-2.5 text-xs tabular-nums focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
              />
            </div>
            {addrError && (
              <p role="alert" className="text-[11px] font-medium text-rose-700">
                {addrError}
              </p>
            )}
            <div className="flex justify-end gap-2 pt-0.5">
              <Button
                size="sm"
                variant="secondary"
                disabled={sending}
                onClick={() => {
                  setAddrError("");
                  onToggleAddrForm(false);
                }}
              >
                Cancel
              </Button>
              <Button
                size="sm"
                variant="primary"
                disabled={interactionsDisabled}
                onClick={handleAddressSubmit}
              >
                {sending ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" />
                ) : null}
                Check Pincode &amp; Submit
              </Button>
            </div>
          </div>
        )}

        {/* Quick reply chips (explicitly NO "Talk to human" button) */}
        <div className="flex shrink-0 flex-wrap gap-1.5 border-t border-zinc-200 bg-white px-4 py-2.5">
          <button
            type="button"
            disabled={interactionsDisabled}
            onClick={() => {
              setAddrError("");
              onToggleAddrForm(!showAddrForm);
            }}
            className="rounded border border-zinc-200 bg-white px-2.5 py-1 text-[11px] font-medium text-zinc-900 transition-colors hover:border-zinc-300 hover:bg-zinc-50 disabled:cursor-not-allowed disabled:opacity-50"
          >
            Update Address
          </button>
          <button
            type="button"
            disabled={interactionsDisabled}
            onClick={() => onSendTurn({ contentType: "TEXT", text: "YES" })}
            className="rounded border border-emerald-200 bg-white px-2.5 py-1 text-[11px] font-medium text-emerald-800 transition-colors hover:bg-emerald-50 disabled:cursor-not-allowed disabled:opacity-50"
          >
            Reply YES
          </button>
          <button
            type="button"
            disabled={interactionsDisabled}
            onClick={() => onSendTurn({ contentType: "TEXT", text: "STOP" })}
            className="rounded border border-rose-200 bg-white px-2.5 py-1 text-[11px] font-medium text-rose-800 transition-colors hover:bg-rose-50 disabled:cursor-not-allowed disabled:opacity-50"
          >
            Reply STOP
          </button>
          <button
            type="button"
            disabled={interactionsDisabled}
            onClick={() =>
              onSendTurn({ contentType: "IMAGE", text: "photo.png" })
            }
            className="inline-flex items-center gap-1 rounded border border-zinc-200 bg-white px-2.5 py-1 text-[11px] font-medium text-zinc-900 transition-colors hover:border-zinc-300 hover:bg-zinc-50 disabled:cursor-not-allowed disabled:opacity-50"
            title="Test text-only privacy gate"
          >
            <Paperclip className="h-3 w-3" aria-hidden="true" />
            Send Image Test
          </button>
        </div>

        {/* Composer */}
        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (interactionsDisabled || !simInput.trim()) return;
            onSendTurn({ contentType: "TEXT", text: simInput.trim() });
          }}
          className="flex shrink-0 items-center gap-2 border-t border-zinc-200 bg-white p-3.5"
        >
          <input
            aria-label="Customer message"
            disabled={interactionsDisabled}
            value={simInput}
            onChange={(e) => onSimInputChange(e.target.value)}
            placeholder={
              isOptedOut
                ? "Opted out — outbound replies blocked"
                : !hasConversation
                ? "Select a Shipment thread with a Starter Message"
                : "Type in English, Hindi, Hinglish, or Tamil..."
            }
            className="h-10 flex-1 rounded-md border border-zinc-200 bg-white px-3 text-xs text-zinc-950 placeholder:text-zinc-400 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200 disabled:cursor-not-allowed disabled:bg-zinc-50"
          />
          <Button
            type="submit"
            variant="primary"
            size="md"
            disabled={interactionsDisabled || !simInput.trim()}
            aria-label="Send message"
            className="h-10 px-4"
          >
            {sending ? (
              <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            ) : (
              <Send className="h-4 w-4" aria-hidden="true" />
            )}
            Send
          </Button>
        </form>
      </section>

      {/* Right Pane: Routing inspector / Testing panel tabs */}
      <aside className="flex flex-col overflow-hidden rounded-lg border border-zinc-200 bg-white lg:col-span-3 lg:h-[calc(100vh-8rem)] lg:min-h-[560px]">
        <div className="grid shrink-0 grid-cols-2 border-b border-zinc-200 text-xs font-medium">
          <button
            type="button"
            onClick={() => setRightTab("inspector")}
            className={`border-b-2 px-3 py-3 text-center transition-colors ${
              rightTab === "inspector"
                ? "border-zinc-950 text-zinc-950"
                : "border-transparent text-zinc-500 hover:text-zinc-900"
            }`}
          >
            Routing inspector
          </button>
          <button
            type="button"
            onClick={() => setRightTab("tests")}
            className={`border-b-2 px-3 py-3 text-center transition-colors ${
              rightTab === "tests"
                ? "border-zinc-950 text-zinc-950"
                : "border-transparent text-zinc-500 hover:text-zinc-900"
            }`}
          >
            Testing panel
          </button>
        </div>

        <div className="flex-1 overflow-y-auto p-4">
          {rightTab === "inspector" ? (
            <div className="space-y-4">
              {simState ? (
                <>
                  <div className="grid grid-cols-2 gap-2.5 text-xs">
                    <div className="rounded-md border border-zinc-200 bg-zinc-50 p-3">
                      <p className="text-[11px] text-zinc-500">Status</p>
                      <p className="mt-1 truncate font-medium text-zinc-950">
                        {simState.status || "—"}
                      </p>
                    </div>
                    <div className="rounded-md border border-zinc-200 bg-zinc-50 p-3">
                      <p className="text-[11px] text-zinc-500">Language</p>
                      <p className="mt-1 font-medium text-zinc-950">
                        {activeLang}
                      </p>
                    </div>
                    <div className="rounded-md border border-zinc-200 bg-zinc-50 p-3">
                      <p className="text-[11px] text-zinc-500">Messages</p>
                      <p className="mt-1 font-mono-data font-medium text-zinc-950">
                        {simState.messages?.length ?? 0}
                      </p>
                    </div>
                    <div className="rounded-md border border-zinc-200 bg-zinc-50 p-3">
                      <p className="text-[11px] text-zinc-500">Privacy gate</p>
                      <p className="mt-1 font-medium text-emerald-700">
                        Text-only
                      </p>
                    </div>
                  </div>

                  {simState.humanTakeover && (
                    <div className="rounded-md border border-amber-200 bg-amber-50 p-3 text-xs text-amber-900">
                      <p className="font-semibold">Human Takeover active</p>
                      <p className="mt-0.5 text-[11px]">
                        Automated AI replies are paused on this thread. Explicit STOP still blocks outbound messages.
                      </p>
                    </div>
                  )}

                  {simState.pendingAction && (
                    <div className="rounded-md border border-zinc-200 bg-white p-3 text-xs">
                      <p className="text-[11px] font-medium text-zinc-500">
                        Pending action
                      </p>
                      <p className="mt-1 font-mono-data text-[11px] text-zinc-900">
                        {simState.pendingAction}
                      </p>
                    </div>
                  )}

                  <div className="rounded-md border border-dashed border-zinc-200 bg-zinc-50/50 p-3.5 text-xs text-zinc-600">
                    Open <span className="font-medium text-zinc-950">Inspect</span> above to view the full ADR 0003 AI token cost ledger and audit timeline for this thread.
                  </div>
                </>
              ) : (
                <div className="rounded-md border border-dashed border-zinc-200 p-6 text-center text-xs text-zinc-500">
                  Load a Shipment thread and send a message to inspect live thread metadata.
                </div>
              )}
            </div>
          ) : (
            <div className="space-y-2">
              <p className="mb-2 text-[11px] text-zinc-500">
                Click any scenario to send a real turn to the active AWB.
              </p>
              {QUICK_SCENARIOS.map((sc) => (
                <button
                  key={sc.label}
                  type="button"
                  disabled={interactionsDisabled}
                  onClick={() => onSendTurn(sc.payload)}
                  className="flex w-full items-center justify-between gap-2 rounded-md border border-zinc-200 bg-white px-3 py-2.5 text-left text-xs transition-colors hover:border-zinc-300 hover:bg-zinc-50 disabled:cursor-not-allowed disabled:opacity-50"
                >
                  <span className="font-medium text-zinc-900">{sc.label}</span>
                  <span className="shrink-0 rounded border border-zinc-200 bg-zinc-50 px-1.5 py-0.5 font-mono-data text-[10px] text-zinc-600">
                    {sc.tag}
                  </span>
                </button>
              ))}
            </div>
          )}
        </div>
      </aside>
    </div>
  );
}
