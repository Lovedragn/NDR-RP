export const OPS_STREAM_EVENTS = Object.freeze({
  QUEUE_SNAPSHOT: "queue.snapshot",
  ANALYTICS_DIRTY: "analytics.dirty",
  HEARTBEAT: "heartbeat"
});

export const RECONNECT_BACKOFF_MS = Object.freeze([1000, 2000, 5000, 10000]);

export function parseEventData(raw) {
  if (typeof raw !== "string") return raw;
  if (!raw) return null;
  try {
    return JSON.parse(raw);
  } catch {
    return raw;
  }
}

/**
 * Framework-agnostic SSE connection controller owning:
 * - Single EventSource invariant per active dashboard tab
 * - Fresh single-use ticket fetch on every connect/reconnect
 * - Immediate es.close() on error + capped backoff (1s -> 2s -> 5s -> 10s)
 * - Immediate halt + logout hook on 401 from ticket issuance
 * - Page Visibility API pause/resume
 * - Full listener, timer, and EventSource cleanup on stop()
 */
export function createOpsStreamController({
  requestTicket,
  buildUrl,
  createEventSource = (url) => new globalThis.EventSource(url),
  doc = typeof document !== "undefined" ? document : null,
  setTimer = (fn, delay) => globalThis.setTimeout(fn, delay),
  clearTimer = (id) => globalThis.clearTimeout(id),
  backoffMs = RECONNECT_BACKOFF_MS,
  onQueueSnapshot,
  onAnalyticsDirty,
  onHeartbeat,
  onEvent,
  onStatusChange,
  onUnauthorized,
  onError
} = {}) {
  let handlers = {
    onQueueSnapshot,
    onAnalyticsDirty,
    onHeartbeat,
    onEvent,
    onStatusChange,
    onUnauthorized,
    onError
  };

  let started = false;
  let stopped = false;
  let connecting = false;
  let generation = 0;
  let status = "idle";
  let retryAttempt = 0;
  let retryTimer = null;
  let activeEs = null;
  let activeListeners = [];
  let visibilityHandler = null;

  function setStatus(next) {
    if (status === next) return;
    status = next;
    handlers.onStatusChange?.(next);
  }

  function isHidden() {
    return doc?.visibilityState === "hidden";
  }

  function clearRetryTimer() {
    if (retryTimer !== null) {
      clearTimer(retryTimer);
      retryTimer = null;
    }
  }

  function closeActiveConnection() {
    const es = activeEs;
    activeEs = null;
    if (!es) return;

    for (const [eventName, fn] of activeListeners) {
      es.removeEventListener?.(eventName, fn);
    }
    activeListeners = [];
    es.onopen = null;
    es.onerror = null;
    es.close?.();
  }

  function detachVisibilityListener() {
    if (doc && visibilityHandler) {
      doc.removeEventListener?.("visibilitychange", visibilityHandler);
      visibilityHandler = null;
    }
  }

  function halt(nextStatus = "closed") {
    stopped = true;
    started = false;
    connecting = false;
    generation += 1;
    clearRetryTimer();
    detachVisibilityListener();
    closeActiveConnection();
    setStatus(nextStatus);
  }

  function scheduleReconnect() {
    if (!started || stopped || isHidden()) return;
    if (retryTimer !== null) return;

    const index = Math.min(retryAttempt, backoffMs.length - 1);
    const delay = backoffMs[index];
    retryAttempt += 1;
    setStatus("reconnecting");

    retryTimer = setTimer(() => {
      retryTimer = null;
      connect();
    }, delay);
  }

  function attachEventListener(es, eventName, handler) {
    const wrapped = (event) => {
      if (es !== activeEs || !started || stopped) return;
      const data = parseEventData(event?.data);
      handler(data, event);
      handlers.onEvent?.(eventName, data, event);
    };
    es.addEventListener?.(eventName, wrapped);
    activeListeners.push([eventName, wrapped]);
  }

  async function connect() {
    if (!started || stopped) return;
    if (isHidden()) {
      setStatus("paused");
      return;
    }
    if (activeEs !== null || connecting) return;

    clearRetryTimer();
    connecting = true;
    const myGen = ++generation;
    setStatus("connecting");

    let ticketResponse;
    try {
      ticketResponse = await requestTicket();
    } catch (err) {
      if (myGen !== generation || !started || stopped) {
        return;
      }
      connecting = false;
      if (err?.status === 401) {
        halt("closed");
        handlers.onUnauthorized?.(err);
        return;
      }
      handlers.onError?.(err);
      scheduleReconnect();
      return;
    }

    if (myGen !== generation || !started || stopped) {
      return;
    }
    if (isHidden()) {
      connecting = false;
      setStatus("paused");
      return;
    }

    const ticket = ticketResponse?.ticket;
    if (!ticket) {
      connecting = false;
      handlers.onError?.(new Error("Missing SSE ticket"));
      scheduleReconnect();
      return;
    }

    // Defensive single-connection guard
    if (activeEs !== null) {
      closeActiveConnection();
    }

    connecting = false;
    const url = buildUrl(ticket);
    const es = createEventSource(url);
    activeEs = es;

    es.onopen = () => {
      if (es !== activeEs || !started || stopped) return;
      retryAttempt = 0;
      setStatus("open");
    };

    es.onerror = (event) => {
      if (es !== activeEs) return;
      // Close immediately so the browser never auto-retries with a consumed ticket.
      closeActiveConnection();
      if (!started || stopped) return;
      if (isHidden()) {
        setStatus("paused");
        return;
      }
      handlers.onError?.(event);
      scheduleReconnect();
    };

    attachEventListener(es, OPS_STREAM_EVENTS.QUEUE_SNAPSHOT, (data, event) => {
      retryAttempt = 0;
      handlers.onQueueSnapshot?.(data, event);
    });
    attachEventListener(es, OPS_STREAM_EVENTS.ANALYTICS_DIRTY, (data, event) => {
      handlers.onAnalyticsDirty?.(data, event);
    });
    attachEventListener(es, OPS_STREAM_EVENTS.HEARTBEAT, (data, event) => {
      handlers.onHeartbeat?.(data, event);
    });
  }

  function handleVisibilityChange() {
    if (!started || stopped) return;
    if (isHidden()) {
      generation += 1;
      connecting = false;
      clearRetryTimer();
      closeActiveConnection();
      setStatus("paused");
    } else {
      retryAttempt = 0;
      connect();
    }
  }

  function start() {
    if (started && !stopped) return;
    stopped = false;
    started = true;
    retryAttempt = 0;

    if (doc && !visibilityHandler) {
      visibilityHandler = handleVisibilityChange;
      doc.addEventListener?.("visibilitychange", visibilityHandler);
    }

    if (isHidden()) {
      setStatus("paused");
      return;
    }
    connect();
  }

  function stop() {
    halt("closed");
  }

  function updateHandlers(nextHandlers = {}) {
    handlers = { ...handlers, ...nextHandlers };
  }

  function getState() {
    return {
      started,
      stopped,
      status,
      retryAttempt,
      hasConnection: activeEs !== null,
      hasPendingRetry: retryTimer !== null
    };
  }

  return {
    start,
    stop,
    updateHandlers,
    getState
  };
}
