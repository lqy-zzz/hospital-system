import { useEffect, useState } from 'react'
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
import { get, post, type Catalog, type Plan } from '../../api'
import Comparison from './Comparison'

const demo = ['CT_CHEST', 'US_ABD', 'BLOOD_FAST', 'ECG']
export default function Scheduling() {
  const [catalog, setCatalog] = useState<Catalog>()
  const [codes, setCodes] = useState<string[]>([])
  const [queues, setQueues] = useState<Record<number, number>>({})
  const [plan, setPlan] = useState<Plan>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [smart, setSmart] = useState(true)
  async function calculate(examCodes: string[], queueOverrides: Record<number, number>) {
    setBusy(true)
    setError('')
    try {
      const result = await post<Plan>('/scheduling/optimize', { examCodes, queueOverrides })
      setPlan(result)
      setSmart(true)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }
  async function load() {
    setBusy(true)
    setError('')
    setCatalog(undefined)
    setCodes([])
    setPlan(undefined)
    try {
      const data = await get<Catalog>('/scheduling/exam-items')
      const initial = demo.filter((code) => data.items.some((i) => i.examCode === code))
      if (!initial.length) initial.push(...data.items.map((i) => i.examCode))
      setCatalog(data)
      setCodes(initial)
      setQueues({})
      if (!initial.length) {
        setError('当前没有可用的检查项目，请联系管理员确认检查室状态。')
        setBusy(false)
        return
      }
      await calculate(initial, {})
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }
  useEffect(() => {
    void load()
  }, [])
  function change(next: string[]) {
    setCodes(next)
    setPlan(undefined)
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
        <button className="outline-btn" disabled={busy} onClick={load}>
          <RefreshCw size={16} />
          重置演示
        </button>
      </div>
      {error && <div role="alert">{error}</div>}
      <div className="columns">
        <fieldset disabled={busy} className="panel min-w-0">
          <h2>
            <ListChecks />
            检查项目<span className="hint ml-auto">已选 {codes.length} 项</span>
          </h2>
          <p className="hint mt-2 mb-3">用箭头调整传统检查顺序</p>
          {items.map((i) => {
            const idx = codes.indexOf(i.examCode)
            return (
              <div className="exam" key={i.examCode}>
                <label>
                  <input
                    type="checkbox"
                    checked={idx >= 0}
                    onChange={() =>
                      change(idx < 0 ? [...codes, i.examCode] : codes.filter((c) => c !== i.examCode))
                    }
                  />
                  {i.name}
                  {i.requiresFasting && <small>空腹</small>}
                </label>
                {idx >= 0 && (
                  <>
                    <button aria-label={'上移' + i.name} disabled={!idx} onClick={() => move(idx, -1)}>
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
          <hr />
          <h2>
            <UsersRound />
            模拟排队<span className="hint ml-auto">仅本次计算</span>
          </h2>
          <div className="rooms">
            {rooms.map((r) => (
              <label key={r.id}>
                {r.name}
                <span>{r.floorNo}F</span>
                <input
                  type="number"
                  aria-label={r.name + '排队人数'}
                  min="0"
                  max="10000"
                  value={queues[r.id] ?? r.currentQueueCount}
                  onChange={(e) => {
                    setQueues({
                      ...queues,
                      [r.id]: Math.max(0, Math.min(10000, Math.round(Number(e.target.value)))),
                    })
                    setPlan(undefined)
                  }}
                />
                人
              </label>
            ))}
          </div>
          <button
            disabled={!codes.length || busy}
            className="primary"
            onClick={() =>
              calculate(
                codes,
                Object.fromEntries(rooms.filter((r) => r.id in queues).map((r) => [r.id, queues[r.id]])),
              )
            }
          >
            <Waypoints size={19} />
            {busy ? '计算中…' : '生成智能路线'}
          </button>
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
              {busy ? '正在计算…' : codes.length ? '参数已变更，请生成智能路线' : '请先选择检查项目'}
            </section>
          ) : (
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
                {!smart && (
                  <p className="caution mt-3">按输入顺序估算，可能违反医学前置条件，仅供对比。</p>
                )}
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
          )}
        </div>
      </div>
    </>
  )
}
