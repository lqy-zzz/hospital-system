import { useState } from 'react'
import { go } from '../layouts/navigation'
import { useFlow } from './flow'
export default function PatientAlerts() {
  const { data } = useFlow<{ eventKey: string; message: string }[]>('/scheduling/alerts')
  const [read, mark] = useState<string[]>([])
  const alerts = data?.filter((a) => !read.includes(a.eventKey)) ?? []
  if (!alerts.length) return null
  return (
    <aside
      role="status"
      aria-live="polite"
      className="sticky top-0 z-10 border-l-4 border-teal-700 bg-teal-50 px-5 py-3 flex flex-wrap items-center gap-3"
    >
      <strong>就诊提醒</strong>
      <span>
        {alerts
          .slice(0, 3)
          .map((a) => a.message)
          .join('，')}
        {alerts.length > 3 ? ' 等 ' + alerts.length + ' 条' : ''}
      </span>
      <button className="textlink" onClick={() => go('/journey')}>
        查看就诊进度
      </button>
      <button
        className="textlink"
        onClick={() => mark([...read, ...alerts.map((a) => a.eventKey)])}
      >
        知道了
      </button>
    </aside>
  )
}
