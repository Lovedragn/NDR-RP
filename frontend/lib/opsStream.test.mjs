import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  OPS_STREAM_EVENTS,
  RECONNECT_BACKOFF_MS,
  createOpsStreamController
} from "./opsStream.js";

function createFakeEventSourceFactory() {
  const instances = [];
  const createEventSource = (url) => {
    const listeners = new Map();
    const es = {
      url,
      closed: false,
      closeCalls: 0,
      onopen: null,
      onerror: null,
      addEventListener(name, fn) {
        if (!listeners.has(name)) listeners.set(name, new Set());
        listeners.get(name).add(fn);
      },
      removeEventListener(name, fn) {
        listeners.get(name)?.delete(fn);
      },
      listenerCount(name) {
        return name
          ? listeners.get(name)?.size || 0
          : [...listeners.values()].reduce((sum, set) => sum + set.size, 0);
      },
      close() {
        this.closed = true;
        this.closeCalls += 1;
      },
      emitOpen() {
        this.onopen?.({});
      },
      emitError(err = {}) {
        this.onerror?.(err);
      },
      emit(name, data) {
        const event = {
          type: name,
          data: typeof data === "string" ? data : JSON.stringify(data)
        };
        for (const fn of [...(listeners.get(name) || [])]) {
          fn(event);
        }
      }
    };
    instances.push(es);
    return es;
  };
  return { createEventSource, instances };
}

function createFakeDocument(initialState = "visible") {
  const listeners = new Map();
  return {
    visibilityState: initialState,
    addEventListener(name, fn) {
      if (!listeners.has(name)) listeners.set(name, new Set());
      listeners.get(name).add(fn);
    },
    removeEventListener(name, fn) {
      listeners.get(name)?.delete(fn);
    },
    listenerCount(name) {
      return listeners.get(name)?.size || 0;
    },
    setVisibility(next) {
      this.visibilityState = next;
      for (const fn of [...(listeners.get("visibilitychange") || [])]) {
        fn({});
      }
    }
  };
}

function createFakeTimers() {
  let nextId = 1;
  const scheduled = [];
  const cleared = [];

  const setTimer = (fn, delay) => {
    const entry = { id: nextId++, fn, delay, cancelled: false };
    scheduled.push(entry);
    return entry.id;
  };

  const clearTimer = (id) => {
    const entry = scheduled.find((t) => t.id === id);
    if (entry) {
      entry.cancelled = true;
      cleared.push(id);
    }
  };

  const runNext = async () => {
    const entry = scheduled.find((t) => !t.cancelled && !t.ran);
    if (!entry) return false;
    entry.ran = true;
    entry.fn();
    await flushAsync();
    return true;
  };

  return {
    setTimer,
    clearTimer,
    scheduled,
    cleared,
    delays: () => scheduled.map((t) => t.delay),
    activeCount: () => scheduled.filter((t) => !t.cancelled && !t.ran).length,
    runNext
  };
}

async function flushAsync() {
  for (let i = 0; i < 6; i += 1) {
    await Promise.resolve();
  }
}

