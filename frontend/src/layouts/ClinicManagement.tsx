import { useEffect, useState } from 'react'
import { CalendarDays, RefreshCw } from 'lucide-react'
import { get, post } from '../api'

export type Unit = {
  id: number
  name: string
  deptType: string
  enabled: boolean
  building: string
  floorNo: number
  zoneIndex: number
  avgServiceMinutes: number
  amMinutes: number
  pmMinutes: number
  returnPercent: number
}

type Shift = {
  expired: boolean
  doctorName: string
  deptId: number
  timeSlot: 'AM' | 'PM' | 'NIGHT'
  status: string
  remainQuota: number
  totalQuota: number
}

const periods = { AM: '上午', PM: '下午', NIGHT: '夜诊' }

function day(offset = 0) {
  const d = new Date()
  d.setDate(d.getDate() + offset)
  return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10)
}

export default function ClinicManagement({
  units,
  edit,
  refresh,
}: {
  units: Unit[]
  edit: (unit: Unit) => void
  refresh: (message: string) => void
}) {
  const [date, setDate] = useState(day())
  const [counts, setCounts] = useState(new Map<number, number>())
  const [shifts, setShifts] = useState<Shift[]>()
  const [error, fail] = useState('')
  const [busy, lock] = useState(false)
  const clinics = units
    .filter((u) => u.deptType === 'OUTPATIENT')
    .sort((a, b) => a.floorNo - b.floorNo || a.zoneIndex - b.zoneIndex)

  useEffect(() => {
    let live = true
    setShifts(undefined)
    fail('')
    if (!date) return
    Promise.all([
      get<{ deptId: number; doctors: number }[]>('/admin/roster'),
      get<Shift[]>('/schedules?date=' + date),
    ])
      .then(([staff, slots]) => {
        if (!live) return
        setCounts(new Map(staff.map((s) => [s.deptId, s.doctors])))
        setShifts(slots.filter((s) => s.status !== 'CLOSED'))
      })
      .catch((e) => {
        if (live) fail(e.message)
      })
    return () => {
      live = false
    }
  }, [date, units])

  async function change(unit?: Unit) {
    if (busy) return
    if (
      unit?.enabled &&
      !window.confirm(
        '停用「' + unit.name + '」后暂停挂号、医生分配与自动排班。已有排班保留，确认停用？',
      )
    )
      return
    lock(true)
    fail('')
    try {
      if (unit) {
        const { id, name, deptType, enabled } = unit
        await post('/departments', { id, name, deptType, enabled: !enabled })
        refresh(name + (enabled ? '已停用，已有排班保留。' : '已启用，已为在岗医生补排班次。'))
      } else {
        const n = await post<number>('/admin/roster', {})
        setDate(day())
        refresh(
          n ? '已为未来 7 天补排 ' + n + ' 个班次。' : '当前无需补班，已有排班和号源保持不变。',
        )
      }
    } catch (e) {
      fail((e as Error).message)
    } finally {
      lock(false)
    }
  }

  return (
    <section className="mt-5" aria-label="门诊管理">
      <div className="flex flex-wrap items-center justify-between gap-3 mb-2">
        <h2>
          <CalendarDays size={18} />
          智能排班
        </h2>
        <button className="outline-btn" disabled={busy} onClick={() => void change()}>
          <RefreshCw size={15} />
          立即补排 7 天
        </button>
      </div>
      <p className="hint">
        审核通过后自动排班，每天零点补齐未来 7 天（含今天）。每位医生每 7 天最多自动排 5
        天，每天一个半天，同科轮换上下午。
      </p>
      <p className="hint">
        上午 8 点、下午 14 点开诊，按各班时长、复诊预留和近 28 天接诊均值计算号源。有效记录不足 3
        次时采用科室均值。挂号费 15 元。已有班次保持不变，需要加班时可到「挂号与排班」手动补充。
      </p>
      <div className="actions my-4">
        <label>
          查看排班　
          <input
            className="control"
            type="date"
            value={date}
            onChange={(e) => setDate(e.target.value)}
          />
        </label>
        <button className="textlink" onClick={() => setDate(day())}>
          今天
        </button>
        <button className="textlink" onClick={() => setDate(day(1))}>
          明天
        </button>
        <span className="hint">
          {clinics.filter((c) => c.enabled).length} / {clinics.length} 个门诊开放
        </span>
      </div>
      {error && <p role="alert">{error}</p>}
      {!date ? (
        <p>请选择日期</p>
      ) : !shifts ? (
        !error && <p>正在读取排班…</p>
      ) : (
        <div className="overflow-x-auto">
          <table className="clinical-table" aria-label="门诊排班及号源">
            <thead>
              <tr>
                <th>门诊与位置</th>
                <th>医生数</th>
                <th>出诊安排</th>
                <th>剩余 / 总号源</th>
                <th>状态</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {clinics.map((u) => {
                const slots = shifts.filter((s) => s.deptId === u.id)
                const remain = slots.reduce((n, s) => n + (s.expired ? 0 : s.remainQuota), 0)
                return (
                  <tr key={u.id}>
                    <td>
                      <strong>{u.name}</strong>
                      <div className="hint">
                        {u.building} {u.floorNo}F · {u.zoneIndex}区 · {u.avgServiceMinutes} 分钟
                        <br />
                        上下午 {u.amMinutes} / {u.pmMinutes} 分钟 · 复诊预留 {u.returnPercent}%
                      </div>
                    </td>
                    <td>{counts.get(u.id) ?? 0}</td>
                    <td>
                      {slots.length
                        ? slots.map((s, i) => (
                            <div key={i}>
                              {periods[s.timeSlot]} · {s.doctorName}
                              {s.expired ? '（已结束）' : '（余 ' + s.remainQuota + '）'}
                            </div>
                          ))
                        : u.enabled
                          ? '暂无号源'
                          : '暂停挂号'}
                    </td>
                    <td className="tabular-nums">
                      {slots.length
                        ? remain + ' / ' + slots.reduce((n, s) => n + s.totalQuota, 0)
                        : '—'}
                    </td>
                    <td>{u.enabled ? '开放' : '已停用'}</td>
                    <td>
                      <div className="actions">
                        <button className="textlink" disabled={busy} onClick={() => edit(u)}>
                          编辑
                        </button>
                        <button
                          className={u.enabled ? 'textlink delete-account' : 'textlink'}
                          disabled={busy}
                          onClick={() => void change(u)}
                        >
                          {u.enabled ? '停用' : '启用'}
                        </button>
                      </div>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}
