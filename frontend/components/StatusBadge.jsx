"use client";

import { STATUS_STYLES } from "../lib/data";
import { StatusPill } from "./ui";

export default function StatusBadge({ status }) {
  const styles =
    STATUS_STYLES[status] || "border-zinc-300 bg-white text-zinc-700";
  return <StatusPill className={styles}>{status || "UNKNOWN"}</StatusPill>;
}
