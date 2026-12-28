import { useEffect, useRef, useState } from 'react'
import {
  CheckCircle2,
  ClipboardList,
  Clock3,
  Footprints,
  MapPin,
  Pill,
  Plus,
  RefreshCw,
  Route,
  ShieldAlert,
  ShieldCheck,
  Stethoscope,
  Timer,
  Trash2,
  UserRound,
  UsersRound,
} from 'lucide-react'
import {
  get,
  post,
  getCurrentConsultation,
  ApiError,
  type Audit,
  type AuditHit,
  type Catalog,
  type CurrentConsultation,
  type DoctorQueueItem,
  type DoctorSummary,
  type Drug,
  type SavedStep,
  type User,
} from '../../api'

type DutyStatus = 'ON_DUTY' | 'PAUSED' | 'OFF_DUTY'
type DrugView = Drug & { price: number; stockQty: number; lowStock?: boolean }
type RxLine = { drugId: number; qty: number; dosageUsage: string }
type ExamOrderView = {
  id: number
  orderNo: string
  naiveMinutes: number
  optimizedMinutes: number
  savedMinutes: number
  status: string
  totalAmount: number
}
type RxResult = { prescription: { id: number; rxNo: string; status: string }; audit: Audit }

const dutyLabels: Record<DutyStatus, string> = {
  ON_DUTY: '在岗',
  PAUSED: '暂停接诊',
  OFF_DUTY: '离岗',
}
const ruleNames: Record<string, string> = {
  ALLERGY: '过敏史',
  INTERACTION: '配伍禁忌',
  DUPLICATE: '重复用药',
  OVERDOSE: '超量用药',
}

