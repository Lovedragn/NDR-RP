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
  { code: "INR", symbol: "₹", label: "INR (₹) — Indian Rupee", decimals: 4 },
  { code: "USD", symbol: "$", label: "USD ($) — US Dollar", decimals: 6 }
];

export const DEMO_ADMIN_EMAIL = "admin@dellivery.demo";

export const DEMO_ADMIN_PASSWORD = "demo-admin-2026";

export const EMPTY_ADDR_FORM = {
  line1: "",
  landmark: "",
  city: "",
  pincode: ""
};

export const VIEW_META = {
  dashboard: {
    title: "Operations Overview",
    subtitle: "COD rescue performance, active escalations, and language reach."
  },
  live: {
    title: "Live Agent",
    subtitle: "Monitor the PostgreSQL NDR queue, pause automated intake, or sync manually from TMS."
  },
  shipments: {
    title: "Shipments queue",
    subtitle: "Filter failed COD shipments by brand, NDR reason, conversation state, or language."
  },
  analytics: {
    title: "Analytics & unit economics",
    subtitle: "Brand-level RTO trends, NDR reason distribution, language reach, and exact AI token spend."
  },
  simulator: {
    title: "Chat Simulator",
    subtitle: "Latest 10 Starter-Message-sent threads from PostgreSQL · Dual Gemini routing & Java policy gates."
  },
  settings: {
    title: "Settings",
    subtitle: "Manage NDR intake pause, Chat Simulator layout, region & currency, and your admin session."
  }
};

export const LANG_LABELS = {
  en: "English",
  hi: "हिन्दी",
  ta: "தமிழ்"
};

export const STATUS_STYLES = {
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

export const SORTABLE_COLUMNS = [
  { key: "awb", label: "AWB / Phone", align: "left" },
  { key: "brandName", label: "Brand", align: "left" },
  { key: "reasonCode", label: "NDR reason", align: "left" },
  { key: "preferredLanguage", label: "Language", align: "left" },
  { key: "attemptNo", label: "Attempt", align: "right" },
  { key: "status", label: "State", align: "left" }
];

export const DEMO_TELEMETRY_SERIES = [
  { t: "00s", cpu: 20, ram: 32 },
  { t: "10s", cpu: 24, ram: 33 },
  { t: "20s", cpu: 26, ram: 34 },
  { t: "30s", cpu: 24, ram: 36 },
  { t: "40s", cpu: 27, ram: 45 },
  { t: "50s", cpu: 29, ram: 44 }
];
