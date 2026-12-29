import { useState } from 'react'
import { post } from '../../api'
const fields = [
  ['temperature', '体温', '℃', 25, 50, 37.5, null],
  ['systolicBp', '收缩压', 'mmHg', 1, 350, 140, 90],
  ['diastolicBp', '舒张压', 'mmHg', 1, 250, 90, 60],
  ['heartRate', '心率', '次/分', 1, 300, 101, 60],
  ['spo2', '血氧', '%', 0, 100, null, 95],
  ['respiratoryRate', '呼吸', '次/分', 1, 100, null, null],
] as const
type Key = (typeof fields)[number][0]
export type Vital = Record<Key, number> & { id: number; recordedAt: string; alerts: string[] }
export const measurements = (v?: Vital) => v && Object.fromEntries(fields.map(([k]) => [k, v[k]]))
export function VitalStrip({ v, full = false }: { v?: Vital; full?: boolean }) {
  if (!v) return <span>尚未采集体征</span>
  return (
    <div className={full ? 'vital-grid' : 'vital-strip'}>
      {fields.slice(0, full ? 6 : 5).map(([k, name, unit]) => {
        const arrow = v.alerts.find((s) => s.startsWith(name))?.slice(-1)
        return (
          <span key={k}>
            {name}{' '}
            <b className={arrow ? 'abnormal' : ''}>
              {v[k]}
              {arrow}
            </b>{' '}
            <small>{unit}</small>
          </span>
        )
      })}
    </div>
  )
}
export function VitalForm({
  id,
  regId,
  refresh,
}: {
  id: number
  regId?: number
  refresh: () => void
}) {
  const [values, set] = useState<Partial<Record<Key, string>>>({}),
    [error, fail] = useState(''),
    [busy, lock] = useState(false),
    [result, show] = useState('')
  return (
    <form
      onSubmit={async (e) => {
        e.preventDefault()
        lock(true)
        fail('')
        show('')
        try {
          const v = await post<Vital>('/patients/' + id + '/vitals', {
            regId,
            ...Object.fromEntries(fields.map(([k]) => [k, Number(values[k])])),
          })
          set({})
          show('体征已保存　' + v.alerts.join('、'))
          refresh()
        } catch (e) {
          fail((e as Error).message)
        } finally {
          lock(false)
        }
      }}
    >
      <p className="hint">请核对患者与测量单位。异常标记使用实训阈值。</p>
      <div className="pair">
        {fields.map(([k, name, unit, min, max, hi, lo]) => {
          const n = Number(values[k])
          const flag = !values[k]
            ? ''
            : hi !== null && n >= hi
              ? '偏高 ↑'
              : lo !== null && n < lo
                ? '偏低 ↓'
                : ''
          return (
            <label key={k}>
              {name}（{unit}）<b className="abnormal">{flag}</b>
              <input
                type="number"
                disabled={busy}
                required
                step={k === 'temperature' ? 0.1 : 1}
                min={min}
                max={max}
                value={values[k] ?? ''}
                onChange={(e) => {
                  set({ ...values, [k]: e.target.value })
                  show('')
                }}
              />
            </label>
          )
        })}
      </div>
      {error && <p role="alert">{error}</p>}
      {result && <p role="status">{result}</p>}
      <button className="solid" disabled={busy}>
        保存体征
      </button>
    </form>
  )
}
