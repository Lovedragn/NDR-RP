"use client";

import { FlaskConical } from "lucide-react";

const BRAND_OPTIONS = [
  { value: "WAKEFIT", label: "Wakefit" },
  { value: "BOAT", label: "boAt" },
  { value: "MAMAEARTH", label: "Mamaearth" },
  { value: "PLUM", label: "Plum" },
  { value: "SUGAR_COSMETICS", label: "Sugar Cosmetics" },
  { value: "BEWAKOOF", label: "Bewakoof" },
  { value: "LENSKART_LITE", label: "Lenskart Lite" },
  { value: "BOMBAY_SHAVING_CO", label: "Bombay Shaving Co" },
  { value: "SNITCH", label: "Snitch" },
  { value: "THE_SOULED_STORE", label: "The Souled Store" }
];

const REASON_OPTIONS = [
  "CUSTOMER_UNAVAILABLE",
  "ADDRESS_ISSUE",
  "COD_NOT_READY",
  "NOT_ORDERED",
  "CUSTOMER_REFUSED"
];

export default function AdminDemoPanel({ demoForm, onChange, onSubmit }) {
  return (
    <div className="mx-auto max-w-xl rounded-xl border border-slate-200 bg-white p-6 shadow-panel">
      <div className="mb-5 flex items-start gap-2.5">
        <div className="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-emerald-50 text-emerald-700">
          <FlaskConical className="h-4 w-4" />
        </div>
        <div>
          <h2 className="text-sm font-semibold text-slate-900">
            Trigger Sandbox NDR
          </h2>
          <p className="mt-0.5 text-xs text-slate-500">
            Creates a live NDR via the sandbox endpoint and opens it immediately in the Customer Chat Simulator.
          </p>
        </div>
      </div>

      <form onSubmit={onSubmit} className="grid gap-3.5 sm:grid-cols-2">
        <div>
          <label htmlFor="demo-brand" className="mb-1 block text-xs font-medium text-slate-700">
            Brand
          </label>
          <select
            id="demo-brand"
            value={demoForm.brandCode}
            onChange={(e) => onChange({ ...demoForm, brandCode: e.target.value })}
            className="focus-ring w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs text-slate-900"
          >
            {BRAND_OPTIONS.map((b) => (
              <option key={b.value} value={b.value}>
                {b.label}
              </option>
            ))}
          </select>
        </div>

        <div>
          <label htmlFor="demo-reason" className="mb-1 block text-xs font-medium text-slate-700">
            NDR Reason
          </label>
          <select
            id="demo-reason"
            value={demoForm.reasonCode}
            onChange={(e) => onChange({ ...demoForm, reasonCode: e.target.value })}
            className="focus-ring w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs text-slate-900"
          >
            {REASON_OPTIONS.map((r) => (
              <option key={r} value={r}>
                {r}
              </option>
            ))}
          </select>
        </div>

        <div>
          <label htmlFor="demo-language" className="mb-1 block text-xs font-medium text-slate-700">
            Preferred Language
          </label>
          <select
            id="demo-language"
            value={demoForm.preferredLanguage}
            onChange={(e) =>
              onChange({ ...demoForm, preferredLanguage: e.target.value })
            }
            className="focus-ring w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs text-slate-900"
          >
            <option value="en">English (en)</option>
            <option value="hi">Hindi (hi)</option>
            <option value="hinglish">Hinglish</option>
            <option value="ta">Tamil (ta)</option>
          </select>
        </div>

        <div>
          <label htmlFor="demo-attempt" className="mb-1 block text-xs font-medium text-slate-700">
            Attempt No (6 = Auto-RTO)
          </label>
          <input
            id="demo-attempt"
            type="number"
            min="1"
            max="10"
            value={demoForm.attemptNo}
            onChange={(e) => onChange({ ...demoForm, attemptNo: e.target.value })}
            className="tabular focus-ring w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs text-slate-900"
          />
        </div>

        <div>
          <label htmlFor="demo-pincode" className="mb-1 block text-xs font-medium text-slate-700">
            Pincode
          </label>
          <input
            id="demo-pincode"
            value={demoForm.pincode}
            onChange={(e) => onChange({ ...demoForm, pincode: e.target.value })}
            className="focus-ring w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 font-mono text-xs text-slate-900"
          />
        </div>

        <div>
          <label htmlFor="demo-remark" className="mb-1 block text-xs font-medium text-slate-700">
            Courier Remark
          </label>
          <input
            id="demo-remark"
            value={demoForm.courierRemark}
            onChange={(e) =>
              onChange({ ...demoForm, courierRemark: e.target.value })
            }
            className="focus-ring w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs text-slate-900"
          />
        </div>

        <div className="pt-1 sm:col-span-2">
          <button
            type="submit"
            className="focus-ring w-full rounded-lg bg-emerald-600 py-2.5 text-xs font-semibold text-white transition hover:bg-emerald-700 active:bg-emerald-800"
          >
            Trigger Sandbox NDR &amp; Open Simulator
          </button>
        </div>
      </form>
    </div>
  );
}
