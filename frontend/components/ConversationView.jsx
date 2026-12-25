"use client";

import { Clock, UserCheck } from "lucide-react";
import StatusBadge from "./StatusBadge";

export default function ConversationView({
  detail,
  manualReply,
  onManualReplyChange,
  onSendOperatorReply,
  onToggleTakeover,
  onStepSla
}) {
  if (!detail) {
    return (
      <div className="rounded-xl border border-dashed border-slate-300 bg-white px-6 py-12 text-center text-xs text-slate-500">
        Select a shipment to inspect masked messages, AI classification, pending action, token costs, timeline, and Human Takeover controls.
      </div>
    );
  }

  const conv = detail.activeConversation;

  return (
    <div className="space-y-4 rounded-xl border border-slate-200 bg-white p-4 shadow-panel">
      {/* Header */}
      <div className="flex flex-wrap items-start justify-between gap-2 border-b border-slate-100 pb-3">
        <div>
          <div className="flex items-center gap-2">
            <h3 className="tabular font-mono text-sm font-semibold text-slate-900">
              {detail.shipment.awb}
            </h3>
            <StatusBadge status={detail.shipment.status} />
          </div>
          <p className="tabular mt-1 text-xs text-slate-500">
            {detail.shipment.brandName} · {detail.shipment.customerPhoneMasked} · Cost:{" "}
            <span className="font-mono font-medium text-slate-700">
              ${Number(detail.totalAiCostUsd || 0).toFixed(6)}
            </span>
          </p>
        </div>

        {conv && (
          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => onStepSla(conv)}
              className="focus-ring inline-flex items-center gap-1 rounded-lg border border-amber-200 bg-amber-50 px-2.5 py-1 text-[11px] font-medium text-amber-800 transition hover:bg-amber-100"
            >
              <Clock className="h-3 w-3" />
              Step SLA
            </button>
            <button
              type="button"
              onClick={() => onToggleTakeover(conv)}
              className={`focus-ring inline-flex items-center gap-1 rounded-lg px-2.5 py-1 text-[11px] font-medium transition ${
                conv.humanTakeover
                  ? "bg-amber-600 text-white hover:bg-amber-700"
                  : "border border-slate-300 bg-white text-slate-700 hover:bg-slate-50"
              }`}
            >
              <UserCheck className="h-3 w-3" />
              {conv.humanTakeover ? "Takeover ON" : "Human Takeover"}
            </button>
          </div>
        )}
      </div>

      {/* AI classification badge & state */}
      {conv?.lastAiClassification && (
        <div className="flex flex-wrap items-center gap-2 text-xs">
          <span className="rounded-md border border-indigo-200 bg-indigo-50 px-2 py-0.5 font-mono text-[11px] font-medium text-indigo-800">
            AI: {conv.lastAiClassification}
          </span>
          <span className="text-slate-500">State: {conv.status}</span>
        </div>
      )}

      {/* Masked messages */}
      <div className="max-h-64 space-y-2 overflow-y-auto rounded-lg border border-slate-100 bg-slate-50 p-3">
        {(detail.messages || []).map((m) => (
          <div
            key={m.id}
            className={`rounded-lg px-3 py-2 text-xs ${
              m.direction === "INBOUND"
                ? "mr-6 border border-slate-200 bg-white text-slate-900"
                : m.senderType === "OPERATOR"
                ? "ml-6 border border-amber-200 bg-amber-50 text-amber-950"
                : "ml-6 border border-emerald-200 bg-emerald-50 text-emerald-950"
            }`}
          >
            <div className="mb-0.5 text-[11px] font-semibold uppercase tracking-wide text-slate-500">
              {m.senderType}
            </div>
            <div className="whitespace-pre-wrap leading-relaxed">{m.bodyMasked}</div>
          </div>
        ))}
        {(detail.messages || []).length === 0 && (
          <div className="py-6 text-center text-xs text-slate-500">
            No messages logged yet.
          </div>
        )}
      </div>

      {/* Operator reply */}
      {conv && !detail.shipment.optedOut && (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            onSendOperatorReply(conv);
          }}
          className="flex gap-2"
        >
          <input
            aria-label="Manual operator reply"
            placeholder="Manual operator reply..."
            value={manualReply}
            onChange={(e) => onManualReplyChange(e.target.value)}
            className="focus-ring flex-1 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900 placeholder:text-slate-400"
          />
          <button
            type="submit"
            className="focus-ring rounded-lg bg-amber-600 px-3 py-1.5 text-xs font-medium text-white transition hover:bg-amber-700"
          >
            Send
          </button>
        </form>
      )}

      {/* Pending action */}
      {conv?.pendingAction && (
        <div className="rounded-lg border border-sky-200 bg-sky-50 px-3 py-2 text-xs text-sky-900">
          <span className="font-semibold">Pending Action:</span>{" "}
          <span className="font-mono text-[11px]">{conv.pendingAction}</span>
        </div>
      )}

      {/* Per-call AI token cost breakdown */}
      {detail.aiUsage?.length > 0 && (
        <div>
          <h4 className="mb-1.5 text-[11px] font-semibold text-slate-600">
            AI Token Calls
          </h4>
          <div className="max-h-28 space-y-1 overflow-y-auto text-[11px]">
            {detail.aiUsage.map((u) => (
              <div
                key={u.id}
                className="tabular flex items-center justify-between gap-2 rounded-md border border-slate-100 bg-slate-50 px-2.5 py-1.5 font-mono text-slate-700"
              >
                <span className="truncate">
                  {u.modelName} ({u.totalTokens} tok{u.fallbackMode ? ", offline" : ""})
                </span>
                <span className="shrink-0 font-medium text-slate-900">
                  ${Number(u.costUsd || 0).toFixed(8)}
                </span>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Timeline */}
      <div>
        <h4 className="mb-1.5 text-[11px] font-semibold text-slate-600">
          Timeline
        </h4>
        <div className="max-h-40 space-y-1.5 overflow-y-auto text-[11px]">
          {(detail.events || []).map((ev) => (
            <div
              key={ev.id}
              className="rounded-md border border-slate-100 bg-slate-50 px-2.5 py-1.5 text-slate-700"
            >
              <span className="font-mono font-semibold text-slate-900">
                {ev.eventType}
              </span>{" "}
              <span className="text-slate-400">·</span> {ev.summary}
            </div>
          ))}
          {(detail.events || []).length === 0 && (
            <div className="text-slate-500">No timeline events recorded.</div>
          )}
        </div>
      </div>
    </div>
  );
}
