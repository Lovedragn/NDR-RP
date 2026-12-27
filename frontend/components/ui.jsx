"use client";

import { AlertCircle, Inbox } from "lucide-react";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button as ShadcnButton } from "@/components/ui/button";
import {
  Empty,
  EmptyContent,
  EmptyDescription,
  EmptyHeader,
  EmptyMedia,
  EmptyTitle
} from "@/components/ui/empty";
import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/lib/utils";

const BUTTON_VARIANT_MAP = {
  primary: {
    variant: "default",
    className:
      "border border-blue-600 bg-blue-600 text-white shadow-none hover:border-blue-700 hover:bg-blue-700"
  },
  secondary: {
    variant: "outline",
    className:
      "border-zinc-200 bg-white text-zinc-900 shadow-none hover:border-zinc-300 hover:bg-zinc-50"
  },
  dark: {
    variant: "default",
    className: "border border-zinc-950 bg-zinc-950 text-white shadow-none hover:bg-zinc-800"
  },
  danger: {
    variant: "destructive",
    className:
      "border border-rose-600 bg-rose-600 text-white shadow-none hover:border-rose-700 hover:bg-rose-700"
  },
  success: {
    variant: "default",
    className:
      "border border-emerald-600 bg-emerald-600 text-white shadow-none hover:border-emerald-700 hover:bg-emerald-700"
  },
  ghost: {
    variant: "ghost",
    className: "text-zinc-600 hover:bg-zinc-100 hover:text-zinc-950"
  },
  accent: {
    variant: "default",
    className:
      "border border-amber-600 bg-amber-600 text-white shadow-none hover:border-amber-700 hover:bg-amber-700"
  }
};

const BUTTON_SIZE_MAP = {
  sm: { size: "sm", className: "h-8 px-3 text-xs" },
  md: { size: "default", className: "h-9 px-3.5 text-sm" },
  lg: { size: "lg", className: "h-11 px-5 text-sm" }
};

export function Button({
  variant = "secondary",
  size = "md",
  className = "",
  type = "button",
  ...props
}) {
  const mappedVariant = BUTTON_VARIANT_MAP[variant] || BUTTON_VARIANT_MAP.secondary;
  const mappedSize = BUTTON_SIZE_MAP[size] || BUTTON_SIZE_MAP.md;

  return (
    <ShadcnButton
      type={type}
      variant={mappedVariant.variant}
      size={mappedSize.size}
      className={cn(mappedVariant.className, mappedSize.className, className)}
      {...props}
    />
  );
}

export function StatusPill({ children, className = "" }) {
  return (
    <Badge variant="outline" className={className}>
      {children}
    </Badge>
  );
}

export function ErrorBanner({ message, onRetry }) {
  if (!message) return null;
  return (
    <Alert variant="destructive" className="border-rose-200 bg-white text-rose-800 [&>svg]:text-rose-600">
      <AlertCircle className="size-4" aria-hidden="true" />
      <AlertDescription className="flex flex-wrap items-center justify-between gap-3">
        <span>{message}</span>
        {onRetry && (
          <Button size="sm" variant="secondary" onClick={onRetry}>
            Try again
          </Button>
        )}
      </AlertDescription>
    </Alert>
  );
}

export function EmptyState({ title, description, action }) {
  return (
    <Empty>
      <EmptyHeader>
        <EmptyMedia variant="icon">
          <Inbox />
        </EmptyMedia>
        <EmptyTitle>{title}</EmptyTitle>
        {description && <EmptyDescription>{description}</EmptyDescription>}
      </EmptyHeader>
      {action && <EmptyContent>{action}</EmptyContent>}
    </Empty>
  );
}

export function SkeletonBlock({ className = "h-24 w-full" }) {
  return (
    <Skeleton className={cn("border border-zinc-200 bg-zinc-100", className)} />
  );
}
