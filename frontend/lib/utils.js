import { clsx } from "clsx";
import { twMerge } from "tailwind-merge";
import {
  COUNTRY_OPTIONS,
  CURRENCY_OPTIONS,
  DEFAULT_PREFERENCES,
  PREFS_STORAGE_KEY
} from "./data.js";

export function cn(...inputs) {
  return twMerge(clsx(inputs));
}

function getDefaultStorage() {
  if (typeof window === "undefined") return null;
  try {
    return window.localStorage;
  } catch {
    return null;
  }
}

export function getCurrencyMeta(currencyCode) {
  return (
    CURRENCY_OPTIONS.find((c) => c.code === currencyCode) || CURRENCY_OPTIONS[0]
  );
}

/**
 * Validates and normalizes operator preferences from localStorage or backend payloads.
 */
export function normalizePreferences(raw) {
  if (!raw || typeof raw !== "object") {
    return { ...DEFAULT_PREFERENCES };
  }
  const country = COUNTRY_OPTIONS.some((c) => c.code === raw.country)
    ? raw.country
    : DEFAULT_PREFERENCES.country;
  const currency = CURRENCY_OPTIONS.some((c) => c.code === raw.currency)
    ? raw.currency
    : DEFAULT_PREFERENCES.currency;
  const showRoutingInspector =
    typeof raw.showRoutingInspector === "boolean"
      ? raw.showRoutingInspector
      : DEFAULT_PREFERENCES.showRoutingInspector;

  return { country, currency, showRoutingInspector };
}

export function loadPreferences(storage) {
  const store = storage !== undefined ? storage : getDefaultStorage();
  if (!store) return { ...DEFAULT_PREFERENCES };
  try {
    const raw = store.getItem(PREFS_STORAGE_KEY);
    if (!raw) return { ...DEFAULT_PREFERENCES };
    return normalizePreferences(JSON.parse(raw));
  } catch {
    return { ...DEFAULT_PREFERENCES };
  }
}

export function savePreferences(prefs, storage) {
  const store = storage !== undefined ? storage : getDefaultStorage();
  if (!store) return;
  try {
    const normalized = normalizePreferences(prefs);
    store.setItem(PREFS_STORAGE_KEY, JSON.stringify(normalized));
  } catch {
    // ignore storage quota errors
  }
}

/**
 * Formats an AI cost value in the user's selected display currency.
 * Follows ADR-0003: uses exact backend USD/INR values (or an explicit backend-derived
 * usdToInr rate) and never falls back to a hardcoded exchange rate.
 */
export function formatDisplayCost(
  usdAmount,
  inrAmount,
  currencyCode,
  decimalsOverride,
  usdToInr
) {
  const meta = getCurrencyMeta(currencyCode);
  const usd = Number(usdAmount || 0);
  const decimals = decimalsOverride ?? meta.decimals;

  if (meta.code === "USD") {
    return `${meta.symbol}${usd.toFixed(decimals)}`;
  }

  if (inrAmount !== undefined && inrAmount !== null) {
    return `${meta.symbol}${Number(inrAmount).toFixed(decimals)}`;
  }

  if (usd === 0) {
    return `${meta.symbol}${(0).toFixed(decimals)}`;
  }

  const rate = Number(usdToInr);
  if (Number.isFinite(rate) && rate > 0) {
    return `${meta.symbol}${(usd * rate).toFixed(decimals)}`;
  }

  return "—";
}
