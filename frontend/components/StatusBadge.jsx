"use client";

const STATUS_STYLES = {
  RESOLVED: "bg-emerald-50 text-emerald-800 border-emerald-200",
  RESCUED_REATTEMPT: "bg-emerald-50 text-emerald-800 border-emerald-200",
  RESCUED_ADDRESS_UPDATE: "bg-emerald-50 text-emerald-800 border-emerald-200",
  RESCUED_PREPAID_SWITCH: "bg-emerald-50 text-emerald-800 border-emerald-200",
  OPTED_OUT: "bg-slate-100 text-slate-700 border-slate-300",
  ESCALATED: "bg-amber-50 text-amber-800 border-amber-200",
  RTO_INITIATED: "bg-rose-50 text-rose-800 border-rose-200",
  RTO_CONFIRMED: "bg-rose-50 text-rose-800 border-rose-200",
  WAITING_FOR_CONFIRMATION: "bg-sky-50 text-sky-800 border-sky-200",
  WAITING_FOR_CUSTOMER: "bg-indigo-50 text-indigo-800 border-indigo-200",
  COLLECTING_DETAILS: "bg-indigo-50 text-indigo-800 border-indigo-200"
};

export default function StatusBadge({ status }) {
  const styles =
    STATUS_STYLES[status] || "bg-slate-100 text-slate-700 border-slate-200";
  return (
    <span
      className={`inline-flex items-center whitespace-nowrap rounded-full border px-2 py-0.5 text-[11px] font-semibold tracking-tight ${styles}`}
    >
      {status || "UNKNOWN"}
    </span>
  );
}
