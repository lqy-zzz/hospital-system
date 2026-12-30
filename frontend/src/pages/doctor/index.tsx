import { useEffect, useState, useRef } from 'react'
import {
  Clock3,
  UsersRound,
  Stethoscope,
  CheckCircle2,
  RefreshCw,
  Search,
  ClipboardList,
  ArrowRight,
  ShieldAlert,
} from 'lucide-react'
import {
  get,
  post,
  getCurrentConsultation,
  type User,
  type DoctorQueueItem,
  type DoctorSummary,
  type CurrentConsultation,
} from '../../api'
import { chart, priority, duty } from '../../layouts/navigation'

export function Risk({ tags }: { tags?: string | null }) {
  return (
    <span className={'risk ' + (tags?.trim() ? 'red' : 'amber')}>
      <ShieldAlert size={15} />
      {tags?.trim() ? '过敏：' + tags : '过敏史：未采集（请当面核对）'}
    </span>
  )
}
type Duty = {
  expired: boolean
  date: string
  shift: 'AM' | 'PM' | 'NIGHT'
  clinic: string
  remaining: number
  total: number
}

function MyRoster() {
  const [rows, setRows] = useState<Duty[]>()
  const [error, fail] = useState('')
  const [open, toggle] = useState(false)
  useEffect(() => {
    if (!open) return
    let live = true
    fail('')
    setRows(undefined)
    get<Duty[]>('/doctor/roster')
      .then((data) => {
        if (live) setRows(data)
      })
      .catch((e) => {
        if (live) fail(e.message)
      })
    return () => {
      live = false
    }
  }, [open])

  return (
    <details className="panel mb-4" onToggle={(e) => toggle(e.currentTarget.open)}>
      <summary className="cursor-pointer font-semibold">我的排班 · 未来 7 天</summary>
      {error ? (
        <p role="alert">{error}</p>
      ) : !rows ? (
        <p>正在读取班表…</p>
      ) : !rows.length ? (
        <p className="hint">未来 7 天暂无出诊安排</p>
      ) : (
        <div className="overflow-x-auto">
          <table className="clinical-table">
            <thead>
              <tr>
                <th>日期</th>
                <th>时段</th>
                <th>门诊</th>
                <th>剩余 / 总号源</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.date + r.shift}>
                  <td>{r.date}</td>
                  <td>{{ AM: '上午', PM: '下午', NIGHT: '夜诊' }[r.shift]}</td>
                  <td>{r.clinic}</td>
                  <td>{r.expired ? '已结束' : r.remaining + ' / ' + r.total}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </details>
  )
}
type Finished = Pick<
  DoctorQueueItem,
  'id' | 'patientId' | 'patientName' | 'queueNumber' | 'deptId'
> & { consultEnd: string }
function minutes(r: DoctorQueueItem) {
  return r.checkedInAt
    ? Math.max(0, Math.floor((Date.now() - Date.parse(r.checkedInAt)) / 60000))
    : 0
}
export default function Queue({
  user,
  clinic = 0,
  identify,
}: {
  user: User
  clinic?: number
  identify?: (u: User) => void
}) {
  const [current, setCurrent] = useState<CurrentConsultation | null>(),
    [queue, setQueue] = useState<DoctorQueueItem[]>([]),
    [done, setDone] = useState<Finished[]>([]),
    [summary, setSummary] = useState<DoctorSummary>()
  const [error, fail] = useState(''),
    [busy, lock] = useState(true),
    [filter, pick] = useState(''),
    [name, search] = useState(''),
    [overview, toggle] = useState(false)
  const serial = useRef(0)
  const foreground = useRef(false)
  const polling = useRef(false)
  async function load(message = '', silent = false) {
    if (silent && (foreground.current || polling.current || document.hidden)) return
    if (silent) polling.current = true
    else {
      foreground.current = true
      lock(true)
      fail(message)
    }
    const n = ++serial.current
    try {
      const [me, c, q, d, s] = await Promise.all([
        get<User>('/auth/me'),
        getCurrentConsultation(),
        get<DoctorQueueItem[]>('/doctor/queue'),
        get<Finished[]>('/doctor/completed'),
        get<DoctorSummary>('/doctor/summary'),
      ])
      if (n !== serial.current) return
      identify?.(me)
      setCurrent(c)
      setQueue(q)
      setDone(d)
      setSummary(s)
      if (silent) fail('')
    } catch (e) {
      if (n === serial.current && !silent) {
        setCurrent(undefined)
        fail((e as Error).message + '，请刷新后再叫号')
      }
    } finally {
      if (silent) polling.current = false
      else if (n === serial.current) {
        foreground.current = false
        lock(false)
      }
    }
  }
  useEffect(() => {
    const refresh = () => void load()
    refresh()
    window.addEventListener('his:duty', refresh)
    const sync = () => void load('', true)
    window.addEventListener('focus', sync)
    document.addEventListener('visibilitychange', sync)
    const timer = setInterval(sync, 10000)
    return () => {
      serial.current++
      window.removeEventListener('his:duty', refresh)
      window.removeEventListener('focus', sync)
      document.removeEventListener('visibilitychange', sync)
      clearInterval(timer)
    }
  }, [])
  async function call(row: DoctorQueueItem) {
    foreground.current = true
    lock(true)
    const n = ++serial.current
    try {
      await post('/doctor/registrations/' + row.id + '/call', {})
      if (n === serial.current) chart(row.patientId)
    } catch (e) {
      if (n === serial.current) await load((e as Error).message)
    }
  }
  const waiting = queue.filter((r) => !clinic || r.deptId === clinic)
  const complete = done.filter((r) => !clinic || r.deptId === clinic)
  const rows = waiting.filter(
    (r) => (!filter || r.triagePriority === filter) && (!name || r.patientName?.includes(name)),
  )
  const avg = waiting.length
    ? Math.round(waiting.reduce((n, r) => n + minutes(r), 0) / waiting.length)
    : '—'
  const kpis = [
    ['候诊人数', waiting.length, UsersRound],
    ['接诊中', current ? 1 : 0, Stethoscope],
    ['已完诊', complete.length, CheckCircle2],
    ['平均等待', avg, Clock3],
  ] as const
  return (
    <div className="queue">
      <div className="pagehead">
        <div>
          <h1>门诊服务队列</h1>
          <p>
            {new Date().toLocaleDateString('zh-CN', { dateStyle: 'full' })}　{user.realName} ·{' '}
            {duty[user.onDutyStatus]}　今日剩余号源 {summary?.remainQuota ?? '—'}
          </p>
        </div>
        <button className="outline-btn" disabled={busy} onClick={() => load()}>
          <RefreshCw size={16} />
          刷新队列
        </button>
      </div>
      <MyRoster />
      <div className="tabbar">
        {['诊室总览', '候诊与接诊队列'].map((label, i) => (
          <button key={label} aria-pressed={overview === (i === 0)} onClick={() => toggle(i === 0)}>
            {label}
          </button>
        ))}
      </div>
      {error && <p role="alert">{error}</p>}
      <div className="metrics">
        {kpis.map(([label, value, Icon], i) => (
          <div key={label}>
            <Icon size={21} />
            <span>{label}</span>
            <strong>{summary ? value : '—'}</strong>
            <small>{i === 3 ? '分钟' : '人'}</small>
          </div>
        ))}
      </div>
      {overview ? (
        <section className="panel">
          <h2>候诊分布</h2>
          {Object.entries(priority).map(([key, label]) => {
            const num = waiting.filter((r) => r.triagePriority === key).length
            return (
              <div key={key} className="distribution">
                <span className={'badge ' + key}>{label}</span>
                <progress max={waiting.length || 1} value={num} />
                {num} 人
                <button
                  className="textlink"
                  onClick={() => {
                    pick(key)
                    search('')
                    toggle(false)
                  }}
                >
                  查看队列
                </button>
              </div>
            )
          })}
        </section>
      ) : (
        <>
          <section className="panel">
            <h2>接诊中</h2>
            {current ? (
              <div className="actions">
                <b className="ticket">{current.queueNumber} 号</b>
                <b>{current.patientName}</b>
                <Risk tags={current.allergyTags} />
                <span>开始于 {current.consultStart?.slice(11, 16)}</span>
                <button className="solid ml-auto" onClick={() => chart(current.patientId)}>
                  继续接诊 <ArrowRight size={16} />
                </button>
              </div>
            ) : (
              <p className="quiet">
                {current === undefined
                  ? '正在核对接诊状态'
                  : '暂无进行中的接诊，请从下方候诊表叫号。'}
              </p>
            )}
          </section>
          <section className="panel">
            <div className="linehead">
              <h2>候诊总表</h2>
              <div className="actions">
                <label className="lookup">
                  <Search size={16} />
                  <input
                    placeholder="搜索患者姓名"
                    value={name}
                    onChange={(e) => search(e.target.value)}
                  />
                </label>
                <select
                  aria-label="筛选优先级"
                  className="entry"
                  value={filter}
                  onChange={(e) => pick(e.target.value)}
                >
                  <option value="">全部优先级</option>
                  {Object.entries(priority).map(([k, v]) => (
                    <option key={k} value={k}>
                      {v}
                    </option>
                  ))}
                </select>
              </div>
            </div>
            <div className="scroll-table">
              <table className="clinical-table">
                <thead>
                  <tr>
                    {[
                      '队列号',
                      '姓名',
                      '分诊优先级',
                      '签到时间',
                      '等待时长',
                      '过敏与风险',
                      '操作',
                    ].map((h) => (
                      <th key={h}>{h}</th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {rows.map((r) => (
                    <tr key={r.id}>
                      <td>
                        <b className="ticket">{r.queueNumber}</b>
                      </td>
                      <td>
                        <button className="textlink" onClick={() => chart(r.patientId)}>
                          {r.patientName}
                        </button>
                        {r.status === 'RETURN_WAIT' && <span className="badge blue">复诊</span>}
                      </td>
                      <td>
                        <span className={'badge ' + r.triagePriority}>
                          {priority[r.triagePriority]}
                        </span>
                      </td>
                      <td>{r.checkedInAt?.slice(11, 16)}</td>
                      <td>{minutes(r)} 分钟</td>
                      <td>
                        <Risk tags={r.allergyTags} />
                      </td>
                      <td>
                        <div className="actions">
                          <button
                            className="solid"
                            disabled={busy || current !== null || user.onDutyStatus !== 'ON_DUTY'}
                            onClick={() => call(r)}
                          >
                            叫号
                          </button>
                          <button className="textlink" onClick={() => chart(r.patientId)}>
                            患者全景
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {!rows.length && (
              <div className="vacant">
                <ClipboardList />{' '}
                {waiting.length ? '没有符合筛选条件的患者' : '暂无已缴挂号费的候诊患者'}
                <button
                  className="textlink"
                  onClick={() => {
                    search('')
                    pick('')
                    void load()
                  }}
                >
                  刷新全部
                </button>
              </div>
            )}
          </section>
          <section className="panel">
            <h2>已完诊记录</h2>
            {complete.map((r) => (
              <div key={r.id} className="actions rowline">
                <b>{r.queueNumber} 号</b>
                {r.patientName}
                <span>{r.consultEnd?.slice(11, 16)} 完诊</span>
                <button className="textlink ml-auto" onClick={() => chart(r.patientId)}>
                  查看病历
                </button>
              </div>
            ))}
            {!complete.length && <p className="quiet">今日尚无完诊记录</p>}
          </section>
        </>
      )}
    </div>
  )
}
