export const API_BASE =
  process.env.NEXT_PUBLIC_API_BASE_URL || "http://localhost:8080";

const TOKEN_STORAGE_KEY = "ndr_admin_token";

function getDefaultStorage() {
  if (typeof window === "undefined") return null;
  try {
    return window.localStorage;
  } catch {
    return null;
  }
}

function buildQuery(params = {}) {
  const qs = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== "") {
      qs.set(key, String(value));
    }
  });
  const encoded = qs.toString();
  return encoded ? `?${encoded}` : "";
}

/**
 * Builds the ticket-authenticated SSE stream URL without embedding a Bearer JWT.
 */
export function buildStreamUrl(baseUrl, ticket) {
  return `${baseUrl}/v1/ops/stream?ticket=${encodeURIComponent(ticket)}`;
}

/**
 * Creates a deep client module owning auth token storage, headers,
 * JSON parsing, error normalization, and 401 recovery for all NDR endpoints.
 */
export function createNdrClient({
  baseUrl = API_BASE,
  fetchImpl,
  storage,
  onUnauthorized
} = {}) {
  let unauthorizedHandler = onUnauthorized || null;
  const resolveFetch = () => fetchImpl || globalThis.fetch;
  const resolveStorage = () =>
    storage !== undefined ? storage : getDefaultStorage();

  function getToken() {
    try {
      return resolveStorage()?.getItem(TOKEN_STORAGE_KEY) || "";
    } catch {
      return "";
    }
  }

  function setToken(token) {
    try {
      const store = resolveStorage();
      if (!store) return;
      if (token) store.setItem(TOKEN_STORAGE_KEY, token);
      else store.removeItem(TOKEN_STORAGE_KEY);
    } catch {
      // ignore storage quota/access errors
    }
  }

  function clearToken() {
    setToken("");
  }

  function setUnauthorizedHandler(handler) {
    unauthorizedHandler = handler || null;
    return () => {
      if (unauthorizedHandler === handler) {
        unauthorizedHandler = null;
      }
    };
  }

  async function request(
    path,
    { method = "GET", json, headers = {}, cache } = {},
    { auth = false, handleUnauthorized = false } = {}
  ) {
    const finalHeaders = { ...headers };
    if (json !== undefined) {
      finalHeaders["Content-Type"] = "application/json";
    }
    if (auth) {
      const token = getToken();
      if (token) {
        finalHeaders.Authorization = `Bearer ${token}`;
      }
    }

    const fetchOptions = { method, headers: finalHeaders };
    if (json !== undefined) {
      fetchOptions.body = JSON.stringify(json);
    }
    if (cache !== undefined) {
      fetchOptions.cache = cache;
    }

    const res = await resolveFetch()(`${baseUrl}${path}`, fetchOptions);
    const text = await res.text();
    let data = null;
    try {
      data = text ? JSON.parse(text) : null;
    } catch {
      data = { raw: text };
    }

    if (!res.ok) {
      if (res.status === 401 && handleUnauthorized) {
        clearToken();
        if (unauthorizedHandler) {
          unauthorizedHandler();
        }
      }
      const err = new Error(data?.error || `Request failed (${res.status})`);
      err.status = res.status;
      err.data = data;
      throw err;
    }

    return data;
  }

  const ops = (path, options = {}) =>
    request(path, options, { auth: true, handleUnauthorized: true });

  const pub = (path, options = {}) =>
    request(path, options, { auth: false, handleUnauthorized: false });

  return {
    getToken,
    setToken,
    clearToken,
    setUnauthorizedHandler,

    // Auth
    async login(email, password) {
      const data = await pub("/v1/auth/login", {
        method: "POST",
        json: { email, password }
      });
      if (data?.token) {
        setToken(data.token);
      }
      return data;
    },
    logout() {
      clearToken();
    },

    // Ops (authenticated + global 401 handling)
    getPreferences() {
      return ops("/v1/ops/preferences");
    },
    savePreferences({ country, currency, showRoutingInspector }) {
      return ops("/v1/ops/preferences", {
        method: "PUT",
        json: { country, currency, showRoutingInspector }
      });
    },
    getQueue() {
      return ops("/v1/ops/queue");
    },
    getSseTicket() {
      return ops("/v1/ops/sse/ticket", { method: "POST" });
    },
    getStreamUrl(ticket) {
      return buildStreamUrl(baseUrl, ticket);
    },
    setQueuePaused(paused) {
      return ops("/v1/ops/queue/pause", {
        method: "POST",
        json: { paused }
      });
    },
    syncQueue() {
      return ops("/v1/ops/queue/sync", { method: "POST" });
    },
    getAnalytics() {
      return ops("/v1/ops/analytics");
    },
    getShipments(filters = {}) {
      return ops(`/v1/ops/shipments${buildQuery(filters)}`);
    },
    getShipmentFilters() {
      return ops("/v1/ops/shipments/filters");
    },
    getShipmentDetail(awb) {
      return ops(`/v1/ops/shipments/${encodeURIComponent(awb)}`);
    },
    setConversationTakeover(conversationId, enabled) {
      return ops(`/v1/ops/conversations/${encodeURIComponent(conversationId)}/takeover`, {
        method: "POST",
        json: { enabled }
      });
    },
    sendOperatorReply(conversationId, text) {
      return ops(`/v1/ops/conversations/${encodeURIComponent(conversationId)}/reply`, {
        method: "POST",
        json: { text }
      });
    },
    stepConversationSla(conversationId) {
      return ops(`/v1/ops/conversations/${encodeURIComponent(conversationId)}/sla-step`, {
        method: "POST"
      });
    },

    // Chat simulator (public endpoints, no auth token)
    getChatThreads({ limit = 10, status = "NDR_OPEN" } = {}) {
      return pub(`/v1/chat/threads${buildQuery({ limit, status })}`, {
        cache: "no-store"
      });
    },
    getChat(awb) {
      return pub(`/v1/chat/${encodeURIComponent(awb)}`);
    },
    sendChatTurn(payload) {
      return pub("/v1/chat/turn", {
        method: "POST",
        json: payload
      });
    }
  };
}

export const api = createNdrClient();
