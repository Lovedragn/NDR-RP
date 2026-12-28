"use client";

import {
  ArrowLeft,
  Clock,
  MessageSquareText,
  Send,
  UserCheck
} from "lucide-react";
import StatusBadge from "./StatusBadge";
import { formatDisplayCost } from "../lib/utils";
import { Button, StatusPill } from "./ui";

export default function ConversationView({
  detail,
  currency = "INR",
  manualReply,
  onManualReplyChange,
  onSendOperatorReply,
  onToggleTakeover,
  onStepSla,
  onBack,
  onOpenInSimulator
}) {
  if (!detail) {
    return (
      <div className="space-y-4">
        {onBack && (
          <Button size="sm" variant="secondary" onClick={onBack}>
            <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
            Back to Shipments
          </Button>
        )}
        <div className="rounded-md border border-dashed border-zinc-200 bg-white px-6 py-14 text-center text-xs text-zinc-600">
          Select a Shipment to inspect masked messages, AI classification, pending action, token costs, timeline, and Human Takeover controls.
        </div>
      </div>
    );
  }

  const conv = detail.activeConversation;
  const shipment = detail.shipment;
  const langLabel =
    shipment.preferredLanguageLabel ||
    (shipment.preferredLanguage || "—").toUpperCase();

  const totalUsd = Number(detail.totalAiCostUsd || 0);
  const totalInr = Number(detail.totalAiCostInr || 0);
  const derivedUsdToInr =
    totalUsd > 0 && totalInr > 0 ? totalInr / totalUsd : null;

  return (
    <div className="space-y-6">
      {/* Detail header bar matching /ops/conversations/[id] */}
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-md border border-zinc-200 bg-white px-5 py-4">
        <div className="flex min-w-0 items-center gap-3">
          {onBack && (
            <Button
              size="sm"
              variant="secondary"
              onClick={onBack}
              className="shrink-0"
            >
              <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
              Back
            </Button>
          )}
          <div className="min-w-0">
            <h2 className="font-mono-data truncate text-base font-semibold tracking-tight text-zinc-950">
              {shipment.awb}{" "}
              <span className="font-sans font-normal text-zinc-400">·</span>{" "}
              <span className="font-sans">{shipment.brandName}</span>
            </h2>
            <p className="truncate text-xs text-zinc-500">
              {shipment.reasonCode} · Attempt {shipment.attemptNo} ·{" "}
              {shipment.customerPhoneMasked}
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {onOpenInSimulator && (
            <Button
              size="sm"
              variant="secondary"
              onClick={() => onOpenInSimulator(shipment.awb)}
            >
              <MessageSquareText className="h-3.5 w-3.5" aria-hidden="true" />
              Open in simulator
            </Button>
          )}
          {conv && (
            <>
              <Button
                size="sm"
                variant="secondary"
                onClick={() => onStepSla(conv)}
              >
                <Clock className="h-3.5 w-3.5" aria-hidden="true" />
                Step SLA
              </Button>
              <Button
                size="sm"
                variant={conv.humanTakeover ? "primary" : "danger"}
                onClick={() => onToggleTakeover(conv)}
              >
                <UserCheck className="h-3.5 w-3.5" aria-hidden="true" />
                {conv.humanTakeover ? "Resume AI" : "Human Takeover"}
              </Button>
            </>
          )}
        </div>
      </div>

      {/* 2-column layout (~2:1 split) */}
      <div className="grid gap-6 lg:grid-cols-12">
        {/* Left: Conversation Transcript */}
        <section className="flex flex-col overflow-hidden rounded-md border border-zinc-200 bg-white lg:col-span-8">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-zinc-200 px-5 py-3">
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge status={shipment.status} />
              <StatusPill className="border-zinc-200 bg-white text-zinc-700">
                {langLabel}
              </StatusPill>
              {conv?.humanTakeover && (
                <StatusPill className="border-amber-300 bg-amber-50 text-amber-800">
                  AI paused
                </StatusPill>
              )}
            </div>
            <span className="tabular-nums text-xs text-zinc-500">
              Reminders sent: {conv?.slaReminderSent ? 1 : 0}
            </span>
          </div>

          <div className="min-h-[340px] max-h-[520px] flex-1 space-y-3 overflow-y-auto p-5">
            {(detail.messages || []).map((m) => {
              const isCustomer = m.direction === "INBOUND";
              return (
                <div
                  key={m.id}
                  className={`max-w-[82%] rounded-md border px-4 py-3 text-xs ${
                    isCustomer
                      ? "mr-auto border-zinc-200 bg-white text-zinc-950"
                      : m.senderType === "OPERATOR"
                      ? "ml-auto border-amber-300 bg-amber-50/40 text-zinc-950"
                      : "ml-auto border-zinc-200 bg-zinc-50 text-zinc-950"
                  }`}
                >
                  <div className="mb-1 text-[10px] font-medium uppercase tracking-wider text-zinc-500">
                    {isCustomer
                      ? "Customer"
                      : m.senderType === "OPERATOR"
                      ? "Operator"
                      : "AI Agent"}
                  </div>
                  <div className="whitespace-pre-wrap leading-relaxed">
                    {m.bodyMasked}
                  </div>
                </div>
              );
            })}
            {(detail.messages || []).length === 0 && (
              <div className="py-16 text-center text-xs text-zinc-500">
                No messages logged yet.
              </div>
            )}
          </div>

          {conv && !shipment.optedOut && (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                onSendOperatorReply(conv);
              }}
              className="flex items-center gap-2 border-t border-zinc-200 bg-white p-4"
            >
              <input
                aria-label="Manual operator reply"
                placeholder="Send manual ops agent reply..."
                value={manualReply}
                onChange={(e) => onManualReplyChange(e.target.value)}
                className="h-9 flex-1 rounded-md border border-zinc-200 bg-white px-3 text-xs text-zinc-950 placeholder:text-zinc-400 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
              />
              <Button
                type="submit"
                variant="primary"
                size="sm"
                disabled={!manualReply.trim()}
                className="h-9 px-4"
              >
                <Send className="h-3.5 w-3.5" aria-hidden="true" />
                Send
              </Button>
            </form>
          )}
        </section>

        {/* Right: 3 stacked cards */}
        <div className="space-y-6 lg:col-span-4">
          {/* Card 1: AI classification & cost */}
          <section className="overflow-hidden rounded-md border border-zinc-200 bg-white">
            <div className="border-b border-zinc-200 px-5 py-3.5">
              <h3 className="text-sm font-semibold text-zinc-950">
                AI classification &amp; cost
              </h3>
            </div>
            <div className="space-y-3 p-5 text-xs">
              <div className="grid grid-cols-2 gap-3">
                <div className="rounded-md border border-zinc-200 bg-zinc-50 p-3">
                  <p className="text-[11px] text-zinc-500">Classification</p>
                  <p className="mt-1 font-medium text-zinc-950">
                    {conv?.lastAiClassification || "—"}
                  </p>
                </div>
                <div className="rounded-md border border-zinc-200 bg-zinc-50 p-3">
                  <p className="text-[11px] text-zinc-500">Conversation state</p>
                  <p className="mt-1 font-medium text-zinc-950">
                    {conv?.status || "—"}
                  </p>
                </div>
              </div>

              {conv?.pendingAction && (
                <div className="rounded-md border border-zinc-200 bg-white p-3">
                  <p className="text-[11px] text-zinc-500">Pending action</p>
                  <p className="mt-1 font-mono-data text-[11px] text-zinc-900">
                    {conv.pendingAction}
                  </p>
                </div>
              )}

              {detail.aiUsage?.length > 0 && (
                <div className="space-y-1.5">
                  <p className="text-[11px] font-medium uppercase tracking-wider text-zinc-500">
                    AI token calls (ADR 0003)
                  </p>
                  <div className="max-h-32 divide-y divide-zinc-200 overflow-y-auto rounded-md border border-zinc-200 text-[11px]">
                    {detail.aiUsage.map((u) => (
                      <div
                        key={u.id}
                        className="flex items-center justify-between gap-2 px-2.5 py-1.5 tabular-nums text-zinc-800"
                      >
                        <span className="truncate">
                          {u.modelName} ({u.totalTokens} tok
                          {u.fallbackMode ? ", offline" : ""})
                        </span>
                        <span className="font-mono-data shrink-0 font-medium text-zinc-950">
                          {formatDisplayCost(
                            u.costUsd,
                            null,
                            currency,
                            6,
                            derivedUsdToInr
                          )}
                        </span>
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </div>
          </section>

          {/* Card 2: Shipment details */}
          <section className="overflow-hidden rounded-md border border-zinc-200 bg-white">
            <div className="border-b border-zinc-200 px-5 py-3.5">
              <h3 className="text-sm font-semibold text-zinc-950">
                Shipment details
              </h3>
            </div>
            <dl className="grid grid-cols-2 gap-x-4 gap-y-3 p-5 text-xs">
              <DetailItem label="AWB" value={shipment.awb} mono />
              <DetailItem label="Brand" value={shipment.brandName} />
              <DetailItem label="Reason" value={shipment.reasonCode} />
              <DetailItem
                label="Attempt"
                value={String(shipment.attemptNo ?? "—")}
                mono
              />
              <DetailItem
                label="Phone (masked)"
                value={shipment.customerPhoneMasked}
                mono
              />
              <DetailItem label="Language" value={langLabel} />
              <DetailItem label="Status" value={shipment.status} />
              <DetailItem
                label={`Total AI Cost (${currency})`}
                value={formatDisplayCost(
                  detail.totalAiCostUsd,
                  detail.totalAiCostInr,
                  currency
                )}
                mono
              />
            </dl>
          </section>

          {/* Card 3: Audit timeline */}
          <section className="overflow-hidden rounded-md border border-zinc-200 bg-white">
            <div className="border-b border-zinc-200 px-5 py-3.5">
              <h3 className="text-sm font-semibold text-zinc-950">
                Audit timeline
              </h3>
            </div>
            <div className="max-h-56 overflow-y-auto p-5">
              {(detail.events || []).length > 0 ? (
                <ul className="space-y-3">
                  {detail.events.map((ev) => (
                    <li key={ev.id} className="flex items-start gap-2.5 text-xs">
                      <span
                        className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-zinc-400"
                        aria-hidden="true"
                      />
                      <div className="min-w-0">
                        <p className="font-medium text-zinc-950">
                          {ev.eventType}
                        </p>
                        <p className="mt-0.5 text-zinc-600">{ev.summary}</p>
                      </div>
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="text-xs text-zinc-500">
                  No timeline events recorded.
                </p>
              )}
            </div>
          </section>
        </div>
      </div>
    </div>
  );
}

function DetailItem({ label, value, mono = false }) {
  return (
    <div className="min-w-0">
      <dt className="text-[11px] text-zinc-500">{label}</dt>
      <dd
        className={`mt-0.5 truncate font-medium text-zinc-950 ${
          mono ? "font-mono-data" : ""
        }`}
      >
        {value || "—"}
      </dd>
    </div>
  );
}
