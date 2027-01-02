"use client";

import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import { createOpsStreamController } from "../lib/opsStream";

/**
 * Maintains a single ticket-authenticated SSE stream per active dashboard tab.
 * Deliberately independent of internal dashboard tabs (Overview, Analytics, etc.)
 * so switching views never closes or recreates the EventSource.
 */
export function useOpsStream({
  token,
  client = api,
  enabled = true,
  onQueueSnapshot,
  onAnalyticsDirty,
  onHeartbeat,
  onEvent,
  onUnauthorized,
  onError
} = {}) {
  const [status, setStatus] = useState("idle");
  const controllerRef = useRef(null);
  const handlersRef = useRef({
    onQueueSnapshot,
    onAnalyticsDirty,
    onHeartbeat,
    onEvent,
    onUnauthorized,
    onError
  });

  // Update callbacks in place without tearing down the live stream.
  handlersRef.current = {
    onQueueSnapshot,
    onAnalyticsDirty,
    onHeartbeat,
    onEvent,
    onUnauthorized,
    onError
  };

  useEffect(() => {
    if (!token || !enabled) {
      if (controllerRef.current) {
        controllerRef.current.stop();
        controllerRef.current = null;
      }
      setStatus("idle");
      return undefined;
    }

    const controller = createOpsStreamController({
      requestTicket: () => client.getSseTicket(),
      buildUrl: (ticket) => client.getStreamUrl(ticket),
      onQueueSnapshot: (data, event) =>
        handlersRef.current.onQueueSnapshot?.(data, event),
      onAnalyticsDirty: (data, event) =>
        handlersRef.current.onAnalyticsDirty?.(data, event),
      onHeartbeat: (data, event) =>
        handlersRef.current.onHeartbeat?.(data, event),
      onEvent: (name, data, event) =>
        handlersRef.current.onEvent?.(name, data, event),
      onUnauthorized: (err) => handlersRef.current.onUnauthorized?.(err),
      onError: (err) => handlersRef.current.onError?.(err),
      onStatusChange: (nextStatus) => setStatus(nextStatus)
    });

    controllerRef.current = controller;
    controller.start();

    return () => {
      controller.stop();
      if (controllerRef.current === controller) {
        controllerRef.current = null;
      }
    };
  }, [token, client, enabled]);

  return { status };
}
