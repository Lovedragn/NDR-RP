"use client";

import { FlaskConical } from "lucide-react";
import { Button } from "./ui";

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
    <div className="mx-auto max-w-xl overflow-hidden rounded-md border border-zinc-200 bg-white">
      <div className="flex items-start gap-3 border-b border-zinc-200 px-6 py-4">
        <div className="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-zinc-950 text-white">
          <FlaskConical className="h-4 w-4" aria-hidden="true" />
        </div>
        <div>
          <h2 className="text-sm font-semibold text-zinc-950">
            Trigger Sandbox NDR
          </h2>
          <p className="mt-0.5 text-xs text-zinc-600">
            Creates a live NDR via the sandbox endpoint and opens it immediately in the Customer Chat Simulator.
          </p>
        </div>
      </div>

      <form onSubmit={onSubmit} className="grid gap-4 p-6 sm:grid-cols-2">
        <div>
          <label htmlFor="demo-brand" className="mb-1.5 block text-xs font-medium text-zinc-800">
            Brand
          </label>
          <select
            id="demo-brand"
            value={demoForm.brandCode}
            onChange={(e) => onChange({ ...demoForm, brandCode: e.target.value })}
            className="h-9 w-full rounded-md border border-zinc-200 bg-white px-2.5 text-xs text-zinc-950 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
          >
            {BRAND_OPTIONS.map((b) => (
              <option key={b.value} value={b.value}>
                {b.label}
              </option>
            ))}
          </select>
        </div>

        <div>
          <label htmlFor="demo-reason" className="mb-1.5 block text-xs font-medium text-zinc-800">
            NDR Reason
          </label>
          <select
            id="demo-reason"
            value={demoForm.reasonCode}
            onChange={(e) => onChange({ ...demoForm, reasonCode: e.target.value })}
            className="h-9 w-full rounded-md border border-zinc-200 bg-white px-2.5 text-xs text-zinc-950 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
          >
            {REASON_OPTIONS.map((r) => (
              <option key={r} value={r}>
                {r}
              </option>
            ))}
          </select>
        </div>

        <div>
          <label htmlFor="demo-language" className="mb-1.5 block text-xs font-medium text-zinc-800">
            Preferred Language
          </label>
          <select
            id="demo-language"
            value={demoForm.preferredLanguage}
            onChange={(e) =>
              onChange({ ...demoForm, preferredLanguage: e.target.value })
            }
            className="h-9 w-full rounded-md border border-zinc-200 bg-white px-2.5 text-xs text-zinc-950 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
          >
            <option value="en">English (en)</option>
            <option value="hi">Hindi (hi)</option>
            <option value="hinglish">Hinglish</option>
            <option value="ta">Tamil (ta)</option>
          </select>
        </div>

        <div>
          <label htmlFor="demo-attempt" className="mb-1.5 block text-xs font-medium text-zinc-800">
            Attempt No (6 = Auto-RTO)
          </label>
          <input
            id="demo-attempt"
            type="number"
            min="1"
            max="10"
            value={demoForm.attemptNo}
            onChange={(e) => onChange({ ...demoForm, attemptNo: e.target.value })}
            className="h-9 w-full rounded-md border border-zinc-200 bg-white px-2.5 text-xs text-zinc-950 tabular-nums focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
          />
        </div>

        <div>
          <label htmlFor="demo-pincode" className="mb-1.5 block text-xs font-medium text-zinc-800">
            Pincode
          </label>
          <input
            id="demo-pincode"
            value={demoForm.pincode}
            onChange={(e) => onChange({ ...demoForm, pincode: e.target.value })}
            className="h-9 w-full rounded-md border border-zinc-200 bg-white px-2.5 text-xs text-zinc-950 tabular-nums focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
          />
        </div>

        <div>
          <label htmlFor="demo-remark" className="mb-1.5 block text-xs font-medium text-zinc-800">
            Courier Remark
          </label>
          <input
            id="demo-remark"
            value={demoForm.courierRemark}
            onChange={(e) =>
              onChange({ ...demoForm, courierRemark: e.target.value })
            }
            className="h-9 w-full rounded-md border border-zinc-200 bg-white px-2.5 text-xs text-zinc-950 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
          />
        </div>

        <div className="pt-1 sm:col-span-2">
          <Button type="submit" variant="primary" size="lg" className="w-full">
            Trigger Sandbox NDR &amp; Open Simulator
          </Button>
        </div>
      </form>
    </div>
  );
}
