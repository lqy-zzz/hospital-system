import { useEffect, useRef } from 'react'
import { BarChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { init, use } from 'echarts/core'
import { SVGRenderer } from 'echarts/renderers'
import type { Congestion, CongestionLevel, DailyRevenue } from './api'

use([BarChart, GridComponent, LegendComponent, TooltipComponent, SVGRenderer])

const levelColor: Record<CongestionLevel, string> = {
  HIGH: '#ef4444',
  MEDIUM: '#f59e0b',
  LOW: '#0284c7',
}

function dateKey(date: Date) {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

export function CongestionChart({ data }: { data: Congestion[] }) {
  const ref = useRef<HTMLDivElement>(null)
  const ordered = [...data].sort((a, b) => b.waitMinutes - a.waitMinutes)
  const hasForecast = ordered.some((item) => item.forecastAvailable)

  useEffect(() => {
    if (!ref.current) return
    const chart = init(ref.current, undefined, { renderer: 'svg' })
    chart.setOption({
      animationDuration: 480,
      color: ['#0284c7', '#7dd3fc', '#f59e0b'],
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        backgroundColor: 'rgba(15, 23, 42, 0.94)',
        borderWidth: 0,
        textStyle: { color: '#f8fafc', fontSize: 12 },
      },
      legend: {
        right: 6,
        top: 0,
        itemWidth: 12,
        itemHeight: 8,
        textStyle: { color: '#64748b', fontSize: 12 },
        data: hasForecast ? ['当前排队', '1 小时预测', '2 小时预测'] : ['当前排队'],
      },
      grid: { left: 112, right: 68, top: 44, bottom: 24, containLabel: false },
      xAxis: {
        type: 'value',
        minInterval: 1,
        name: '排队人数',
        nameGap: 10,
        nameTextStyle: { color: '#94a3b8', fontSize: 11, padding: 0 },
        axisLabel: { color: '#64748b', fontSize: 11 },
        splitLine: { lineStyle: { color: '#e8eff5', type: 'dashed' } },
        axisLine: { show: false },
        axisTick: { show: false },
      },
      yAxis: {
        type: 'category',
        inverse: true,
        data: ordered.map((item) => item.name),
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: {
          color: '#334155',
          fontSize: 12,
          width: 96,
          overflow: 'truncate',
        },
      },
      series: [
        {
          name: '当前排队',
          type: 'bar',
          barWidth: 9,
          barCategoryGap: '38%',
          data: ordered.map((item) => ({
            value: item.queue,
            itemStyle: {
              color: levelColor[item.level],
              borderRadius: [0, 5, 5, 0],
            },
          })),
          label: {
            show: true,
            position: 'right',
            color: '#334155',
            fontSize: 11,
            formatter: '{c}',
          },
        },
        ...(hasForecast
          ? [
              {
                name: '1 小时预测',
                type: 'bar',
                barWidth: 6,
                data: ordered.map((item) =>
                  item.forecastAvailable ? (item.forecast[0]?.predictedQueue ?? null) : null,
                ),
                itemStyle: { color: '#7dd3fc', borderRadius: [0, 4, 4, 0] },
              },
              {
                name: '2 小时预测',
                type: 'bar',
                barWidth: 6,
                data: ordered.map((item) =>
                  item.forecastAvailable ? (item.forecast[1]?.predictedQueue ?? null) : null,
                ),
                itemStyle: { color: '#f59e0b', borderRadius: [0, 4, 4, 0] },
              },
            ]
          : []),
      ],
    })
    const observer = new ResizeObserver(() => chart.resize())
    observer.observe(ref.current)
    return () => {
      observer.disconnect()
      chart.dispose()
    }
  }, [data, hasForecast])

  return (
    <div
      ref={ref}
      className="ana-chart ana-chart-congestion"
      style={{ minHeight: 72 + ordered.length * (hasForecast ? 42 : 28) }}
      role="img"
      aria-label={
        hasForecast
          ? '各科室当前排队人数与未来两小时拥堵预测'
          : '各科室当前排队人数，实时样本不足，尚未生成预测'
      }
    />
  )
}

export function RevenueChart({ data }: { data: DailyRevenue[] }) {
  const ref = useRef<HTMLDivElement>(null)
  const days = Array.from({ length: 7 }, (_, index) => {
    const date = new Date()
    date.setHours(12, 0, 0, 0)
    date.setDate(date.getDate() - (6 - index))
    return {
      key: dateKey(date),
      label: `${date.getMonth() + 1}/${date.getDate()}`,
    }
  })
  const types = [
    { key: 'REG' as const, name: '挂号收入', color: '#0284c7' },
    { key: 'RX' as const, name: '处方收入', color: '#10b981' },
    { key: 'EXAM' as const, name: '检查收入', color: '#f59e0b' },
  ]
  const series = types.map((type) => ({
    value: {
      name: type.name,
      type: 'bar',
      stack: 'revenue',
      barWidth: 22,
      emphasis: { focus: 'series' },
      itemStyle: {
        color: type.color,
        borderRadius: type.key === 'EXAM' ? [5, 5, 0, 0] : [0, 0, 0, 0],
      },
      data: days.map((day) =>
        data
          .filter((row) => row.day === day.key && row.bizType === type.key)
          .reduce((sum, row) => sum + Number(row.amount), 0),
      ),
    },
  }))

  useEffect(() => {
    if (!ref.current) return
    const chart = init(ref.current, undefined, { renderer: 'svg' })
    chart.setOption({
      animationDuration: 520,
      color: types.map((type) => type.color),
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        backgroundColor: 'rgba(15, 23, 42, 0.94)',
        borderWidth: 0,
        textStyle: { color: '#f8fafc', fontSize: 12 },
        valueFormatter: (value: unknown) =>
          '¥' + Number(value ?? 0).toLocaleString('zh-CN', { maximumFractionDigits: 2 }),
      },
      legend: {
        top: 0,
        right: 0,
        itemWidth: 11,
        itemHeight: 8,
        textStyle: { color: '#64748b', fontSize: 11 },
      },
      grid: { left: 48, right: 14, top: 46, bottom: 22 },
      xAxis: {
        type: 'category',
        data: days.map((day) => day.label),
        axisLine: { lineStyle: { color: '#dce6ee' } },
        axisTick: { show: false },
        axisLabel: { color: '#64748b', fontSize: 11 },
      },
      yAxis: {
        type: 'value',
        minInterval: 1,
        axisLabel: {
          color: '#64748b',
          fontSize: 11,
          formatter: (value: number) => (value >= 1000 ? `${value / 1000}k` : String(value)),
        },
        splitLine: { lineStyle: { color: '#e8eff5', type: 'dashed' } },
      },
      series: series.map((item) => item.value),
    })
    const observer = new ResizeObserver(() => chart.resize())
    observer.observe(ref.current)
    return () => {
      observer.disconnect()
      chart.dispose()
    }
  }, [data])

  return (
    <div
      ref={ref}
      className="ana-chart ana-chart-revenue"
      role="img"
      aria-label="近七日挂号、处方与检查收入堆叠趋势"
    />
  )
}
