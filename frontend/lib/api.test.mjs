import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { createNdrClient } from "./api.js";

function createMemoryStorage(initial = {}) {
  const map = new Map(Object.entries(initial));
  return {
    getItem: (k) => (map.has(k) ? map.get(k) : null),
    setItem: (k, v) => map.set(k, String(v)),
    removeItem: (k) => map.delete(k)
  };
}

function createFakeFetch(responder) {
  const calls = [];
  const fetchImpl = async (url, options = {}) => {
    calls.push({ url, options });
    const res = await responder(url, options);
    const status = res.status ?? 200;
    const body =
      typeof res.body === "string"
        ? res.body
        : res.body === undefined
          ? ""
          : JSON.stringify(res.body);
    return {
      ok: status >= 200 && status < 300,
      status,
      text: async () => body
    };
  };
  return { fetchImpl, calls };
}

describe("createNdrClient", () => {
  it("stores token on login and attaches Bearer header to ops requests", async () => {
    const storage = createMemoryStorage();
    const { fetchImpl, calls } = createFakeFetch((url) => {
      if (url.endsWith("/v1/auth/login")) {
        return { body: { token: "jwt-123" } };
      }
      return { body: { paused: false } };
    });

    const client = createNdrClient({
      baseUrl: "http://api.test",
      fetchImpl,
      storage
    });

    await client.login("admin@dellivery.demo", "pw");
    assert.equal(client.getToken(), "jwt-123");
    assert.equal(storage.getItem("ndr_admin_token"), "jwt-123");

    const queue = await client.getQueue();
    assert.deepEqual(queue, { paused: false });
    assert.equal(calls[1].url, "http://api.test/v1/ops/queue");
    assert.equal(calls[1].options.headers.Authorization, "Bearer jwt-123");
  });

  it("clears token, notifies unauthorized handler, and throws on ops 401", async () => {
    const storage = createMemoryStorage({ ndr_admin_token: "stale-jwt" });
    let unauthorizedCalls = 0;
    const { fetchImpl } = createFakeFetch(() => ({
      status: 401,
      body: { error: "Token expired" }
    }));

    const client = createNdrClient({
      baseUrl: "http://api.test",
      fetchImpl,
      storage,
      onUnauthorized: () => {
        unauthorizedCalls += 1;
      }
    });

    await assert.rejects(
      () => client.getAnalytics(),
      (err) => err.status === 401 && err.message === "Token expired"
    );
    assert.equal(unauthorizedCalls, 1);
    assert.equal(client.getToken(), "");
  });

  it("does not trigger onUnauthorized when login returns 401", async () => {
    const storage = createMemoryStorage();
    let unauthorizedCalls = 0;
    const { fetchImpl } = createFakeFetch(() => ({
      status: 401,
      body: { error: "Invalid credentials" }
    }));

    const client = createNdrClient({
      baseUrl: "http://api.test",
      fetchImpl,
      storage,
      onUnauthorized: () => {
        unauthorizedCalls += 1;
      }
    });

    await assert.rejects(
      () => client.login("bad@example.com", "wrong"),
      (err) => err.status === 401 && err.message === "Invalid credentials"
    );
    assert.equal(unauthorizedCalls, 0);
  });

  it("omits Authorization header on chat simulator calls", async () => {
    const storage = createMemoryStorage({ ndr_admin_token: "jwt-123" });
    const { fetchImpl, calls } = createFakeFetch(() => ({
      body: [{ awb: "AWB 1/2" }]
    }));

    const client = createNdrClient({
      baseUrl: "http://api.test",
      fetchImpl,
      storage
    });

    await client.getChatThreads({ limit: 5, status: "NDR_OPEN" });
    assert.equal(
      calls[0].url,
      "http://api.test/v1/chat/threads?limit=5&status=NDR_OPEN"
    );
    assert.equal(calls[0].options.headers.Authorization, undefined);
    assert.equal(calls[0].options.cache, "no-store");

    await client.getChat("AWB 1/2");
    assert.equal(calls[1].url, "http://api.test/v1/chat/AWB%201%2F2");
  });

  it("builds shipment filter queries without empty keys", async () => {
    const { fetchImpl, calls } = createFakeFetch(() => ({ body: [] }));
    const client = createNdrClient({
      baseUrl: "http://api.test",
      fetchImpl,
      storage: createMemoryStorage({ ndr_admin_token: "jwt-123" })
    });

    await client.getShipments({ q: "AWB1", brand: "", status: "NDR_OPEN", date: null });
    assert.equal(
      calls[0].url,
      "http://api.test/v1/ops/shipments?q=AWB1&status=NDR_OPEN"
    );
  });

  it("returns raw text payload when error response is non-JSON", async () => {
    const { fetchImpl } = createFakeFetch(() => ({
      status: 502,
      body: "Bad Gateway"
    }));
    const client = createNdrClient({
      baseUrl: "http://api.test",
      fetchImpl,
      storage: createMemoryStorage()
    });

    await assert.rejects(
      () => client.getQueue(),
      (err) =>
        err.status === 502 &&
        err.message === "Request failed (502)" &&
        err.data.raw === "Bad Gateway"
    );
  });

  it("supports unsubscribing unauthorized handlers", async () => {
    let callsCount = 0;
    const { fetchImpl } = createFakeFetch(() => ({
      status: 401,
      body: { error: "Unauthorized" }
    }));
    const client = createNdrClient({
      baseUrl: "http://api.test",
      fetchImpl,
      storage: createMemoryStorage({ ndr_admin_token: "jwt" })
    });

    const unsubscribe = client.setUnauthorizedHandler(() => {
      callsCount += 1;
    });
    unsubscribe();

    await assert.rejects(() => client.getQueue());
    assert.equal(callsCount, 0);
  });

  it("requests a fresh single-use SSE ticket with Bearer auth and builds stream URL", async () => {
    const { fetchImpl, calls } = createFakeFetch(() => ({
      body: {
        ticket: "opaque+ticket/123=",
        expiresInSeconds: 30,
        expiresAt: "2027-01-01T00:00:30Z"
      }
    }));
    const client = createNdrClient({
      baseUrl: "http://api.test",
      fetchImpl,
      storage: createMemoryStorage({ ndr_admin_token: "jwt-123" })
    });

    const res = await client.getSseTicket();
    assert.equal(res.ticket, "opaque+ticket/123=");
    assert.equal(res.expiresInSeconds, 30);
    assert.equal(calls[0].url, "http://api.test/v1/ops/sse/ticket");
    assert.equal(calls[0].options.method, "POST");
    assert.equal(calls[0].options.headers.Authorization, "Bearer jwt-123");
    assert.equal(
      client.getStreamUrl(res.ticket),
      "http://api.test/v1/ops/stream?ticket=opaque%2Bticket%2F123%3D"
    );
  });

  it("clears token and triggers onUnauthorized when SSE ticket issuance returns 401", async () => {
    const storage = createMemoryStorage({ ndr_admin_token: "expired-jwt" });
    let unauthorizedCalls = 0;
    const { fetchImpl } = createFakeFetch(() => ({
      status: 401,
      body: { error: "Session expired" }
    }));
    const client = createNdrClient({
      baseUrl: "http://api.test",
      fetchImpl,
      storage,
      onUnauthorized: () => {
        unauthorizedCalls += 1;
      }
    });

    await assert.rejects(
      () => client.getSseTicket(),
      (err) => err.status === 401 && err.message === "Session expired"
    );
    assert.equal(unauthorizedCalls, 1);
    assert.equal(client.getToken(), "");
  });
});
