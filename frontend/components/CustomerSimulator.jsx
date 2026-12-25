"use client";

import { useState } from "react";
import { ArrowLeft, ArrowUpRight, Paperclip, Send } from "lucide-react";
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

/**
 * Standalone full-screen 3-pane Customer Chat Simulator.
 * Policy invariants:
 * - Text-only gate ("Please reply in text", 0 AI tokens for attachments)
 * - Structured address form checks pincode serviceability before TMS write
 * - NO "Talk to human" button anywhere in this component
 */
export default function CustomerSimulator({
  awb,
  shipments = [],
  simState,
  simInput,
  showAddrForm,
  addrForm,
  onAwbChange,
  onLoadChat,
  onSimInputChange,
  onToggleAddrForm,
  onAddrFormChange,
  onSendTurn,
  onBackToOps,
  onInspectInOps
}) {
  const [rightTab, setRightTab] = useState("inspector");

  function selectThread(nextAwb) {
    onAwbChange(nextAwb);
    onLoadChat(nextAwb);
  }

  const activeLang =
    LANG_LABELS[simState?.language] ||
    (simState?.language || "en").toUpperCase();

  return (
    <div className="flex h-screen flex-col overflow-hidden bg-white text-zinc-950">
      {/* Standalone top bar matching localhost:3001 /simulator */}
      <header className="flex min-h-16 shrink-0 flex-wrap items-center justify-between gap-3 border-b border-zinc-200 bg-white px-4 py-3 sm:px-6">
        <div className="flex min-w-0 items-center gap-3">
          {onBackToOps && (
            <Button size="sm" variant="secondary" onClick={onBackToOps}>
              <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
              Ops console
            </Button>
          )}
          <div className="min-w-0">
            <h1 className="truncate text-base font-semibold tracking-[-0.02em] text-zinc-950">
              Customer Simulator
            </h1>
            <p className="truncate text-xs text-zinc-500">
              Dual Gemini routing &amp; Java policy gates · Text-only privacy mode
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <StatusPill className="border-zinc-200 bg-zinc-50 text-zinc-700">
            {activeLang}
          </StatusPill>
          {onInspectInOps && awb && (
            <Button
              size="sm"
              variant="primary"
              onClick={() => onInspectInOps(awb)}
            >
              Inspect in Ops
              <ArrowUpRight className="h-3.5 w-3.5" aria-hidden="true" />
            </Button>
          )}
        </div>
      </header>

      {/* 3-Column Split Layout */}
      <div className="grid min-h-0 flex-1 grid-cols-1 lg:grid-cols-12">
        {/* Left Pane: Shipment threads */}
        <aside className="flex min-h-0 flex-col border-b border-zinc-200 bg-white lg:col-span-3 lg:border-b-0 lg:border-r">
          <div className="border-b border-zinc-200 px-4 py-3">
            <h2 className="text-xs font-semibold uppercase tracking-wider text-zinc-500">
              Shipment threads
            </h2>
            <div className="mt-2.5 flex gap-1.5">
              <input
                aria-label="AWB number"
                placeholder="Enter AWB..."
                value={awb}
                onChange={(e) => onAwbChange(e.target.value)}
                className="h-8 min-w-0 flex-1 rounded-md border border-zinc-200 bg-white px-2.5 text-xs text-zinc-950 placeholder:text-zinc-400 tabular-nums focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
              />
              <Button
                variant="secondary"
                size="sm"
                onClick={() => onLoadChat(awb)}
                className="h-8 px-2.5"
              >
                Load
              </Button>
            </div>
          </div>

          <div className="max-h-48 flex-1 divide-y divide-zinc-200 overflow-y-auto lg:max-h-none">
            {shipments.map((s) => {
              const active = awb === s.awb;
              return (
                <button
                  key={s.id || s.awb}
                  type="button"
                  onClick={() => selectThread(s.awb)}
                  className={`block w-full px-4 py-3 text-left transition-colors ${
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
            })}
            {shipments.length === 0 && (
              <div className="px-4 py-8 text-center text-xs text-zinc-500">
                No shipments loaded yet. Enter an AWB or trigger a sandbox NDR.
              </div>
            )}
          </div>
        </aside>

        {/* Center Pane: Chat Window */}
        <section className="flex min-h-[420px] flex-col bg-white lg:col-span-6 lg:min-h-0">
          {/* Chat header */}
          <div className="flex shrink-0 items-center justify-between border-b border-zinc-200 px-5 py-3">
            <div className="min-w-0">
              <div className="flex items-center gap-2">
                <span
                  className="h-2 w-2 rounded-full bg-emerald-600"
                  aria-hidden="true"
                />
                <span className="truncate text-sm font-semibold text-zinc-950">
                  {simState?.brandName || "Dellivery Support"}
                </span>
              </div>
              <p className="mt-0.5 truncate text-[11px] text-zinc-500 tabular-nums">
                {simState
                  ? `${simState.awb} · ${simState.status} · lang: ${simState.language}`
                  : "Select a shipment thread to start simulating"}
              </p>
            </div>
            <StatusPill className="border-zinc-200 bg-zinc-50 text-zinc-800">
              Text-Only
            </StatusPill>
          </div>

          {/* Message canvas */}
          <div className="flex-1 space-y-3 overflow-y-auto bg-white p-5">
            {(simState?.messages || []).map((m) => (
              <div
                key={m.id}
                className={`max-w-[82%] whitespace-pre-wrap rounded-md border px-3.5 py-2.5 text-xs leading-relaxed ${
                  m.direction === "INBOUND"
                    ? "ml-auto border-zinc-950 bg-zinc-950 text-white"
                    : "mr-auto border-zinc-200 bg-zinc-50 text-zinc-950"
                }`}
              >
                {m.bodyMasked}
              </div>
            ))}
            {!simState && (
              <div className="flex h-full items-center justify-center text-center text-xs text-zinc-500">
                Choose a shipment thread on the left or load an AWB to begin.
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
                  placeholder="Line 1"
                  value={addrForm.line1}
                  onChange={(e) =>
                    onAddrFormChange({ ...addrForm, line1: e.target.value })
                  }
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
                  placeholder="City"
                  value={addrForm.city}
                  onChange={(e) =>
                    onAddrFormChange({ ...addrForm, city: e.target.value })
                  }
                  className="h-9 rounded-md border border-zinc-200 bg-white px-2.5 text-xs focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
                />
                <input
                  aria-label="6-digit Pincode"
                  placeholder="6-digit Pincode"
                  value={addrForm.pincode}
                  onChange={(e) =>
                    onAddrFormChange({ ...addrForm, pincode: e.target.value })
                  }
                  className="h-9 rounded-md border border-zinc-200 bg-white px-2.5 text-xs tabular-nums focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
                />
              </div>
              <div className="flex justify-end gap-2 pt-0.5">
                <Button
                  size="sm"
                  variant="secondary"
                  onClick={() => onToggleAddrForm(false)}
                >
                  Cancel
                </Button>
                <Button
                  size="sm"
                  variant="primary"
                  onClick={() =>
                    onSendTurn({
                      contentType: "ADDRESS_FORM",
                      text: "",
                      addressForm: addrForm
                    })
                  }
                >
                  Check Pincode &amp; Submit
                </Button>
              </div>
            </div>
          )}

          {/* Quick reply chips (explicitly NO "Talk to human" button) */}
          <div className="flex shrink-0 flex-wrap gap-1.5 border-t border-zinc-200 bg-white px-4 py-2.5">
            <button
              type="button"
              onClick={() => onToggleAddrForm(!showAddrForm)}
              className="rounded border border-zinc-200 bg-white px-2.5 py-1 text-[11px] font-medium text-zinc-900 transition-colors hover:border-zinc-300 hover:bg-zinc-50"
            >
              Update Address
            </button>
            <button
              type="button"
              onClick={() => onSendTurn({ contentType: "TEXT", text: "YES" })}
              className="rounded border border-emerald-200 bg-white px-2.5 py-1 text-[11px] font-medium text-emerald-800 transition-colors hover:bg-emerald-50"
            >
              Reply YES
            </button>
            <button
              type="button"
              onClick={() => onSendTurn({ contentType: "TEXT", text: "STOP" })}
              className="rounded border border-rose-200 bg-white px-2.5 py-1 text-[11px] font-medium text-rose-800 transition-colors hover:bg-rose-50"
            >
              Reply STOP
            </button>
            <button
              type="button"
              onClick={() =>
                onSendTurn({ contentType: "IMAGE", text: "photo.png" })
              }
              className="inline-flex items-center gap-1 rounded border border-zinc-200 bg-white px-2.5 py-1 text-[11px] font-medium text-zinc-900 transition-colors hover:border-zinc-300 hover:bg-zinc-50"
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
              if (!simInput.trim()) return;
              onSendTurn({ contentType: "TEXT", text: simInput });
            }}
            className="flex shrink-0 items-center gap-2 border-t border-zinc-200 bg-white p-3.5"
          >
            <input
              aria-label="Customer message"
              value={simInput}
              onChange={(e) => onSimInputChange(e.target.value)}
              placeholder="Type in English, Hindi, Hinglish, or Tamil..."
              className="h-10 flex-1 rounded-md border border-zinc-200 bg-white px-3 text-xs text-zinc-950 placeholder:text-zinc-400 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
            />
            <Button
              type="submit"
              variant="primary"
              size="md"
              aria-label="Send message"
              className="h-10 px-4"
            >
              <Send className="h-4 w-4" aria-hidden="true" />
              Send
            </Button>
          </form>
        </section>

        {/* Right Pane: Routing inspector / Testing panel tabs */}
        <aside className="flex min-h-0 flex-col border-t border-zinc-200 bg-white lg:col-span-3 lg:border-l lg:border-t-0">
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
                      Open <span className="font-medium text-zinc-950">Inspect in Ops</span> in the top bar to see the full ADR 0003 AI token cost ledger and audit timeline for this thread.
                    </div>
                  </>
                ) : (
                  <div className="rounded-md border border-dashed border-zinc-200 p-6 text-center text-xs text-zinc-500">
                    Load a shipment thread and send a message to inspect live thread metadata.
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
                    disabled={!awb}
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
    </div>
  );
}