export default function DoctorPage({ user }: { user: User }) {
  const [summary, setSummary] = useState<DoctorSummary>()
  const [queue, setQueue] = useState<DoctorQueueItem[]>([])
  const [duty, setDuty] = useState<DutyStatus>(user.onDutyStatus ?? 'OFF_DUTY')
  const [current, setCurrent] = useState<DoctorQueueItem | null>(null)
  // 用 ref 跟踪当前挂号 ID，避免旧患者请求的迟到响应覆盖新患者界面。
  const currentRegIdRef = useRef<number | null>(null)
  const orderRef = useRef<number | null>(null)
  // 接诊查询序号：并发/迟到响应只允许最后一次结果落地，旧响应直接丢弃。
  const loadSeqRef = useRef(0)
  // 病历是否存在尚未保存的本地修改；同一挂号刷新时保留，切换/结束接诊时清空。
  const recordDirtyRef = useRef(false)

  function applyCurrent(item: DoctorQueueItem | null) {
    currentRegIdRef.current = item?.id ?? null
    setCurrent(item)
  }
  function applyOrder(order: ExamOrderView | null) {
    orderRef.current = order?.id ?? null
    setOrder(order)
  }

  const [chiefComplaint, setChiefComplaint] = useState('')
  const [presentIllness, setPresentIllness] = useState('')
  const [diagnosis, setDiagnosis] = useState('')
  const [advice, setAdvice] = useState('')
  const [recordSaved, setRecordSaved] = useState(false)

  const [drugs, setDrugs] = useState<DrugView[]>([])
  const [lines, setLines] = useState<RxLine[]>([])
  const [auditPreview, setAuditPreview] = useState<Audit | null>(null)
  const [rxResult, setRxResult] = useState<RxResult | null>(null)
  const [blocked, setBlocked] = useState<AuditHit[]>([])
  const [blockMessage, setBlockMessage] = useState('')

  const [catalog, setCatalog] = useState<Catalog | null>(null)
  const [codes, setCodes] = useState<string[]>([])
  const [order, setOrder] = useState<ExamOrderView | null>(null)
  const [steps, setSteps] = useState<SavedStep[]>([])
  const [routeError, setRouteError] = useState('')

  const [tab, setTab] = useState<'rx' | 'exam'>('rx')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  // 接诊恢复是否已完成；未完成前不能把界面当作空闲。
  const [consultLoaded, setConsultLoaded] = useState(false)
  const [consultError, setConsultError] = useState('')

  const onDuty = duty === 'ON_DUTY'

  // 切换患者时清空上一位的病历草稿、处方、审方结果、检查勾选与路线。
  function resetPatientDraft() {
    setChiefComplaint('')
    setPresentIllness('')
    setDiagnosis('')
    setAdvice('')
    setRecordSaved(false)
    recordDirtyRef.current = false
    setLines([])
    setAuditPreview(null)
    setRxResult(null)
    setBlocked([])
    setBlockMessage('')
    setCodes([])
    applyOrder(null)
    setSteps([])
    setRouteError('')
  }

  // 过敏标签：有标签红色高亮；缺失或全空白时醒目提示当面核实。
  function allergyTag(tags: string | null | undefined) {
    const text = (tags ?? '').trim()
    if (text) {
      return (
        <span
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            gap: 6,
            padding: '3px 10px',
            borderRadius: 6,
            background: '#fff1f2',
            color: '#b91c1c',
            fontSize: 13,
            fontWeight: 600,
          }}
        >
          <ShieldAlert size={14} /> 过敏：{text}
        </span>
      )
    }
    return (
      <span
        style={{
          display: 'inline-flex',
          alignItems: 'center',
          gap: 6,
          padding: '3px 10px',
          borderRadius: 6,
          background: '#fffbeb',
          color: '#985007',
          fontSize: 13,
          fontWeight: 500,
        }}
      >
        <ShieldAlert size={14} /> 未采集，请当面核实
      </span>
    )
  }

  function toQueueItem(c: CurrentConsultation): DoctorQueueItem {
    return {
      id: c.id,
      regNo: '',
      patientId: c.patientId,
      patientName: c.patientName,
      allergyTags: c.allergyTags,
      scheduleId: c.scheduleId,
      deptId: 0,
      doctorId: 0,
      queueNumber: c.queueNumber,
      regFee: 0,
      status: 'WAITING',
      checkedInAt: c.consultStart ?? '',
    }
  }

  async function refresh() {
    const [s, q] = await Promise.all([get<DoctorSummary>('/doctor/summary'), get<DoctorQueueItem[]>('/doctor/queue')])
    setSummary(s)
    setQueue(q)
  }

  // 重新查询当前接诊；失败时保持原接诊状态，绝不当作空闲。
  async function loadCurrent(): Promise<DoctorQueueItem | null> {
    const seq = ++loadSeqRef.current
    const c = await getCurrentConsultation()
    // 旧请求迟到：期间挂号已被其它操作切换，丢弃本次响应，不覆盖当前界面。
    if (loadSeqRef.current !== seq) return null
    if (!c) {
      // 已无接诊：彻底清空上一人的病历草稿、处方、审方结果、检查勾选、订单与路线。
      resetPatientDraft()
      applyCurrent(null)
      return null
    }
    const item = toQueueItem(c)
    if (currentRegIdRef.current !== item.id) {
      // 挂号 ID 改变：先清空上一人全部上下文，再恢复新挂号，避免残留药品/检查项串单。
      resetPatientDraft()
    }
    applyCurrent(item)
    if (recordDirtyRef.current) {
      // 同一挂号下已有未保存修改：保留本地病历草稿，队列/过敏标签照常刷新，不被服务端回填覆盖。
    } else if (c.record) {
      setChiefComplaint(c.record.chiefComplaint ?? '')
      setPresentIllness(c.record.presentIllness ?? '')
      setDiagnosis(c.record.diagnosis ?? '')
      setAdvice(c.record.advice ?? '')
      setRecordSaved(true)
    } else {
      // 新挂号尚未保存病历：病历草稿保持为空。
      setChiefComplaint('')
      setPresentIllness('')
      setDiagnosis('')
      setAdvice('')
      setRecordSaved(false)
    }
    return item
  }

  // 重新读取最新打卡状态；失败时保留原状态。
  async function reloadMe() {
    try {
      const me = await get<User>('/auth/me')
      setDuty(me.onDutyStatus ?? 'OFF_DUTY')
    } catch {
      // 保留当前打卡状态，稍后重试。
    }
  }

  async function reloadConsultation() {
    setBusy(true)
    setError('')
    try {
      await Promise.all([refresh(), loadCurrent()])
      setConsultError('')
    } catch (e) {
      setConsultError(e instanceof ApiError ? e.message : '接诊状态加载失败')
    } finally {
      setBusy(false)
    }
  }

  useEffect(() => {
    let cancelled = false
    Promise.all([refresh(), get<DrugView[]>('/pharmacy/drugs'), get<Catalog>('/scheduling/exam-items')])
      .then(([, drugList, cat]) => {
        if (cancelled) return
        setDrugs(drugList)
        setCatalog(cat)
      })
      .catch((e) => {
        if (!cancelled) setError(e instanceof ApiError ? e.message : '加载失败，请刷新重试')
      })
    // 读取最新打卡状态，避免页面默认离岗与后端在岗不一致。
    reloadMe()
    // 接诊恢复单独处理：失败不影响队列/药品展示，也不能当作空闲。
    loadCurrent()
      .catch((e) => {
        if (!cancelled) setConsultError(e instanceof ApiError ? e.message : '接诊状态加载失败')
      })
      .finally(() => {
        if (!cancelled) {
          setConsultLoaded(true)
          setBusy(false)
        }
      })
    return () => { cancelled = true }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  function fail(e: unknown) {
    setError(e instanceof ApiError ? e.message : '操作失败，请检查后端服务后重试')
  }

  async function changeDuty(next: DutyStatus) {
    setBusy(true)
    setError('')
    try {
      await post('/doctor/duty-status', { onDutyStatus: next })
      setDuty(next)
      await refresh()
    } catch (e) {
      fail(e)
    } finally {
      setBusy(false)
    }
  }

  async function call(item: DoctorQueueItem) {
    setBusy(true)
    setError('')
    try {
      await post(`/doctor/registrations/${item.id}/call`, {})
      resetPatientDraft()
      applyCurrent(item)
      await Promise.all([refresh(), loadCurrent(), reloadMe()])
    } catch (e) {
      if (e instanceof ApiError && e.code === 409) {
        // 已有进行中接诊：重查打卡状态、当前接诊与队列，禁止自动重放写请求。
        setError(e.message)
        await Promise.allSettled([refresh(), loadCurrent(), reloadMe()])
      } else {
        fail(e)
      }
    } finally {
      setBusy(false)
    }
  }

  async function saveRecord() {
    if (!current) return
    setBusy(true)
    setError('')
    try {
      await post('/doctor/records', {
        regId: current.id,
        chiefComplaint,
        presentIllness,
        diagnosis,
        advice,
      })
      setRecordSaved(true)
      recordDirtyRef.current = false
    } catch (e) {
      if (e instanceof ApiError && e.code === 409) {
        setError(e.message)
        await Promise.allSettled([refresh(), loadCurrent(), reloadMe()])
      } else {
        fail(e)
      }
    } finally {
      setBusy(false)
    }
  }

  function clearPrescriptionResult() {
    setAuditPreview(null)
    setRxResult(null)
    setBlocked([])
    setBlockMessage('')
  }

  function addLine() {
    const unused = drugs.find((d) => !lines.some((l) => l.drugId === d.id))
    if (!unused) return
    clearPrescriptionResult()
    setLines([...lines, { drugId: unused.id, qty: 1, dosageUsage: '每日3次 每次1粒 饭后' }])
  }

  function removeLine(index: number) {
    clearPrescriptionResult()
    setLines(lines.filter((_, j) => j !== index))
  }

  function updateLine(index: number, change: Partial<RxLine>) {
    clearPrescriptionResult()
    setLines(lines.map((l, i) => (i === index ? { ...l, ...change } : l)))
  }

  async function previewAudit() {
    if (!current) return
    const regId = currentRegIdRef.current
    setBusy(true)
    setError('')
    try {
      const report = await post<Audit>('/audit/prescription', {
        patientId: current.patientId,
        items: lines.map((l) => ({ drugId: l.drugId, qty: l.qty })),
      })
      if (currentRegIdRef.current !== regId) return
      setAuditPreview(report)
    } catch (e) {
      fail(e)
    } finally {
      setBusy(false)
    }
  }

  async function submitRx() {
    if (!current) return
    const regId = currentRegIdRef.current
    setBusy(true)
    setError('')
    setBlocked([])
    setBlockMessage('')
    try {
      const result = await post<RxResult>('/doctor/prescriptions', {
        regId: current.id,
        items: lines,
      })
      if (currentRegIdRef.current !== regId) return
      setRxResult(result)
      setAuditPreview(null)
    } catch (e) {
      if (e instanceof ApiError && e.code === 422) {
        if (currentRegIdRef.current !== regId) return
        setBlocked(e.auditHits)
        // 无命中明细时兜底展示后端阻断原因，不能留空。
        setBlockMessage(e.auditHits.length ? '' : e.message)
        setRxResult(null)
      } else if (e instanceof ApiError && e.code === 409) {
        setError(e.message)
        await Promise.allSettled([refresh(), loadCurrent(), reloadMe()])
      } else {
        fail(e)
      }
    } finally {
      setBusy(false)
    }
  }

  // 只重新查询已存路线，不重复开单；路线查询失败保留已生成的检查单。
  async function loadRoute(orderId: number) {
    setRouteError('')
    try {
      const route = await get<SavedStep[]>(`/scheduling/exam-orders/${orderId}`)
      if (orderRef.current !== orderId) return
      setSteps(route)
    } catch (e) {
      if (orderRef.current !== orderId) return
      setRouteError(e instanceof ApiError ? e.message : '路线加载失败，请重试')
    }
  }

  async function submitExam() {
    if (!current) return
    const regId = currentRegIdRef.current
    setBusy(true)
    setError('')
    try {
      const created = await post<ExamOrderView>('/doctor/exam-orders', {
        regId: current.id,
        examCodes: codes,
      })
      if (currentRegIdRef.current !== regId) return
      applyOrder(created)
      await loadRoute(created.id)
    } catch (e) {
      fail(e)
    } finally {
      setBusy(false)
    }
  }

  async function finish() {
    if (!current) return
    setBusy(true)
    setError('')
    try {
      await post(`/doctor/registrations/${current.id}/finish`, {})
      resetPatientDraft()
      applyCurrent(null)
      await Promise.all([refresh(), loadCurrent(), reloadMe()])
    } catch (e) {
      if (e instanceof ApiError && e.code === 409) {
        setError(e.message)
        await Promise.allSettled([refresh(), loadCurrent(), reloadMe()])
      } else {
        fail(e)
      }
    } finally {
      setBusy(false)
    }
  }

  const validLines =
    lines.length > 0 &&
    lines.every((l) => drugs.some((d) => d.id === l.drugId) && Number.isSafeInteger(l.qty) && l.qty > 0)

  return (
    <>
      <div className="pagehead">
        <div>
          <h1>
            <Stethoscope size={22} /> 医生工作站
          </h1>
          <p>
            {user.realName} · 接诊队列、电子病历、处方审方与检查申请
          </p>
        </div>
        <div className="switch" role="group" aria-label="接诊状态">
          {(Object.keys(dutyLabels) as DutyStatus[]).map((status) => (
            <button
              key={status}
              aria-pressed={duty === status}
              disabled={busy}
              onClick={() => changeDuty(status)}
            >
              {dutyLabels[status]}
            </button>
          ))}
        </div>
      </div>

      <div className="columns">
        <div className="min-w-0 space-y-5">
          <section className="panel">
            <div className="linehead">
              <h2>
                <UsersRound /> 今日汇总
              </h2>
            </div>
            <div className="rooms">
              <label>
                完诊
                <span>{summary?.completed ?? 0}</span>
              </label>
              <label>
                待诊
                <span>{summary?.waiting ?? 0}</span>
              </label>
              <label>
                余号
                <span>{summary?.remainQuota ?? 0}</span>
              </label>
            </div>
          </section>

          <section className="panel">
            <div className="linehead">
              <h2>
                <UserRound /> 待诊队列
              </h2>
              <button className="link" onClick={reloadConsultation}>
                <RefreshCw size={15} /> 刷新
              </button>
            </div>
            {consultError && (
              <div role="alert" className="mt-2">
                <div className="caution">{consultError}，接诊状态已加载失败，叫号已禁用，请重试</div>
                <button className="outline-btn mt-2" style={{ width: 'auto' }} disabled={busy} onClick={reloadConsultation}>
                  <RefreshCw size={15} /> 重新加载接诊状态
                </button>
              </div>
            )}
            {queue.length === 0 ? (
              <div className="empty">
                <UsersRound size={34} /> 暂无已缴费的待诊患者
              </div>
            ) : (
              <ol className="steps">
                {queue.map((item) => (
                  <li key={item.id}>
                    <span className="dot">{item.queueNumber}</span>
                    <div className="step-title">
                      <b>{item.patientName ?? '未知患者'}</b>
                      <span>
                        挂号费 {item.regFee} 元 · {item.regNo}
                      </span>
                    </div>
                    <div className="stats">{allergyTag(item.allergyTags)}</div>
                    <button
                      className="primary"
                      style={{ width: 'auto', height: 36, marginTop: 10 }}
                      disabled={!onDuty || busy || current !== null || !consultLoaded || !!consultError}
                      onClick={() => call(item)}
                    >
                      叫号接诊
                    </button>
                  </li>
                ))}
              </ol>
            )}
          </section>

          {current && (
            <section className="panel">
              <div className="linehead">
                <h2>
                  <ClipboardList /> 当前接诊 · {current.patientName ?? '未知患者'}
                </h2>
                <button className="link" onClick={finish} disabled={busy}>
                  完诊
                </button>
              </div>
              <div className="mt-3">{allergyTag(current.allergyTags)}</div>
              <fieldset disabled={busy}>
                <label className="block mt-3">
                  主诉
                  <input
                    className="control mt-2 w-full"
                    value={chiefComplaint}
                    onChange={(e) => { setChiefComplaint(e.target.value); recordDirtyRef.current = true }}
                    placeholder="患者主要就诊原因"
                  />
                </label>
                <label className="block mt-3">
                  现病史
                  <textarea
                    className="control mt-2 w-full"
                    rows={3}
                    value={presentIllness}
                    onChange={(e) => { setPresentIllness(e.target.value); recordDirtyRef.current = true }}
                  />
                </label>
                <label className="block mt-3">
                  临床诊断
                  <input
                    className="control mt-2 w-full"
                    value={diagnosis}
                    onChange={(e) => { setDiagnosis(e.target.value); recordDirtyRef.current = true }}
                    placeholder="初步诊断结论"
                  />
                </label>
                <label className="block mt-3">
                  医嘱建议
                  <input
                    className="control mt-2 w-full"
                    value={advice}
                    onChange={(e) => { setAdvice(e.target.value); recordDirtyRef.current = true }}
                  />
                </label>
                <button className="primary mt-4" onClick={saveRecord} disabled={!chiefComplaint || !diagnosis}>
                  保存病历
                </button>
                {recordSaved && (
                  <p className="hint mt-3">
                    <CheckCircle2 size={15} /> 病历已保存
                  </p>
                )}
              </fieldset>
            </section>
          )}
        </div>

        <div className="min-w-0 space-y-5">
          <div className="switch" role="group" aria-label="业务页签">
            <button aria-pressed={tab === 'rx'} onClick={() => setTab('rx')}>
              <Pill size={16} /> 处方
            </button>
            <button aria-pressed={tab === 'exam'} onClick={() => setTab('exam')}>
              <Route size={16} /> 检查申请
            </button>
          </div>

          {!current && <div className="empty">请先在左侧叫号接诊，再开具处方或检查单</div>}

          {current && tab === 'rx' && (
            <section className="panel">
              <h2>
                <Pill /> 电子处方
              </h2>
              <div className="linehead">
                <span className="hint">药品明细</span>
                <button className="link" onClick={addLine} disabled={!drugs.some((d) => !lines.some((l) => l.drugId === d.id))}>
                  <Plus size={16} /> 添加药品
                </button>
              </div>
              {lines.map((line, i) => {
                const drug = drugs.find((d) => d.id === line.drugId)
                return (
                  <div key={i} className="med">
                    <div className="flex gap-2 items-center">
                      <select
                        className="control flex-1 min-w-0"
                        value={line.drugId}
                        aria-label={'药品' + (i + 1)}
                        onChange={(e) => updateLine(i, { drugId: Number(e.target.value) })}
                      >
                        {drugs.map((d) => (
                          <option key={d.id} value={d.id}>
                            {d.name}
                          </option>
                        ))}
                      </select>
                      <input
                        type="number"
                        aria-label={'数量' + (i + 1)}
                        min="1"
                        className="control"
                        value={line.qty || ''}
                        onChange={(e) => updateLine(i, { qty: Number(e.target.value) })}
                      />
                      <button aria-label="删除药品" onClick={() => removeLine(i)}>
                        <Trash2 size={17} />
                      </button>
                    </div>
                    <input
                      className="control mt-2 w-full"
                      value={line.dosageUsage}
                      aria-label={'用法用量' + (i + 1)}
                      onChange={(e) => updateLine(i, { dosageUsage: e.target.value })}
                    />
                    {drug && (
                      <p className="hint mt-2">
                        {drug.category}　{drug.spec}　单价 {drug.price} 元　单次上限 {drug.maxSingleDose} {drug.unit}
                      </p>
                    )}
                  </div>
                )
              })}
              <div className="flex gap-2 mt-4">
                <button className="outline-btn" style={{ width: 'auto' }} onClick={previewAudit} disabled={!validLines || busy}>
                  <ShieldCheck size={17} /> 预检
                </button>
                <button className="primary" style={{ width: 'auto' }} onClick={submitRx} disabled={!validLines || busy || !!rxResult}>
                  提交处方
                </button>
              </div>

              {auditPreview && (
                <div className={'outcome mt-4 ' + auditPreview.status}>
                  <ShieldCheck size={20} />
                  {auditPreview.status === 'PASS' ? '预检通过' : auditPreview.status === 'WARN' ? '需要复核' : '阻断开方'} · 命中{' '}
                  {auditPreview.hits.length} 条规则 · 耗时 {auditPreview.elapsedMs} ms
                </div>
              )}

              {(blocked.length > 0 || blockMessage) && (
                <div
                  role="dialog"
                  aria-modal="true"
                  onClick={clearPrescriptionResult}
                  style={{
                    position: 'fixed',
                    inset: 0,
                    background: '#16324b55',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    zIndex: 50,
                    padding: 16,
                  }}
                >
                  <div
                    onClick={(e) => e.stopPropagation()}
                    style={{
                      background: '#fff',
                      borderRadius: 12,
                      maxWidth: 520,
                      width: '100%',
                      boxShadow: '0 20px 50px rgba(0,0,0,.22)',
                      overflow: 'hidden',
                    }}
                  >
                    <div
                      style={{
                        background: '#fef2f2',
                        borderLeft: '4px solid #ef4444',
                        padding: '16px 18px',
                        display: 'flex',
                        gap: 10,
                        alignItems: 'center',
                        color: '#b91c1c',
                        fontWeight: 600,
                        fontSize: 15,
                      }}
                    >
                      <ShieldAlert size={20} /> 处方被前置审方阻断，未生成账单
                    </div>
                    <div style={{ padding: '16px 18px', maxHeight: '52vh', overflowY: 'auto' }}>
                      {blocked.map((hit) => (
                        <article className="hit" key={hit.ruleCode}>
                          <b className={hit.severity}>{ruleNames[hit.ruleType] ?? hit.ruleType}</b>　{hit.drugs.join('、')}
                          <p>{hit.reason}</p>
                          <p className="muted">{hit.suggestion}</p>
                        </article>
                      ))}
                      {blockMessage && <p className="hit">{blockMessage}</p>}
                    </div>
                    <div
                      style={{
                        padding: '12px 18px',
                        borderTop: '1px solid #e2e8f0',
                        display: 'flex',
                        justifyContent: 'flex-end',
                      }}
                    >
                      <button className="primary" style={{ width: 'auto' }} onClick={clearPrescriptionResult}>
                        我知道了
                      </button>
                    </div>
                  </div>
                </div>
              )}

              {rxResult && (
                <div className={`outcome mt-4 ${rxResult.audit.status}`}>
                  <CheckCircle2 size={20} />
                  {rxResult.audit.status === 'WARN'
                    ? '处方已保存，含预警请复核，请勿重复提交'
                    : '处方已提交，待缴费'}
                  <span className="hint ml-auto">处方号 {rxResult.prescription.rxNo}</span>
                </div>
              )}
            </section>
          )}

          {current && tab === 'exam' && (
            <section className="panel">
              <h2>
                <Route /> 检查申请
              </h2>
              <p className="hint mt-2 mb-3">勾选本次检查项目，系统按 DAG 约束生成智能就诊路线</p>
              {catalog?.items.map((item) => {
                const active = codes.includes(item.examCode)
                return (
                  <div className="exam" key={item.examCode}>
                    <label>
                      <input
                        type="checkbox"
                        checked={active}
                        onChange={() =>
                          setCodes(active ? codes.filter((c) => c !== item.examCode) : [...codes, item.examCode])
                        }
                      />
                      {item.name}
                      {item.requiresFasting ? <small>空腹</small> : null}
                    </label>
                  </div>
                )
              })}
              <button className="primary mt-4" onClick={submitExam} disabled={!codes.length || busy || !!order}>
                提交检查申请
              </button>

              {order && (
                <>
                  <div className="comparison mt-5">
                    <div>
                      <p className="hint">传统顺序　{order.naiveMinutes} 分钟</p>
                      <p className="hint">智能调度　{order.optimizedMinutes} 分钟</p>
                    </div>
                    <div className="saved">
                      <span>{order.savedMinutes >= 0 ? '预计节省' : '满足约束需多用'}</span>
                      <div>
                        <strong>{Math.abs(order.savedMinutes)}</strong> 分钟
                      </div>
                    </div>
                  </div>
                  <p className="hint mt-2">检查单号 {order.orderNo} · 待缴费</p>
                  {routeError && (
                    <div role="alert" className="mt-3">
                      <div className="caution">{routeError}</div>
                      <button
                        className="outline-btn mt-2"
                        style={{ width: 'auto' }}
                        disabled={busy}
                        onClick={() => loadRoute(order.id)}
                      >
                        <RefreshCw size={15} /> 重新查询路线
                      </button>
                    </div>
                  )}
                  {!routeError && (
                    <ol className="steps mt-4">
                    {steps.map((s, i) => (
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
                            <MapPin /> {s.floorNo}F
                          </span>
                          <span>
                            <Footprints /> 步行 {s.walkMinutes} 分
                          </span>
                          <span>
                            <Clock3 /> 等待 {s.waitMinutes} 分
                          </span>
                          <span>
                            <Timer /> 检查 {s.serviceMinutes} 分
                          </span>
                        </div>
                        <details className="hint">
                          <summary>推荐原因</summary>
                          <p>{s.reason}</p>
                        </details>
                      </li>
                    ))}
                    </ol>
                  )}
                </>
              )}
            </section>
          )}

          {error && <div role="alert">{error}</div>}
        </div>
      </div>
    </>
  )
}
