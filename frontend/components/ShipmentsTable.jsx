"use client";

import { useState } from "react";
import { Search } from "lucide-react";
import StatusBadge from "./StatusBadge";
import { Button } from "./ui";

const BRAND_OPTIONS = [
  "Wakefit",
  "boAt",
  "Mamaearth",
  "Plum",
  "Sugar Cosmetics",
  "Bewakoof",
  "Lenskart Lite",
  "Bombay Shaving Co",
  "Snitch",
  "The Souled Store"
];

const REASON_OPTIONS = [
  "CUSTOMER_NOT_REACHABLE",
  "COD_NOT_READY",
  "CUSTOMER_REFUSED",
  "FUTURE_DELIVERY_REQUESTED",
  "ADDRESS_ISSUE",
  "OTHERS_REASON"
];

const STATUS_OPTIONS = [
  "WAITING_FOR_CUSTOMER",
  "COLLECTING_DETAILS",
  "WAITING_FOR_CONFIRMATION",
  "ESCALATED",
  "RESOLVED",
  "RESCUED_REATTEMPT",
  "RESCUED_ADDRESS_UPDATE",
  "RESCUED_PREPAID_SWITCH",
  "OPTED_OUT",
  "RTO_INITIATED",
  "RTO_CONFIRMED"
];

const LANG_LABELS = {
  en: "English",
  hi: "हिन्दी",
  hinglish: "Hinglish",
  ta: "தமிழ்"
};

export default function ShipmentsTable({
  shipments = [],
  filters,
  selectedAwb,
  onFiltersChange,
  onApplyFilters,
  onSelectShipment,
  onOpenLiveAgent
}) {
  const [searchQuery, setSearchQuery] = useState("");

  const q = searchQuery.trim().toLowerCase();
  const visibleShipments = q
    ? shipments.filter((s) =>
        [
          s.awb,
          s.brandName,
          s.reasonCode,
          s.status,
          s.customerPhoneMasked
        ]
          .filter(Boolean)
          .some((field) => String(field).toLowerCase().includes(q))
      )
    : shipments;

  return (
    <div className="space-y-4">
      {/* Filter toolbar matching localhost:3001 */}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          onApplyFilters(filters);
        }}
        className="flex flex-wrap items-center gap-2 rounded-md border border-zinc-200 bg-white p-3"
      >
        <div className="relative min-w-[200px] flex-1">
          <Search
            className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-zinc-400"
            aria-hidden="true"
          />
          <input
            aria-label="Search shipments"
            placeholder="Search AWB, brand, or reason..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            className="h-9 w-full rounded-md border border-zinc-200 bg-white pl-8 pr-3 text-xs text-zinc-950 placeholder:text-zinc-400 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
          />
        </div>

        <select
          aria-label="Filter by brand"
          value={filters.brand}
          onChange={(e) => onFiltersChange({ ...filters, brand: e.target.value })}
          className="h-9 rounded-md border border-zinc-200 bg-white px-2.5 text-xs text-zinc-900 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
        >
          <option value="">All brands</option>
          {BRAND_OPTIONS.map((b) => (
            <option key={b} value={b}>
              {b}
            </option>
          ))}
        </select>

        <select
          aria-label="Filter by NDR reason"
          value={filters.reason}
          onChange={(e) => onFiltersChange({ ...filters, reason: e.target.value })}
          className="h-9 rounded-md border border-zinc-200 bg-white px-2.5 text-xs text-zinc-900 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
        >
          <option value="">All NDR reasons</option>
          {REASON_OPTIONS.map((r) => (
            <option key={r} value={r}>
              {r}
            </option>
          ))}
        </select>

        <select
          aria-label="Filter by state"
          value={filters.status}
          onChange={(e) => onFiltersChange({ ...filters, status: e.target.value })}
          className="h-9 rounded-md border border-zinc-200 bg-white px-2.5 text-xs text-zinc-900 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
        >
          <option value="">All states</option>
          {STATUS_OPTIONS.map((st) => (
            <option key={st} value={st}>
              {st}
            </option>
          ))}
        </select>

        <select
          aria-label="Filter by language"
          value={filters.language}
          onChange={(e) =>
            onFiltersChange({ ...filters, language: e.target.value })
          }
          className="h-9 rounded-md border border-zinc-200 bg-white px-2.5 text-xs text-zinc-900 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
        >
          <option value="">All languages</option>
          <option value="en">English</option>
          <option value="hi">Hindi</option>
          <option value="hinglish">Hinglish</option>
          <option value="ta">Tamil</option>
        </select>

        <Button type="submit" variant="primary" size="sm" className="h-9 px-4">
          Apply
        </Button>
      </form>

      {/* Full-width queue table */}
      <div className="overflow-x-auto rounded-md border border-zinc-200 bg-white">
        <table className="w-full min-w-[780px] text-left text-[13px]">
          <thead className="border-b border-zinc-200 bg-white text-[11px] font-medium uppercase tracking-wider text-zinc-500">
            <tr>
              <th className="px-4 py-3">AWB / Phone</th>
              <th className="px-4 py-3">Brand</th>
              <th className="px-4 py-3">NDR reason</th>
              <th className="px-4 py-3">Language</th>
              <th className="px-4 py-3 text-right">Attempt</th>
              <th className="px-4 py-3">State</th>
              <th className="px-4 py-3 text-right">Action</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-zinc-200">
            {visibleShipments.map((s) => {
              const selected = selectedAwb === s.awb;
              return (
                <tr
                  key={s.id || s.awb}
                  className={`transition-colors duration-150 ${
                    selected ? "bg-zinc-50" : "hover:bg-zinc-50"
                  }`}
                >
                  <td className="px-4 py-3">
                    <div className="font-mono-data font-medium text-zinc-950">
                      {s.awb}
                    </div>
                    {s.customerPhoneMasked && (
                      <div className="font-mono-data mt-0.5 text-[11px] text-zinc-500">
                        {s.customerPhoneMasked}
                      </div>
                    )}
                  </td>
                  <td className="px-4 py-3 text-zinc-800">{s.brandName}</td>
                  <td className="px-4 py-3 text-xs text-zinc-600">
                    {s.reasonCode}
                  </td>
                  <td className="px-4 py-3">
                    <span className="inline-flex items-center rounded border border-zinc-200 bg-white px-2 py-0.5 text-[11px] font-medium text-zinc-700">
                      {LANG_LABELS[s.preferredLanguage] ||
                        (s.preferredLanguage || "—").toUpperCase()}
                    </span>
                  </td>
                  <td className="tabular-nums px-4 py-3 text-right text-zinc-800">
                    {s.attemptNo}
                  </td>
                  <td className="px-4 py-3">
                    <StatusBadge status={s.status} />
                  </td>
                  <td className="px-4 py-3 text-right">
                    <Button
                      size="sm"
                      variant="secondary"
                      onClick={() => onSelectShipment(s.awb)}
                    >
                      Open
                    </Button>
                  </td>
                </tr>
              );
            })}
            {visibleShipments.length === 0 && (
              <tr>
                <td
                  colSpan={7}
                  className="px-4 py-12 text-center text-xs text-zinc-600"
                >
                  <p>No Shipments match these filters.</p>
                  {onOpenLiveAgent && (
                    <Button
                      variant="secondary"
                      size="sm"
                      onClick={onOpenLiveAgent}
                      className="mt-3"
                    >
                      Open Live Agent
                    </Button>
                  )}
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
