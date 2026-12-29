import { useEffect, useRef } from 'react'
import { init, use } from 'echarts/core'
import { BarChart } from 'echarts/charts'
import { GridComponent } from 'echarts/components'
import { SVGRenderer } from 'echarts/renderers'
import type { Plan } from '../../api'
use([BarChart, GridComponent, SVGRenderer])

export default function Comparison({ plan }: { plan: Plan }) {
  const ref = useRef<HTMLDivElement>(null)
  useEffect(() => {
    const chart = init(ref.current, undefined, { renderer: 'svg' })
    chart.setOption({
      animation: false,
      grid: { left: 71, right: 78, top: 0, bottom: 0 },
      xAxis: { type: 'value', show: false, max: 'dataMax' },
      yAxis: {
        type: 'category',
        data: ['智能调度', '传统顺序'],
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: { color: '#526782', fontSize: 13, margin: 15 },
      },
      series: [
        {
          type: 'bar',
          barWidth: 14,
          itemStyle: { borderRadius: [0, 4, 4, 0] },
          data: [
            { value: plan.optimizedMinutes, itemStyle: { color: '#007d79' } },
            { value: plan.naiveMinutes, itemStyle: { color: '#a8a8a8' } },
          ],
          label: {
            show: true,
            position: 'right',
            distance: 9,
            formatter: '{c} 分钟',
            color: '#203951',
            fontSize: 13,
          },
        },
      ],
    })
    const observer = new ResizeObserver(() => chart.resize())
    observer.observe(ref.current!)
    return () => {
      observer.disconnect()
      chart.dispose()
    }
  }, [plan])
  return (
    <div
      ref={ref}
      className="h-20"
      role="img"
      aria-label={
        '传统顺序 ' + plan.naiveMinutes + ' 分钟，智能调度 ' + plan.optimizedMinutes + ' 分钟'
      }
    />
  )
}
