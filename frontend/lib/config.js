function parsePositiveInt(value, fallback) {
  const parsed = Number.parseInt(value, 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : fallback;
}

export const LIVE_QUEUE_POLL_INTERVAL_MS = parsePositiveInt(
  process.env.NEXT_PUBLIC_LIVE_QUEUE_POLL_INTERVAL_MS,
  1500,
);

export const OPS_POLL_INTERVAL_MS = parsePositiveInt(
  process.env.NEXT_PUBLIC_OPS_POLL_INTERVAL_MS,
  5000,
);
