"use client";

import StatusBadge from "./StatusBadge";

export default function ShipmentsTable({
  shipments,
  filters,
  selectedAwb,
  onFiltersChange,
  onApplyFilters,
  onSelectShipment,
  onOpenDemo
}) {
  return (
    <div className="space-y-3">
      {/* Filter bar */}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          onApplyFilters(filters);
        }}
        className="flex flex-wrap items-center gap-2 rounded-xl border border-slate-200 bg-white p-3 shadow-panel"
      >
        <input
          aria-label="Filter by brand"
          placeholder="Brand..."
          value={filters.brand}
          onChange={(e) => onFiltersChange({ ...filters, brand: e.target.value })}
          className="focus-ring w-32 flex-1 min-w-[110px] rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs text-slate-900 placeholder:text-slate-400"
        />
        <input
          aria-label="Filter by reason"
          placeholder="Reason..."
          value={filters.reason}
          onChange={(e) => onFiltersChange({ ...filters, reason: e.target.value })}
          className="focus-ring w-32 flex-1 min-w-[110px] rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs text-slate-900 placeholder:text-slate-400"
        />
        <input
          aria-label="Filter by status"
          placeholder="Status..."
          value={filters.status}
          onChange={(e) => onFiltersChange({ ...filters, status: e.target.value })}
          className="focus-ring w-32 flex-1 min-w-[110px] rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs text-slate-900 placeholder:text-slate-400"
        />
        <input
          aria-label="Filter by date"
          type="date"
          value={filters.date}
          onChange={(e) => onFiltersChange({ ...filters, date: e.target.value })}
          className="focus-ring rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs text-slate-700"
        />
        <select
          aria-label="Filter by language"
          value={filters.language}
          onChange={(e) => onFiltersChange({ ...filters, language: e.target.value })}
          className="focus-ring rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs text-slate-700"
        >
          <option value="">All Lang</option>
          <option value="en">en</option>
          <option value="hi">hi</option>
          <option value="hinglish">hinglish</option>
          <option value="ta">ta</option>
        </select>
        <button
          type="submit"
          className="focus-ring rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white transition hover:bg-slate-800"
        >
          Filter
        </button>
      </form>

      {/* Shipments table */}
      <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-panel">
        <table className="w-full text-left text-xs">
          <thead className="border-b border-slate-200 bg-slate-100 text-slate-500">
            <tr>
              <th className="px-3.5 py-2.5 font-medium">AWB</th>
              <th className="px-3.5 py-2.5 font-medium">Brand</th>
              <th className="px-3.5 py-2.5 font-medium">Reason</th>
              <th className="px-3.5 py-2.5 font-medium text-right">Att</th>
              <th className="px-3.5 py-2.5 font-medium">Lang</th>
              <th className="px-3.5 py-2.5 font-medium">Status</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {shipments.map((s) => {
              const selected = selectedAwb === s.awb;
              return (
                <tr
                  key={s.id}
                  tabIndex={0}
                  onClick={() => onSelectShipment(s.awb)}
                  onKeyDown={(e) => {
                    if (e.key === "Enter" || e.key === " ") {
                      e.preventDefault();
                      onSelectShipment(s.awb);
                    }
                  }}
                  className={`focus-ring cursor-pointer transition duration-150 ${
                    selected
                      ? "bg-emerald-50/80"
                      : "hover:bg-slate-50"
                  }`}
                >
                  <td className="tabular px-3.5 py-2.5 font-mono font-semibold text-slate-900">
                    {s.awb}
                  </td>
                  <td className="px-3.5 py-2.5 text-slate-700">{s.brandName}</td>
                  <td className="px-3.5 py-2.5 text-slate-600">{s.reasonCode}</td>
                  <td className="tabular px-3.5 py-2.5 text-right text-slate-700">
                    {s.attemptNo}
                  </td>
                  <td className="px-3.5 py-2.5 uppercase text-slate-600">
                    {s.preferredLanguage}
                  </td>
                  <td className="px-3.5 py-2.5">
                    <StatusBadge status={s.status} />
                  </td>
                </tr>
              );
            })}
            {shipments.length === 0 && (
              <tr>
                <td colSpan={6} className="px-4 py-10 text-center text-xs text-slate-500">
                  <div>No shipments match these filters.</div>
                  {onOpenDemo && (
                    <button
                      type="button"
                      onClick={onOpenDemo}
                      className="focus-ring mt-2 rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-emerald-700 hover:bg-emerald-50"
                    >
                      Trigger a sandbox NDR in Demo Panel
                    </button>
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
