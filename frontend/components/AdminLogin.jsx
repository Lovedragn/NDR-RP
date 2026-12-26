"use client";

import { ArrowRight, ShieldCheck } from "lucide-react";
import { Button, ErrorBanner } from "./ui";

export default function AdminLogin({
  email,
  password,
  error,
  loading,
  onEmailChange,
  onPasswordChange,
  onSubmit
}) {
  return (
    <div className="flex min-h-screen items-center justify-center bg-white px-4 py-10 text-zinc-950">
      <div className="w-full max-w-md overflow-hidden rounded-lg border border-zinc-200 bg-white">
        <div className="border-b border-zinc-200 px-8 py-6">
          <div className="inline-flex items-center gap-2.5">
            <div className="flex h-7 w-7 items-center justify-center rounded-md bg-zinc-950 text-white">
              <ShieldCheck className="h-4 w-4" aria-hidden="true" />
            </div>
            <span className="text-sm font-semibold tracking-tight text-zinc-950">
              NDR-RP (Rescue Operations)
            </span>
          </div>

          <h1 className="mt-5 text-xl font-semibold tracking-[-0.02em] text-zinc-950">
            Sign in to Operations
          </h1>
          <p className="mt-1 text-sm text-zinc-600">
            Manage NDR shipments, dual Gemini AI decisions, token spend, and Human Takeover.
          </p>
        </div>

        <form onSubmit={onSubmit} className="space-y-4 px-8 py-6">
          <div>
            <label
              htmlFor="admin-email"
              className="block text-xs font-medium text-zinc-800"
            >
              Admin email
            </label>
            <input
              id="admin-email"
              type="email"
              value={email}
              onChange={(e) => onEmailChange(e.target.value)}
              autoComplete="username"
              required
              className="mt-1.5 h-10 w-full rounded-md border border-zinc-200 bg-white px-3 text-sm text-zinc-950 placeholder:text-zinc-400 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
            />
          </div>

          <div>
            <label
              htmlFor="admin-password"
              className="block text-xs font-medium text-zinc-800"
            >
              Password
            </label>
            <input
              id="admin-password"
              type="password"
              value={password}
              onChange={(e) => onPasswordChange(e.target.value)}
              autoComplete="current-password"
              required
              className="mt-1.5 h-10 w-full rounded-md border border-zinc-200 bg-white px-3 text-sm text-zinc-950 placeholder:text-zinc-400 focus:border-zinc-400 focus:outline-none focus:ring-2 focus:ring-zinc-200"
            />
          </div>

          <ErrorBanner message={error} />

          <Button
            type="submit"
            variant="dark"
            size="lg"
            disabled={loading}
            className="w-full"
          >
            {loading ? "Signing in..." : "Sign in to Ops Console"}
            <ArrowRight className="h-4 w-4" aria-hidden="true" />
          </Button>
        </form>

        <div className="border-t border-zinc-200 px-8 py-4">
          <p className="text-xs text-zinc-600">
            Hackathon demo admin credentials are prefilled for immediate evaluation.
          </p>
        </div>
      </div>
    </div>
  );
}
