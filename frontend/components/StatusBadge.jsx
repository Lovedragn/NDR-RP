"use client";

import { StatusPill } from "./ui";

const STATUS_STYLES = {
  RESOLVED: "border-emerald-300 bg-white text-emerald-800",
  RESCUED_REATTEMPT: "border-emerald-300 bg-white text-emerald-800",
  RESCUED_ADDRESS_UPDATE: "border-emerald-300 bg-white text-emerald-800",
  RESCUED_PREPAID_SWITCH: "border-emerald-300 bg-white text-emerald-800",
  OPTED_OUT: "border-zinc-300 bg-white text-zinc-600",
  ESCALATED: "border-rose-300 bg-white text-rose-700",
  RTO_INITIATED: "border-rose-300 bg-white text-rose-700",
  RTO_CONFIRMED: "border-rose-300 bg-white text-rose-700",
  WAITING_FOR_CONFIRMATION: "border-amber-300 bg-white text-amber-800",
  WAITING_FOR_CUSTOMER: "border-zinc-200 bg-white text-zinc-700",
  COLLECTING_DETAILS: "border-amber-300 bg-white text-amber-800"
};

export default function StatusBadge({ status }) {
  const styles =
    STATUS_STYLES[status] || "border-zinc-300 bg-white text-zinc-700";
  return <StatusPill className={styles}>{status || "UNKNOWN"}</StatusPill>;
}
