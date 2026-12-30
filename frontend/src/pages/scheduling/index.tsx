import { go } from '../../layouts/navigation'
import FloorPlan from './FloorPlan'
import { useEffect, useRef, useState } from 'react'
import {
  ArrowDown,
  ArrowUp,
  ChartNoAxesColumn,
  Clock3,
  Footprints,
  ListChecks,
  MapPin,
  RefreshCw,
  Route,
  Timer,
  UsersRound,
  Waypoints,
} from 'lucide-react'
import { get, post, type Catalog, type Congestion, type Plan, type User } from '../../api'
import Comparison from './Comparison'

const demo = ['CT_CHEST', 'US_ABD', 'BLOOD_FAST', 'ECG']
export default function Scheduling({ user }: { user: User }) {
  return user.role === 'PATIENT' ? <MyRoute /> : <Simulator user={user} />
}
function Simulator({ user }: { user: User }) {
  const [catalog, setCatalog] = useState<Catalog>()
  const [codes, setCodes] = useState<string[]>([])
  const [queues, setQueues] = useState<Record<number, number>>({})
  const [plan, setPlan] = useState<Plan>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [query, search] = useState('')
  const [calculating, setCalculating] = useState(false)
  const [notice, setNotice] = useState('')
  const [congestion, setCongestion] = useState<Congestion[]>([])
  const revision = useRef(0)
  const canPublish = ['ADMIN', 'DOCTOR', 'CASHIER'].includes(user.role)

  async function load(publishedRoom?: number) {
    revision.current++
    setBusy(true)
    setError('')
    setCatalog(undefined)
    setPlan(undefined)
    setCongestion([])
    try {
      const data = await get<Catalog>('/scheduling/exam-items')
      const initial = demo.filter((code) => data.items.some((i) => i.examCode === code))
      if (!initial.length) initial.push(...data.items.map((i) => i.examCode))
      setCatalog(data)
      if (publishedRoom === undefined) {
        setCodes(initial)
        setQueues({})
      } else {
        setCodes((prev) => prev.filter((code) => data.items.some((item) => item.examCode === code)))
        setQueues((prev) => {
          const rest = { ...prev }
          delete rest[publishedRoom]
          return rest
        })
      }
      if (!initial.length) setError('当前没有可用的检查项目')
      if (publishedRoom !== undefined)
        setCongestion(await get<Congestion[]>('/analytics/dept-congestion'))
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }
  useEffect(() => {
    void load()
  }, [])
  useEffect(() => {
    const current = ++revision.current
    if (!catalog || !codes.length) {
      setCalculating(false)
      return
    }
    const selected = new Set(
      catalog.items.filter((item) => codes.includes(item.examCode)).map((item) => item.deptId),
    )
    const queueOverrides = Object.fromEntries(
      Object.entries(queues).filter(([id]) => selected.has(Number(id))),
    )
    setCalculating(true)
    const timer = window.setTimeout(async () => {
      try {
        const result = await post<Plan>('/scheduling/optimize', {
          examCodes: codes,
          queueOverrides,
        })
        if (current === revision.current) {
          setPlan(result)
        }
      } catch (e) {
        if (current === revision.current) setError((e as Error).message)
      } finally {
        if (current === revision.current) setCalculating(false)
      }
    }, 180)
    return () => {
      clearTimeout(timer)
      revision.current++
    }
  }, [catalog, codes, queues])

  function invalidate() {
    revision.current++
    setError('')
    setNotice('')
    setPlan(undefined)
  }
  function change(next: string[]) {
    invalidate()
    setCodes(next)
  }
  function preview(id: number, value: number) {
    invalidate()
    setQueues((prev) => ({ ...prev, [id]: Math.max(0, Math.min(10000, Math.round(value))) }))
  }
  async function publish(id: number, name: string) {
    const count = queues[id]
    if (
      count === undefined ||
      !window.confirm('确认将' + name + '的实际排队人数更新为 ' + count + ' 人？')
    )
      return
    setBusy(true)
    setError('')
    setNotice('')
    try {
      await post('/scheduling/simulate-queue', { deptId: id, currentQueueCount: count })
      setNotice(name + '实际队列已更新')
      await load(id)
    } catch (e) {
      const message = (e as Error).message
      await load(id)
      setError((prior) => [message, prior].filter(Boolean).join('。'))
    } finally {
      setBusy(false)
    }
  }
  function move(index: number, step: number) {
    const next = [...codes]
    const [code] = next.splice(index, 1)
    next.splice(index + step, 0, code)
    change(next)
  }
  const items = catalog
    ? [...catalog.items].sort(
        (a, b) =>
          (codes.indexOf(a.examCode) + 1 || Infinity) - (codes.indexOf(b.examCode) + 1 || Infinity),
      )
    : []
  const rooms =
    catalog?.departments.filter((r) =>
      items.some((i) => i.deptId === r.id && codes.includes(i.examCode)),
    ) ?? []
  const constraints = catalog?.dependencies.filter(
    (d) => codes.includes(d.beforeExamCode) && codes.includes(d.afterExamCode),
  )
  return (
    <>
      <div className="pagehead">
        <div>
          <h1>多项检查智能调度</h1>
          <p>根据医学前置条件、实时排队和楼层距离推荐检查顺序</p>
        </div>
        <button
          className="outline-btn"
          disabled={busy}
          onClick={() => {
            setNotice('')
            void load()
          }}
        >
          <RefreshCw size={16} />
          重置演示
        </button>
      </div>
      {notice && <p role="status">{notice}</p>}
      {error && <div role="alert">{error}</div>}
      <div className="columns">
        <fieldset disabled={busy} className="panel min-w-0">
          <h2>
            <ListChecks />
            检查项目<span className="hint ml-auto">已选 {codes.length} 项</span>
          </h2>
          <p className="hint mt-2 mb-3">用箭头调整传统检查顺序</p>
          <input
            className="entry mb-2"
            placeholder="搜索检查名称或分类"
            value={query}
            onChange={(e) => search(e.target.value)}
          />
          <div className="max-h-96 overflow-y-auto">
            {items
              .filter(
                (i) => codes.includes(i.examCode) || (i.name + i.category).includes(query.trim()),
              )
              .map((i) => {
                const idx = codes.indexOf(i.examCode)
                return (
                  <div className="exam" key={i.examCode}>
                    <label>
                      <input
                        type="checkbox"
                        checked={idx >= 0}
                        onChange={() =>
                          change(
                            idx < 0
                              ? [...codes, i.examCode]
                              : codes.filter((c) => c !== i.examCode),
                          )
                        }
                      />
                      {i.name}
                      {i.requiresFasting && <small>空腹</small>}
                    </label>
                    {idx >= 0 && (
                      <>
                        <button
                          aria-label={'上移' + i.name}
                          disabled={!idx}
                          onClick={() => move(idx, -1)}
                        >
                          <ArrowUp />
                        </button>
                        <button
                          aria-label={'下移' + i.name}
                          disabled={idx === codes.length - 1}
                          onClick={() => move(idx, 1)}
                        >
                          <ArrowDown />
                        </button>
                      </>
                    )}
                  </div>
                )
              })}
          </div>
          <hr />
          <h2>
            <UsersRound />
            模拟排队<span className="hint ml-auto">仅本次计算</span>
          </h2>
          <div className="rooms">
            {rooms.map((r) => (
              <div key={r.id} className="space-y-2 border-t py-2">
                <label>
                  {r.name} · {r.floorNo}F
                  <input
                    type="number"
                    aria-label={r.name + '排队人数'}
                    min="0"
                    max="10000"
                    value={queues[r.id] ?? r.currentQueueCount}
                    onChange={(e) => preview(r.id, Number(e.target.value))}
                  />{' '}
                  人
                </label>
                <input
                  type="range"
                  aria-label={r.name + '人数滑块'}
                  min="0"
                  max={Math.max(50, queues[r.id] ?? 0, r.currentQueueCount)}
                  value={queues[r.id] ?? r.currentQueueCount}
                  onChange={(e) => preview(r.id, Number(e.target.value))}
                  style={{ width: '100%' }}
                />
                <small>实际队列 {r.currentQueueCount} 人</small>
                {canPublish &&
                  queues[r.id] !== undefined &&
                  queues[r.id] !== r.currentQueueCount && (
                    <button className="outline-btn" onClick={() => publish(r.id, r.name)}>
                      写入{r.name}实际队列
                    </button>
                  )}
              </div>
            ))}
          </div>
          <button
            disabled={!codes.length || busy || calculating}
            className="outline-btn"
            onClick={() => {
              invalidate()
              setQueues({ ...queues })
            }}
          >
            <Waypoints size={18} />
            重新计算
          </button>
          {congestion.length > 0 && (
            <details className="mt-3">
              <summary>看板实时队列</summary>
              {congestion
                .filter((row) => rooms.some((room) => room.id === row.deptId))
                .map((row) => (
                  <p key={row.deptId}>
                    {row.name} · {row.queue} 人
                  </p>
                ))}
            </details>
          )}
          <details className="hint mt-4">
            <summary>查看医学依赖（{constraints?.length ?? 0} 条）</summary>
            {constraints?.map((d) => (
              <p className="mt-2" key={d.beforeExamCode + d.afterExamCode}>
                {d.reason}
                {d.minGapMinutes > 0 && ' 最小间隔 ' + d.minGapMinutes + ' 分钟。'}
              </p>
            ))}
          </details>
        </fieldset>
        <div className="min-w-0 space-y-5" aria-live="polite">
          {!plan ? (
            <section className="panel empty">
              <Route size={36} />
              {busy || calculating
                ? '正在计算…'
                : codes.length
                  ? '等待路线结果'
                  : '请先选择检查项目'}
            </section>
          ) : (
            <>
              <Results plan={plan} rooms={rooms} queues={queues} />
            </>
          )}
        </div>
      </div>
    </>
  )
}

function Results({
  plan,
  rooms,
  queues,
  live = false,
}: {
  plan: Plan
  rooms: Catalog['departments']
  queues: Record<number, number>
  live?: boolean
}) {
  const [smart, setSmart] = useState(true)
  return (
    <>
      <section className="panel">
        <h2>
          <ChartNoAxesColumn />
          预计用时对比
        </h2>
        <div className="comparison">
          <Comparison plan={plan} />
          <div className="saved">
            <span>{plan.savedMinutes >= 0 ? '预计节省' : '满足约束需多用'}</span>
            <div>
              <strong>{Math.abs(plan.savedMinutes)}</strong> 分钟
            </div>
          </div>
        </div>
      </section>
      <FloorPlan steps={smart ? plan.steps : plan.naiveSteps} rooms={rooms} queues={queues} />
      <section className="panel">
        <div className="linehead">
          <h2>
            <Route />
            检查路线
          </h2>
          <div className="switch">
            <button aria-pressed={smart} onClick={() => setSmart(true)}>
              智能调度
            </button>
            <button aria-pressed={!smart} onClick={() => setSmart(false)}>
              传统顺序
            </button>
          </div>
        </div>
        {!smart && <p className="caution mt-3">按输入顺序估算，可能违反医学前置条件，仅供对比。</p>}
        <ol className="steps">
          {(smart ? plan.steps : plan.naiveSteps).map((s, i) => (
            <li key={s.examCode}>
              <span className="dot">{i + 1}</span>
              <div className="step-title">
                <b>{s.examName}</b>
                <span>
                  第 {s.startOffsetMin}–{s.endOffsetMin} 分钟
                </span>
              </div>
              <div className="stats">
                <span>
                  <MapPin />
                  {s.floorNo}F {rooms.find((r) => r.id === s.deptId)?.name}
                </span>
                <span>
                  <Footprints />
                  步行 {s.walkMinutes} 分
                </span>
                {live && (
                  <span>
                    <UsersRound />
                    前方 {s.queueAhead} 人
                  </span>
                )}
                {!!s.prepMinutes && <span>准备 {s.prepMinutes} 分</span>}
                <span>
                  <Clock3 />
                  等待 {s.waitMinutes} 分
                </span>
                <span>
                  <Timer />
                  检查 {s.serviceMinutes} 分
                </span>
              </div>
              {smart && (
                <details className="hint">
                  <summary>推荐原因</summary>
                  <p>{s.reason}</p>
                </details>
              )}
            </li>
          ))}
        </ol>
      </section>
    </>
  )
}

const arrivalLabels = {
  RESERVED: '待签到 · 已保留顺序',
  READY: '已签到 · 请在检查室附近等候叫号',
  CALLED: '已叫号 · 请配合检查',
  MISSED: '未到场 · 请重新签到',
}
type Arrival = { id: number; state: keyof typeof arrivalLabels; reason: string }
type LiveRoute = {
  arrivals: Record<string, Arrival>
  plan: Plan | null
  rooms: Catalog['departments']
  unpaid: number
  fasting: string[]
}
function MyRoute() {
  const [saving, setSaving] = useState(false)
  const [notice, setNotice] = useState('')
  useEffect(() => {
    if (!notice) return
    const timer = setTimeout(() => setNotice(''), 6000)
    return () => clearTimeout(timer)
  }, [notice])
  async function changeArrival(a: Arrival, name: string, place: string) {
    const leave = a.state === 'READY'
    if (
      saving ||
      !confirm(
        leave
          ? '撤销本次签到？仍保留原缴费顺序。'
          : '确认已到达' + place + '，准备进行' + name + '？',
      )
    )
      return
    setSaving(true)
    setNotice('')
    try {
      await post('/scheduling/steps/' + a.id + (leave ? '/leave' : '/check-in'), {})
      setData(undefined)
    } catch (e) {
      setNotice((e as Error).message)
    } finally {
      setSaving(false)
      reload((x) => x + 1)
    }
  }
  const [data, setData] = useState<LiveRoute>()
  const [updated, setUpdated] = useState('')
  const [error, setError] = useState('')
  const [tick, reload] = useState(0)
  useEffect(() => {
    let active = true,
      loading = false
    async function load() {
      if (loading || document.hidden) return
      loading = true
      try {
        const response = await get<LiveRoute>('/scheduling/my-route')
        if (active) {
          setData(response)
          setUpdated(new Date().toLocaleTimeString('zh-CN'))
          setError('')
        }
      } catch (e) {
        if (active) {
          setError((e as Error).message)
          setData(undefined)
        }
      } finally {
        loading = false
      }
    }
    void load()
    const timer = setInterval(load, 10000)
    window.addEventListener('focus', load)
    document.addEventListener('visibilitychange', load)
    return () => {
      active = false
      clearInterval(timer)
      window.removeEventListener('focus', load)
      document.removeEventListener('visibilitychange', load)
    }
  }, [tick])
  const plan = data?.plan
  const first = plan?.steps[0]
  const active =
    data && Object.values(data.arrivals).find((a) => a.state === 'CALLED' || a.state === 'READY')
  const room = data?.rooms.find((r) => r.id === first?.deptId)
  return (
    <>
      <div className="pagehead">
        <div>
          <h1>我的检查路线</h1>
          <p>按本人已缴费、未完成的检查规划 · 每 10 秒更新{updated && ' · ' + updated}</p>
        </div>
        <button className="outline-btn" onClick={() => reload((x) => x + 1)}>
          <RefreshCw size={16} />
          刷新路线
        </button>
      </div>
      {error && <p role="alert">{error}</p>}
      {notice && <p role="alert">{notice}</p>}
      {data && data.unpaid > 0 && (
        <div className="panel linehead mb-4">
          <b>有 {data.unpaid} 张检查单待缴费，缴费后自动加入路线</b>
          <button className="solid" onClick={() => go('/billing')}>
            去缴费
          </button>
        </div>
      )}
      {!data && !error && <p role="status">正在查询本人检查单…</p>}
      {data &&
        (!plan || !first ? (
          <section className="panel empty">
            <Route size={32} />
            <h2>暂无待检查项目</h2>
            <p>医生开单并完成缴费后，这里会显示检查地点、排队人数和预计用时。</p>
          </section>
        ) : (
          <div className="columns">
            <div className="min-w-0 space-y-5">
              <section className="panel">
                <h2>
                  <MapPin />
                  {active ? arrivalLabels[active.state] : '建议下一站'}
                </h2>
                <p className="mt-4 text-xl font-semibold text-teal-800">{first.examName}</p>
                <p className="mt-2">
                  {room?.name} · {room?.floorNo} 楼 · {room?.zoneIndex} 区
                </p>
                <p className="mt-2">
                  {active?.state === 'CALLED' ? (
                    '请留在当前检查室，完成检查后再前往下一站。'
                  ) : (
                    <>
                      {active ? '现场' : '预计'}前方 {first.queueAhead} 人 · 预计等待{' '}
                      {first.waitMinutes} 分钟
                    </>
                  )}
                </p>
                <p className="hint mt-2">
                  到达检查室后再签到，同一时间只能签到一项。叫号前可撤销，当日未叫号的签到次日失效，排队资格保留。
                </p>
                {!!data.fasting.length && (
                  <p className="caution mt-4">
                    空腹标记 · {data.fasting.join('、')}。请按开单医嘱核对准备要求。
                  </p>
                )}
              </section>
              <section className="panel">
                <h2>
                  <ListChecks />
                  待检查 · {plan.steps.length} 项
                </h2>
                {plan.steps.map((s) => {
                  const a = data.arrivals[s.examCode]
                  const place = data.rooms.find((r) => r.id === s.deptId)?.name ?? ''
                  return (
                    <div className="border-b py-3" key={s.examCode}>
                      <b>
                        {s.stepOrder}　{s.examName}
                      </b>
                      <p className="hint">
                        {place} · {arrivalLabels[a.state]}{' '}
                        {a.state !== 'CALLED' && (
                          <>
                            · {a.state === 'READY' ? '现场' : '预计'}前方 {s.queueAhead} 人
                          </>
                        )}
                      </p>
                      {a.state === 'READY' ? (
                        <button
                          disabled={saving}
                          className="outline-btn mt-2"
                          onClick={() => changeArrival(a, s.examName, place)}
                        >
                          撤销签到
                        </button>
                      ) : (
                        !active &&
                        (a.reason ? (
                          <p className="caution">{a.reason}</p>
                        ) : (
                          <button
                            disabled={saving}
                            className={s === first ? 'solid mt-2' : 'outline-btn mt-2'}
                            onClick={() => changeArrival(a, s.examName, place)}
                          >
                            到达签到
                          </button>
                        ))
                      )}
                    </div>
                  )
                })}
                <p className="hint mt-4">
                  签到前按缴费顺序估算，签到后只统计前方已签到和正在检查的患者。未到场可重新签到，恢复原缴费顺序，不打断已叫号的检查。
                  {active ? '两条路线均从当前检查开始。' : '传统顺序以医生开单顺序为准。'}
                </p>
              </section>
            </div>
            <div className="min-w-0 space-y-5">
              <Results plan={plan} rooms={data.rooms} queues={{}} live />
            </div>
          </div>
        ))}
    </>
  )
}
