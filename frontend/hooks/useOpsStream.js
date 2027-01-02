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

  // Update callbacks in place without tearing down the live stream.
  useEffect(() => {
    controllerRef.current?.updateHandlers({
      onQueueSnapshot,
      onAnalyticsDirty,
      onHeartbeat,
      onEvent,
      onUnauthorized,
      onError
    });
  }, [
    onQueueSnapshot,
    onAnalyticsDirty,
    onHeartbeat,
    onEvent,
    onUnauthorized,
    onError
  ]);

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
      onQueueSnapshot,
      onAnalyticsDirty,
      onHeartbeat,
      onEvent,
      onUnauthorized,
      onError,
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
    // Callback updates are synced via updateHandlers() above so changing
    // inline handlers or active dashboard tab never tears down the stream.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [token, client, enabled]);

  return { status };
}