describe("createOpsStreamController", () => {
  it("keeps exactly one EventSource on repeated start() calls", async () => {
    let ticketCalls = 0;
    const { createEventSource, instances } = createFakeEventSourceFactory();
    const doc = createFakeDocument("visible");

    const controller = createOpsStreamController({
      requestTicket: async () => ({ ticket: `t-${++ticketCalls}` }),
      buildUrl: (ticket) => `http://api.test/v1/ops/stream?ticket=${ticket}`,
      createEventSource,
      doc
    });

    controller.start();
    controller.start();
    await flushAsync();
    controller.start();
    await flushAsync();

    assert.equal(ticketCalls, 1);
    assert.equal(instances.length, 1);
    assert.equal(instances[0].url, "http://api.test/v1/ops/stream?ticket=t-1");
    assert.equal(doc.listenerCount("visibilitychange"), 1);
    controller.stop();
  });

  it("handles React Strict Mode mount-unmount-remount with only one live EventSource", async () => {
    let resolveFirstTicket;
    let ticketCalls = 0;
    const { createEventSource, instances } = createFakeEventSourceFactory();
    const doc = createFakeDocument("visible");

    const requestTicket = () => {
      ticketCalls += 1;
      if (ticketCalls === 1) {
        return new Promise((resolve) => {
          resolveFirstTicket = resolve;
        });
      }
      return Promise.resolve({ ticket: `t-${ticketCalls}` });
    };

    const first = createOpsStreamController({
      requestTicket,
      buildUrl: (ticket) => `http://api.test/v1/ops/stream?ticket=${ticket}`,
      createEventSource,
      doc
    });
    const second = createOpsStreamController({
      requestTicket,
      buildUrl: (ticket) => `http://api.test/v1/ops/stream?ticket=${ticket}`,
      createEventSource,
      doc
    });

    // Strict Mode: mount 1 -> unmount 1 -> mount 2
    first.start();
    first.stop();
    second.start();

    // First ticket resolves late; must be ignored by stopped controller
    resolveFirstTicket({ ticket: "stale-t-1" });
    await flushAsync();

    assert.equal(instances.length, 1);
    assert.equal(instances[0].url, "http://api.test/v1/ops/stream?ticket=t-2");
    assert.equal(doc.listenerCount("visibilitychange"), 1);
    second.stop();
    assert.equal(doc.listenerCount("visibilitychange"), 0);
  });

  it("closes immediately on error and reconnects with capped backoff using fresh tickets", async () => {
    let ticketCalls = 0;
    const { createEventSource, instances } = createFakeEventSourceFactory();
    const timers = createFakeTimers();
    const doc = createFakeDocument("visible");

    const controller = createOpsStreamController({
      requestTicket: async () => ({ ticket: `fresh-${++ticketCalls}` }),
      buildUrl: (ticket) => `http://api.test/v1/ops/stream?ticket=${ticket}`,
      createEventSource,
      doc,
      setTimer: timers.setTimer,
      clearTimer: timers.clearTimer,
      backoffMs: RECONNECT_BACKOFF_MS
    });

    controller.start();
    await flushAsync();
    assert.equal(instances.length, 1);

    // 5 consecutive stream errors -> 1000, 2000, 5000, 10000, 10000
    for (let i = 0; i < 5; i += 1) {
      const es = instances[i];
      es.emitError();
      assert.equal(es.closeCalls, 1);
      assert.equal(es.closed, true);
      assert.equal(controller.getState().hasConnection, false);
      await timers.runNext();
    }

    assert.deepEqual(timers.delays(), [1000, 2000, 5000, 10000, 10000]);
    assert.equal(ticketCalls, 6);
    assert.equal(instances.length, 6);
    assert.equal(
      instances[5].url,
      "http://api.test/v1/ops/stream?ticket=fresh-6"
    );

    // Opening resets backoff back to 1000ms
    instances[5].emitOpen();
    assert.equal(controller.getState().status, "open");
    instances[5].emitError();
    assert.equal(timers.delays().at(-1), 1000);

    // Snapshot also resets backoff back to 1000ms
    await timers.runNext();
    instances[6].emit(OPS_STREAM_EVENTS.QUEUE_SNAPSHOT, { paused: false });
    instances[6].emitError();
    assert.equal(timers.delays().at(-1), 1000);

    controller.stop();
  });

  it("stops retries immediately and triggers onUnauthorized on ticket 401", async () => {
    let ticketCalls = 0;
    let unauthorizedCalls = 0;
    const { createEventSource, instances } = createFakeEventSourceFactory();
    const timers = createFakeTimers();
    const doc = createFakeDocument("visible");

    const controller = createOpsStreamController({
      requestTicket: async () => {
        ticketCalls += 1;
        const err = new Error("Unauthorized");
        err.status = 401;
        throw err;
      },
      buildUrl: (ticket) => `http://api.test/v1/ops/stream?ticket=${ticket}`,
      createEventSource,
      doc,
      setTimer: timers.setTimer,
      clearTimer: timers.clearTimer,
      onUnauthorized: () => {
        unauthorizedCalls += 1;
      }
    });

    controller.start();
    await flushAsync();

    assert.equal(ticketCalls, 1);
    assert.equal(unauthorizedCalls, 1);
    assert.equal(instances.length, 0);
    assert.equal(timers.activeCount(), 0);
    assert.equal(doc.listenerCount("visibilitychange"), 0);
    assert.equal(controller.getState().stopped, true);
    assert.equal(controller.getState().status, "closed");
  });

  it("pauses on hidden tab, cancels pending retry, and reconnects with fresh ticket on visible", async () => {
    let ticketCalls = 0;
    const { createEventSource, instances } = createFakeEventSourceFactory();
    const timers = createFakeTimers();
    const doc = createFakeDocument("visible");

    const controller = createOpsStreamController({
      requestTicket: async () => ({ ticket: `vis-${++ticketCalls}` }),
      buildUrl: (ticket) => `http://api.test/v1/ops/stream?ticket=${ticket}`,
      createEventSource,
      doc,
      setTimer: timers.setTimer,
      clearTimer: timers.clearTimer
    });

    controller.start();
    await flushAsync();
    assert.equal(instances.length, 1);

    // Hide tab -> closes active connection immediately
    doc.setVisibility("hidden");
    assert.equal(instances[0].closeCalls, 1);
    assert.equal(controller.getState().status, "paused");
    assert.equal(controller.getState().hasConnection, false);

    // Visible -> opens fresh connection with new ticket
    doc.setVisibility("visible");
    await flushAsync();
    assert.equal(instances.length, 2);
    assert.equal(instances[1].url, "http://api.test/v1/ops/stream?ticket=vis-2");

    // Error schedules retry; hiding cancels pending timer
    instances[1].emitError();
    assert.equal(timers.activeCount(), 1);
    doc.setVisibility("hidden");
    assert.equal(timers.activeCount(), 0);
    assert.equal(controller.getState().status, "paused");

    // Visible again -> opens fresh connection without waiting for cancelled timer
    doc.setVisibility("visible");
    await flushAsync();
    assert.equal(instances.length, 3);
    assert.equal(instances[2].url, "http://api.test/v1/ops/stream?ticket=vis-3");

    controller.stop();
  });

  it("delivers queue.snapshot, analytics.dirty, heartbeat and cleans up fully on stop()", async () => {
    const snapshots = [];
    const dirtyEvents = [];
    const heartbeats = [];
    const allEvents = [];
    const { createEventSource, instances } = createFakeEventSourceFactory();
    const timers = createFakeTimers();
    const doc = createFakeDocument("visible");

    const controller = createOpsStreamController({
      requestTicket: async () => ({ ticket: "ev-1" }),
      buildUrl: (ticket) => `http://api.test/v1/ops/stream?ticket=${ticket}`,
      createEventSource,
      doc,
      setTimer: timers.setTimer,
      clearTimer: timers.clearTimer,
      onQueueSnapshot: (data) => snapshots.push(data),
      onAnalyticsDirty: (data) => dirtyEvents.push(data),
      onHeartbeat: (data) => heartbeats.push(data),
      onEvent: (name, data) => allEvents.push({ name, data })
    });

    controller.start();
    await flushAsync();

    const es = instances[0];
    assert.equal(es.listenerCount(), 3);

    es.emit(OPS_STREAM_EVENTS.QUEUE_SNAPSHOT, { paused: false, counts: { queued: 2 } });
    es.emit(OPS_STREAM_EVENTS.ANALYTICS_DIRTY, { version: 7 });
    es.emit(OPS_STREAM_EVENTS.HEARTBEAT, { ts: "2027-01-01T00:00:15Z" });

    assert.deepEqual(snapshots, [{ paused: false, counts: { queued: 2 } }]);
    assert.deepEqual(dirtyEvents, [{ version: 7 }]);
    assert.deepEqual(heartbeats, [{ ts: "2027-01-01T00:00:15Z" }]);
    assert.equal(allEvents.length, 3);

    controller.stop();
    assert.equal(es.closed, true);
    assert.equal(es.listenerCount(), 0);
    assert.equal(doc.listenerCount("visibilitychange"), 0);
    assert.equal(timers.activeCount(), 0);
    assert.equal(controller.getState().status, "closed");

    // Events emitted after stop must not be delivered
    es.emit(OPS_STREAM_EVENTS.QUEUE_SNAPSHOT, { paused: true });
    assert.equal(snapshots.length, 1);
  });
});
