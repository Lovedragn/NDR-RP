"use client";

import {
  Bar,
  BarChart,
  CartesianGrid,
  XAxis,
  YAxis
} from "recharts";
import { BarChart3 } from "lucide-react";
import {
  ChartContainer,
  ChartLegend,
  ChartLegendContent,
  ChartTooltip,
  ChartTooltipContent
} from "@/components/ui/chart";
import {
  Empty,
  EmptyHeader,
  EmptyMedia,
  EmptyTitle
} from "@/components/ui/empty";

export function DistributionBarChart({
  data,
  barColor = "hsl(var(--chart-1))",
  height = 240,
  unitLabel = "Shipments"
}) {
  if (!data || data.length === 0) {
    return (
      <Empty className="min-h-40 py-8">
        <EmptyHeader>
          <EmptyMedia variant="icon">
            <BarChart3 />
          </EmptyMedia>
          <EmptyTitle className="text-xs font-normal text-muted-foreground">
            No chart data yet.
          </EmptyTitle>
        </EmptyHeader>
      </Empty>
    );
  }

  const chartConfig = {
    count: {
      label: unitLabel,
      color: barColor
    }
  };

  return (
    <ChartContainer
      config={chartConfig}
      className="aspect-auto w-full"
      style={{ height }}
    >
      <BarChart
        accessibilityLayer
        data={data}
        layout="vertical"
        margin={{ top: 4, right: 16, left: 8, bottom: 4 }}
      >
        <CartesianGrid horizontal={false} />
        <XAxis
          type="number"
          allowDecimals={false}
          tickLine={false}
          axisLine={false}
        />
        <YAxis
          type="category"
          dataKey="name"
          width={132}
          tickLine={false}
          axisLine={false}
        />
        <ChartTooltip
          cursor={{ fill: "hsl(var(--muted))" }}
          content={
            <ChartTooltipContent
              formatter={(value, _name, item) => (
                <div className="flex flex-1 items-center justify-between gap-4 leading-none">
                  <span className="text-muted-foreground">{unitLabel}</span>
                  <span className="font-mono font-medium tabular-nums text-foreground">
                    {item?.payload?.pct !== undefined
                      ? `${value} (${item.payload.pct}%)`
                      : item?.payload?.displayLabel || `${value}`}
                  </span>
                </div>
              )}
            />
          }
        />
        <Bar
          dataKey="count"
          fill="var(--color-count)"
          radius={[0, 4, 4, 0]}
          maxBarSize={22}
        />
      </BarChart>
    </ChartContainer>
  );
}

const brandRescueConfig = {
  totalNdr: {
    label: "Total NDR",
    color: "hsl(var(--chart-3))"
  },
  rescued: {
    label: "Rescued",
    color: "hsl(var(--chart-2))"
  },
  rtoConfirmed: {
    label: "RTO confirmed",
    color: "hsl(var(--chart-4))"
  }
};

export function BrandRescueChart({ rows, height = 260 }) {
  if (!rows || rows.length === 0) {
    return (
      <Empty className="min-h-40 py-8">
        <EmptyHeader>
          <EmptyMedia variant="icon">
            <BarChart3 />
          </EmptyMedia>
          <EmptyTitle className="text-xs font-normal text-muted-foreground">
            No brand performance data yet.
          </EmptyTitle>
        </EmptyHeader>
      </Empty>
    );
  }

  const minChartWidth = Math.max(600, rows.length * 124);

  return (
    <div className="w-full overflow-x-auto pb-2">
      <ChartContainer
        config={brandRescueConfig}
        className="aspect-auto w-full"
        style={{ height, minWidth: `${minChartWidth}px` }}
      >
        <BarChart
          accessibilityLayer
          data={rows}
          margin={{ top: 8, right: 16, left: 0, bottom: 8 }}
        >
          <CartesianGrid vertical={false} />
          <XAxis
            dataKey="brand"
            interval={0}
            tickLine={false}
            axisLine={false}
            tickFormatter={(value) =>
              value && value.length > 16 ? `${value.slice(0, 15)}…` : value
            }
          />
          <YAxis
            allowDecimals={false}
            tickLine={false}
            axisLine={false}
          />
          <ChartTooltip content={<ChartTooltipContent />} />
          <ChartLegend content={<ChartLegendContent />} />
          <Bar
            dataKey="totalNdr"
            fill="var(--color-totalNdr)"
            radius={[4, 4, 0, 0]}
            maxBarSize={28}
          />
          <Bar
            dataKey="rescued"
            fill="var(--color-rescued)"
            radius={[4, 4, 0, 0]}
            maxBarSize={28}
          />
          <Bar
            dataKey="rtoConfirmed"
            fill="var(--color-rtoConfirmed)"
            radius={[4, 4, 0, 0]}
            maxBarSize={28}
          />
        </BarChart>
      </ChartContainer>
    </div>
  );
}
