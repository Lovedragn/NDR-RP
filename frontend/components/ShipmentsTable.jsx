"use client";

import { useEffect, useRef } from "react";
import { ArrowDown, ArrowUp, ArrowUpDown, ChevronDown, Search } from "lucide-react";
import StatusBadge from "./StatusBadge";
import { Button } from "./ui";

const SORTABLE_COLUMNS = [
  { key: "awb", label: "AWB / Phone", align: "left" },
  { key: "brandName", label: "Brand", align: "left" },
  { key: "reasonCode", label: "NDR reason", align: "left" },
  { key: "preferredLanguage", label: "Language", align: "left" },
  { key: "attemptNo", label: "Attempt", align: "right" },
  { key: "status", label: "State", align: "left" }
];

export default function ShipmentsTable({
  shipments = [],
  filters,
  filterOptions = {},
  selectedAwb,
  onFiltersChange,
  onApplyFilters,
  onSelectShipment,
  onOpenLiveAgent
}) {
  const brandOptions = filterOptions.brands || [];
  const reasonOptions = filterOptions.reasons || [];
  const statusOptions = filterOptions.statuses || [];
  const languageOptions = filterOptions.languages || [];
  const searchTimerRef = useRef(null);

  useEffect(() => {
    return () => {
      if (searchTimerRef.current) clearTimeout(searchTimerRef.current);
    };
  }, []);

  function updateAndApply(patch) {
    const nextFilters = { ...filters, ...patch };
    onFiltersChange(nextFilters);
    onApplyFilters(nextFilters);
  }

  function handleSearchChange(value) {
    const nextFilters = { ...filters, q: value };
    onFiltersChange(nextFilters);
    if (searchTimerRef.current) clearTimeout(searchTimerRef.current);
    if (!value.trim()) {
      onApplyFilters(nextFilters);
      return;
    }
    searchTimerRef.current = setTimeout(() => {
      onApplyFilters(nextFilters);
    }, 300);
  }

  function handleSort(columnKey) {
    const nextDir =
      filters.sortBy === columnKey && filters.sortDir === "asc" ? "desc" : "asc";
    updateAndApply({ sortBy: columnKey, sortDir: nextDir });
  }

  function renderSortIcon(columnKey) {
    if (filters.sortBy !== columnKey) {
      return <ArrowUpDown className="h-3 w-3 opacity-50" aria-hidden="true" />;
    }
    return filters.sortDir === "asc" ? (
      <ArrowUp className="h-3 w-3" aria-hidden="true" />
    ) : (
      <ArrowDown className="h-3 w-3" aria-hidden="true" />
    );
  }

  return (
    <div className="flex flex-col gap-4">
      {/* Filter toolbar (backend-driven) */}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          onApplyFilters(filters);
        }}
        className="flex flex-wrap items-center gap-2"
      >
        <div className="relative min-w-[200px] flex-1">
          <Search
            className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-zinc-400"
            aria-hidden="true"
          />
          <input
            aria-label="Search shipments"
            placeholder="Search AWB, brand, or reason..."
            value={filters.q || ""}
            onChange={(e) => handleSearchChange(e.target.value)}
            className="h-9 w-full rounded-md border border-zinc-200 bg-white pl-8 pr-3 text-xs text-zinc-950 placeholder:text-zinc-400 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
          />
        </div>

        <div className="relative">
          <select
            aria-label="Filter by brand"
            value={filters.brand}
            onChange={(e) => updateAndApply({ brand: e.target.value })}
            className="h-9 appearance-none rounded-md border border-zinc-200 bg-white pl-3 pr-8 text-xs text-zinc-900 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
          >
            <option value="">All brands</option>
            {brandOptions.map((b) => (
              <option key={b} value={b}>
                {b}
              </option>
            ))}
          </select>
          <ChevronDown
            className="pointer-events-none absolute right-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-zinc-500"
            aria-hidden="true"
          />
        </div>

        <div className="relative">
          <select
            aria-label="Filter by NDR reason"
            value={filters.reason}
            onChange={(e) => updateAndApply({ reason: e.target.value })}
            className="h-9 appearance-none rounded-md border border-zinc-200 bg-white pl-3 pr-8 text-xs text-zinc-900 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
          >
            <option value="">All NDR reasons</option>
            {reasonOptions.map((r) => (
              <option key={r} value={r}>
                {r}
              </option>
            ))}
          </select>
          <ChevronDown
            className="pointer-events-none absolute right-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-zinc-500"
            aria-hidden="true"
          />
        </div>

        <div className="relative">
          <select
            aria-label="Filter by state"
            value={filters.status}
            onChange={(e) => updateAndApply({ status: e.target.value })}
            className="h-9 appearance-none rounded-md border border-zinc-200 bg-white pl-3 pr-8 text-xs text-zinc-900 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
          >
            <option value="">All states</option>
            {statusOptions.map((st) => (
              <option key={st} value={st}>
                {st}
              </option>
            ))}
          </select>
          <ChevronDown
            className="pointer-events-none absolute right-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-zinc-500"
            aria-hidden="true"
          />
        </div>

        <div className="relative">
          <select
            aria-label="Filter by language"
            value={filters.language}
            onChange={(e) => updateAndApply({ language: e.target.value })}
            className="h-9 appearance-none rounded-md border border-zinc-200 bg-white pl-3 pr-8 text-xs text-zinc-900 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
          >
            <option value="">All languages</option>
            {languageOptions.map((lang) => (
              <option key={lang.code} value={lang.code}>
                {lang.label}
              </option>
            ))}
          </select>
          <ChevronDown
            className="pointer-events-none absolute right-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-zinc-500"
            aria-hidden="true"
          />
        </div>
      </form>

      {/* Full-width queue table */}
      <div className="overflow-x-auto rounded-md border border-zinc-200 bg-white">
        <table className="w-full min-w-[780px] text-left text-[13px]">
          <thead className="border-b border-blue-100 bg-blue-50/70 text-[11px] font-semibold uppercase tracking-wider text-blue-900">
            <tr>
              {SORTABLE_COLUMNS.map((col) => (
                <th
                  key={col.key}
                  className={`px-4 py-3 ${
                    col.align === "right" ? "text-right" : ""
                  }`}
                >
                  <button
                    type="button"
                    onClick={() => handleSort(col.key)}
                    className={`inline-flex items-center gap-1 uppercase hover:text-blue-950 ${
                      col.align === "right" ? "ml-auto" : ""
                    }`}
                  >
                    <span>{col.label}</span>
                    {renderSortIcon(col.key)}
                  </button>
                </th>
              ))}
              <th className="px-4 py-3 text-right">Action</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-zinc-200">
            {shipments.map((s) => {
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
                      {s.preferredLanguageLabel ||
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
            {shipments.length === 0 && (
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
