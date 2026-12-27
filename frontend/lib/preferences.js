export const PREFS_STORAGE_KEY = "ndr_ops_preferences";

export const DEFAULT_PREFERENCES = {
  showRoutingInspector: true,
  country: "IN",
  currency: "INR"
};

export const COUNTRY_OPTIONS = [
  { code: "IN", label: "India", defaultCurrency: "INR" },
  { code: "US", label: "United States", defaultCurrency: "USD" }
];

export const CURRENCY_OPTIONS = [
  { code: "INR", symbol: "₹", label: "INR (₹) — Indian Rupee", usdRate: 85.0, decimals: 4 },
  { code: "USD", symbol: "$", label: "USD ($) — US Dollar", usdRate: 1.0, decimals: 6 }
];

export function getCurrencyMeta(currencyCode) {
  return (
    CURRENCY_OPTIONS.find((c) => c.code === currencyCode) || CURRENCY_OPTIONS[0]
  );
}

export function loadPreferences() {
  if (typeof window === "undefined") return DEFAULT_PREFERENCES;
  try {
    const raw = window.localStorage.getItem(PREFS_STORAGE_KEY);
    if (!raw) return DEFAULT_PREFERENCES;
    const parsed = JSON.parse(raw);
    return {
      ...DEFAULT_PREFERENCES,
      ...parsed
    };
  } catch {
    return DEFAULT_PREFERENCES;
  }
}

export function savePreferences(prefs) {
  if (typeof window === "undefined") return;
  try {
    window.localStorage.setItem(PREFS_STORAGE_KEY, JSON.stringify(prefs));
  } catch {
    // ignore storage quota errors
  }
}

/**
 * Formats an AI cost value in the user's selected display currency.
 * Uses the exact backend INR amount when currency is INR; exact USD when USD;
 * otherwise converts from USD using display rate.
 */
export function formatDisplayCost(usdAmount, inrAmount, currencyCode, decimalsOverride) {
  const meta = getCurrencyMeta(currencyCode);
  const usd = Number(usdAmount || 0);
  const decimals = decimalsOverride ?? meta.decimals;

  let value = usd * meta.usdRate;
  if (meta.code === "USD") {
    value = usd;
  } else if (meta.code === "INR" && inrAmount !== undefined && inrAmount !== null) {
    value = Number(inrAmount);
  }

  return `${meta.symbol}${value.toFixed(decimals)}`;
}

export function formatUsd(usdAmount, decimals = 6) {
  return `$${Number(usdAmount || 0).toFixed(decimals)}`;
}
