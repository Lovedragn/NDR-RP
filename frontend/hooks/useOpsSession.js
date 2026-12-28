"use client";

import { useEffect, useState } from "react";
import { api } from "../lib/api";
import {
  DEFAULT_PREFERENCES,
  DEMO_ADMIN_EMAIL,
  DEMO_ADMIN_PASSWORD
} from "../lib/data";
import {
  loadPreferences,
  normalizePreferences,
  savePreferences
} from "../lib/utils";

export function useOpsSession({ client = api, onNotify } = {}) {
  const [token, setToken] = useState("");
  const [adminEmail, setAdminEmail] = useState(DEMO_ADMIN_EMAIL);
  const [adminPassword, setAdminPassword] = useState(DEMO_ADMIN_PASSWORD);
  const [loginError, setLoginError] = useState("");
  const [loginLoading, setLoginLoading] = useState(false);
  const [preferences, setPreferences] = useState(DEFAULT_PREFERENCES);

  useEffect(() => {
    const saved = client.getToken();
    if (saved) setToken(saved);
    setPreferences(loadPreferences());
    return client.setUnauthorizedHandler(() => {
      setToken("");
    });
  }, [client]);

  useEffect(() => {
    if (!token) return;
    client
      .getPreferences()
      .then((remote) => {
        if (remote && typeof remote === "object") {
          const next = normalizePreferences(remote);
          setPreferences(next);
          savePreferences(next);
        }
      })
      .catch(() => {});
  }, [token, client]);

  async function handleLogin(e) {
    e.preventDefault();
    setLoginError("");
    setLoginLoading(true);
    try {
      const data = await client.login(adminEmail, adminPassword);
      setToken(data.token);
    } catch (err) {
      setLoginError(err.message || "Login failed");
    } finally {
      setLoginLoading(false);
    }
  }

  async function handleUpdatePreferences(nextPrefs) {
    setPreferences(nextPrefs);
    savePreferences(nextPrefs);
    if (!token) return;
    try {
      const saved = await client.savePreferences(nextPrefs);
      if (saved && typeof saved === "object") {
        const synced = normalizePreferences(saved);
        setPreferences(synced);
        savePreferences(synced);
      }
      onNotify?.("Preferences saved to database");
    } catch (err) {
      onNotify?.(err.message || "Failed to save preferences to database");
    }
  }

  function logout() {
    client.logout();
    setToken("");
  }

  return {
    token,
    adminEmail,
    setAdminEmail,
    adminPassword,
    setAdminPassword,
    loginError,
    loginLoading,
    preferences,
    handleLogin,
    handleUpdatePreferences,
    logout
  };
}
