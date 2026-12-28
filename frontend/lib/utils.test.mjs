import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { DEFAULT_PREFERENCES, PREFS_STORAGE_KEY } from "./data.js";
import {
  formatDisplayCost,
  loadPreferences,
  normalizePreferences,
  savePreferences
} from "./utils.js";

function createMemoryStorage(initial = {}) {
  const map = new Map(Object.entries(initial));
  return {
    getItem: (k) => (map.has(k) ? map.get(k) : null),
    setItem: (k, v) => map.set(k, String(v)),
    removeItem: (k) => map.delete(k)
  };
}

describe("preferences helpers", () => {
  it("normalizes invalid country, currency, and boolean fields to defaults", () => {
    assert.deepEqual(normalizePreferences(null), DEFAULT_PREFERENCES);
    assert.deepEqual(
      normalizePreferences({
        country: "XX",
        currency: "EUR",
        showRoutingInspector: "yes"
      }),
      DEFAULT_PREFERENCES
    );
    assert.deepEqual(
      normalizePreferences({
        country: "US",
        currency: "USD",
        showRoutingInspector: false
      }),
      {
        country: "US",
        currency: "USD",
        showRoutingInspector: false
      }
    );
  });

  it("loads defaults on corrupt JSON in storage", () => {
    const store = createMemoryStorage({ [PREFS_STORAGE_KEY]: "{broken" });
    assert.deepEqual(loadPreferences(store), DEFAULT_PREFERENCES);
  });

  it("saves normalized preferences to storage", () => {
    const store = createMemoryStorage();
    savePreferences({ country: "US", currency: "BAD", showRoutingInspector: false }, store);
    assert.deepEqual(JSON.parse(store.getItem(PREFS_STORAGE_KEY)), {
      country: "US",
      currency: "INR",
      showRoutingInspector: false
    });
  });
});

describe("formatDisplayCost", () => {
  it("formats USD directly from usdAmount", () => {
    assert.equal(formatDisplayCost(0.001234, 0.1, "USD"), "$0.001234");
  });

  it("uses exact backend inrAmount when currency is INR", () => {
    assert.equal(formatDisplayCost(0.01, 0.875, "INR"), "₹0.8750");
  });

  it("uses explicit backend-derived usdToInr when inrAmount is omitted", () => {
    assert.equal(formatDisplayCost(0.002, null, "INR", 6, 86.5), "₹0.173000");
  });

  it("formats zero USD as zero INR even without a rate", () => {
    assert.equal(formatDisplayCost(0, null, "INR", 6, null), "₹0.000000");
  });

  it("returns em dash instead of a hardcoded rate when INR is unavailable", () => {
    assert.equal(formatDisplayCost(0.01, null, "INR", 6, null), "—");
  });
});
