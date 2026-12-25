"use client";

import { Paperclip, Send } from "lucide-react";

/**
 * Authentic light-mode WhatsApp-style customer chat simulator.
 * Policy invariants:
 * - Text-only gate ("Please reply in text", 0 AI tokens for attachments)
 * - Structured address form checks pincode serviceability before TMS write
 * - NO "Talk to human" button anywhere in this component
 */
export default function CustomerSimulator({
  awb,
  simState,
  simInput,
  showAddrForm,
  addrForm,
  onAwbChange,
  onLoadChat,
  onSimInputChange,
  onToggleAddrForm,
  onAddrFormChange,
  onSendTurn
}) {
  return (
    <div className="mx-auto max-w-lg space-y-3">
      <div className="flex gap-2">
        <input
          aria-label="AWB number"
          placeholder="Enter AWB (e.g. DLV123456)"
          value={awb}
          onChange={(e) => onAwbChange(e.target.value)}
          className="focus-ring flex-1 rounded-lg border border-slate-300 bg-white px-3 py-2 font-mono text-xs text-slate-900 placeholder:text-slate-400"
        />
        <button
          type="button"
          onClick={() => onLoadChat(awb)}
          className="focus-ring rounded-lg bg-emerald-600 px-4 py-2 text-xs font-semibold text-white transition hover:bg-emerald-700"
        >
          Load Chat
        </button>
      </div>

      <div className="overflow-hidden rounded-2xl border border-slate-200 bg-whatsapp-canvas shadow-elevated">
        {/* WhatsApp header */}
        <div className="flex items-center justify-between bg-whatsapp-header px-4 py-3 text-white">
          <div className="min-w-0">
            <div className="truncate text-sm font-semibold">
              {simState?.brandName || "Dellivery NDR Assistant"}
            </div>
            <div className="truncate text-[11px] text-emerald-100">
              {simState
                ? `${simState.awb} · ${simState.status} · lang: ${simState.language}`
                : "Text-only WhatsApp simulator"}
            </div>
          </div>
          <span className="shrink-0 rounded-full bg-white/15 px-2.5 py-0.5 text-[11px] font-medium text-white">
            Text-Only
          </span>
        </div>

        {/* Message canvas */}
        <div className="h-[380px] space-y-2.5 overflow-y-auto p-4">
          {(simState?.messages || []).map((m) => (
            <div
              key={m.id}
              className={`max-w-[85%] whitespace-pre-wrap rounded-xl px-3.5 py-2 text-xs leading-relaxed text-slate-900 shadow-panel ${
                m.direction === "INBOUND"
                  ? "ml-auto bg-whatsapp-bubble"
                  : "mr-auto bg-white"
              }`}
            >
              {m.bodyMasked}
            </div>
          ))}
          {!simState && (
            <div className="mt-20 text-center text-xs text-slate-600">
              Load an AWB or trigger a sandbox NDR from the Demo Panel.
            </div>
          )}
        </div>

        {/* Structured address update form (pincode checked first) */}
        {showAddrForm && (
          <div className="space-y-2 border-t border-slate-200 bg-white p-3">
            <div className="text-[11px] font-semibold text-slate-700">
              Structured Address Update (pincode checked before write)
            </div>
            <div className="grid grid-cols-2 gap-2">
              <input
                aria-label="Address line 1"
                placeholder="Line 1"
                value={addrForm.line1}
                onChange={(e) => onAddrFormChange({ ...addrForm, line1: e.target.value })}
                className="focus-ring rounded-md border border-slate-300 px-2.5 py-1.5 text-xs"
              />
              <input
                aria-label="Landmark"
                placeholder="Landmark"
                value={addrForm.landmark}
                onChange={(e) => onAddrFormChange({ ...addrForm, landmark: e.target.value })}
                className="focus-ring rounded-md border border-slate-300 px-2.5 py-1.5 text-xs"
              />
              <input
                aria-label="City"
                placeholder="City"
                value={addrForm.city}
                onChange={(e) => onAddrFormChange({ ...addrForm, city: e.target.value })}
                className="focus-ring rounded-md border border-slate-300 px-2.5 py-1.5 text-xs"
              />
              <input
                aria-label="6-digit Pincode"
                placeholder="6-digit Pincode"
                value={addrForm.pincode}
                onChange={(e) => onAddrFormChange({ ...addrForm, pincode: e.target.value })}
                className="focus-ring rounded-md border border-slate-300 px-2.5 py-1.5 font-mono text-xs"
              />
            </div>
            <div className="flex justify-end gap-2 pt-0.5">
              <button
                type="button"
                onClick={() => onToggleAddrForm(false)}
                className="focus-ring rounded-md px-2.5 py-1 text-xs text-slate-600 hover:bg-slate-100"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() =>
                  onSendTurn({
                    contentType: "ADDRESS_FORM",
                    text: "",
                    addressForm: addrForm
                  })
                }
                className="focus-ring rounded-md bg-emerald-600 px-3 py-1 text-xs font-semibold text-white hover:bg-emerald-700"
              >
                Check Pincode &amp; Submit
              </button>
            </div>
          </div>
        )}

        {/* Quick reply chips (explicitly NO "Talk to human" button) */}
        <div className="flex flex-wrap gap-1.5 border-t border-slate-200 bg-slate-50 px-3 py-2">
          <button
            type="button"
            onClick={() => onToggleAddrForm(!showAddrForm)}
            className="focus-ring rounded-full border border-slate-300 bg-white px-2.5 py-1 text-[11px] font-medium text-slate-700 transition hover:bg-slate-100"
          >
            Update Address
          </button>
          <button
            type="button"
            onClick={() => onSendTurn({ contentType: "TEXT", text: "YES" })}
            className="focus-ring rounded-full border border-emerald-200 bg-emerald-50 px-2.5 py-1 text-[11px] font-medium text-emerald-800 transition hover:bg-emerald-100"
          >
            Reply YES
          </button>
          <button
            type="button"
            onClick={() => onSendTurn({ contentType: "TEXT", text: "STOP" })}
            className="focus-ring rounded-full border border-rose-200 bg-rose-50 px-2.5 py-1 text-[11px] font-medium text-rose-800 transition hover:bg-rose-100"
          >
            Reply STOP
          </button>
          <button
            type="button"
            onClick={() => onSendTurn({ contentType: "IMAGE", text: "photo.png" })}
            className="focus-ring inline-flex items-center gap-1 rounded-full border border-slate-300 bg-white px-2.5 py-1 text-[11px] font-medium text-slate-700 transition hover:bg-slate-100"
            title="Test text-only privacy gate"
          >
            <Paperclip className="h-3 w-3" />
            Send Image Test
          </button>
        </div>

        {/* Message composer */}
        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (!simInput.trim()) return;
            onSendTurn({ contentType: "TEXT", text: simInput });
          }}
          className="flex items-center gap-2 border-t border-slate-200 bg-white p-2.5"
        >
          <input
            aria-label="Customer message"
            value={simInput}
            onChange={(e) => onSimInputChange(e.target.value)}
            placeholder="Type in English, Hindi, Hinglish, or Tamil..."
            className="focus-ring flex-1 rounded-full border border-slate-300 bg-white px-3.5 py-2 text-xs text-slate-900 placeholder:text-slate-400"
          />
          <button
            type="submit"
            aria-label="Send message"
            className="focus-ring flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-whatsapp-header text-white transition hover:bg-whatsapp-headerHover"
          >
            <Send className="h-4 w-4" />
          </button>
        </form>
      </div>
    </div>
  );
}
