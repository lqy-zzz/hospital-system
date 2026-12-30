import { useEffect, useState, useRef, type ReactNode } from 'react'
import {
  ChevronDown,
  ArrowRight,
  X,
  ShoppingCart,
  NotebookPen,
  HeartPulse,
  ClipboardCheck,
  Bot,
  FileText,
  ChevronUp,
  CheckCircle2,
  Ellipsis,
  ArrowUpRight,
} from 'lucide-react'
import {
  get,
  post,
  put,
  ApiError,
  getCurrentConsultation,
  type User,
  type DoctorQueueItem,
  type SavedStep,
  type CurrentConsultation,
} from '../../api'
import { sections, go } from '../../layouts/navigation'
import { type ProfileDetail, type HistoryData, ProfileFields, toForm, css } from '../patient'
import { Risk } from './index'
import { VitalForm, VitalStrip, type Vital } from './Vitals'
import { Note, Assistant, age } from './Assist'
import { Orders } from './Orders'
type Bill = {
  billNo: string
  bizType: 'REG' | 'RX' | 'EXAM'
  amount: number
  status: string
  createdAt: string
}
type DrugLine = {
  id: number
  prescriptionId: number
  drugName: string
  qty: number
  dosageUsage: string
}
type Snapshot = {
  profile: ProfileDetail
  history: HistoryData
  vitals: Vital[]
  bills: Bill[]
  drugs: DrugLine[]
  current?: CurrentConsultation
  otherConsultation: boolean
  waiting?: DoctorQueueItem
}
const tools = [
  ['医嘱篮', ShoppingCart],
  ['问诊病历', NotebookPen],
  ['生命体征录入', HeartPulse],
  ['前置审方预检', ClipboardCheck],
  ['AI 智能助手', Bot],
] as const
const states: Record<string, string> = {
  WAITING: '候诊',
  WAIT_EXAM: '待检查',
  RETURN_WAIT: '待复诊',
  RETURNED: '药师退回',
  REPLACED: '已重开',
  PENDING_REVIEW: '待药师审方',
  IN_CONSULT: '在诊中',
  COMPLETED: '已完诊',
  CANCELLED: '已取消',
  PAID: '已缴费',
  UNPAID: '待缴费',
  REFUNDED: '已退款',
  PENDING_PAY: '待缴费',
  DISPENSED: '已发药',
  SCHEDULED: '已排程',
  DONE: '已完成',
  AUDIT_BLOCKED: '已阻断',
}
const time = (value: string) => value?.replace('T', ' ').slice(0, 16)
const money = (value: number) => '¥' + value.toFixed(2)
function RouteList({ id }: { id: number }) {
  const [steps, set] = useState<SavedStep[]>([]),
    [error, fail] = useState('')
  useEffect(() => {
    let live = true
    get<SavedStep[]>('/scheduling/exam-orders/' + id)
      .then((data) => {
        if (live) set(data)
      })
      .catch((e) => {
        if (live) fail(e.message)
      })
    return () => {
      live = false
    }
  }, [id])
  return (
    <>
      {error && <p role="alert">{error}</p>}
      {steps.map((s) => (
        <div className="route-line" key={s.id}>
          <b>{s.stepOrder}</b>
          <span>
            {s.floorNo} 楼 · {s.examName}
            {s.status === 'CANCELLED' ? ' · 已取消' : ''}
            {s.reportText && (
              <span className="block whitespace-pre-wrap break-all">
                报告 · {time(s.finishedAt!)}　{s.reportText}
              </span>
            )}
          </span>
          <small>
            步行 {s.walkMinutes} 分　等待 {s.waitMinutes} 分　检查 {s.serviceMinutes} 分
          </small>
        </div>
      ))}
    </>
  )
}
function ProfileEditor({
  profile,
  close,
  refresh,
}: {
  profile: ProfileDetail
  close: () => void
  refresh: () => void
}) {
  const [form, set] = useState(toForm(profile)),
    [error, fail] = useState(''),
    [busy, lock] = useState(false)
  return (
    <dialog
      ref={(e) => {
        if (e && !e.open) e.showModal()
      }}
      className="overlay"
      onCancel={close}
    >
      <form
        onSubmit={async (e) => {
          e.preventDefault()
          lock(true)
          try {
            await put('/patients/' + profile.id, {
              ...form,
              birthDate: form.birthDate || undefined,
              idCardMasked: profile.idCardMasked,
            })
            refresh()
            close()
          } catch (e) {
            fail((e as Error).message)
            lock(false)
          }
        }}
      >
        <style>{css}</style>
        <h2>维护患者档案</h2>
        <ProfileFields form={form} onChange={set} />
        {error && <p role="alert">{error}</p>}
        <div className="actions">
          <button type="button" onClick={close}>
            取消
          </button>
          <button disabled={busy} className="solid">
            保存档案
          </button>
        </div>
      </form>
    </dialog>
  )
}
export default function Chart({
  user,
  id,
  section,
  choose,
}: {
  user: User
  id: number
  section: number
  choose: (i: number) => void
}) {
  const [snapshot, display] = useState<Snapshot>(),
    [error, fail] = useState(''),
    [expanded, toggle] = useState(false),
    [edit, editing] = useState(false),
    [more, options] = useState(false)
  const [active, activate] = useState<number>(),
    [mounted, mount] = useState<number[]>([]),
    [busy, lock] = useState(false)
  const seq = useRef(0),
    doctor = user.role === 'DOCTOR',
    staff = doctor || user.role === 'ADMIN'
  const path = '/patients/' + id
  async function refresh() {
    const n = ++seq.current
    fail('')
    try {
      const [profile, history, vitals, bills, drugs, c, q] = await Promise.all([
        get<ProfileDetail>(path),
        get<HistoryData>(path + '/history'),
        get<Vital[]>(path + '/vitals'),
        doctor ? [] : get<Bill[]>(path + '/bills'),
        get<DrugLine[]>(path + '/medications'),
        doctor ? getCurrentConsultation() : null,
        doctor ? get<DoctorQueueItem[]>('/doctor/queue') : [],
      ])
      if (n !== seq.current) return
      display({
        profile,
        history,
        vitals,
        bills,
        drugs,
        current: c?.patientId === id ? c : undefined,
        otherConsultation: !!c && c.patientId !== id,
        waiting: q.find((r) => r.patientId === id),
      })
    } catch (e) {
      if (n === seq.current) {
        if (e instanceof ApiError && [403, 404].includes(e.code)) display(undefined)
        fail((e as Error).message)
      }
    }
  }
  useEffect(() => {
    void refresh()
    return () => {
      seq.current++
    }
  }, [id])
  function open(i: number) {
    mount((prev) => (prev.includes(i) ? prev : [...prev, i]))
    activate(i)
  }
  async function transition(regId: number, action: 'call' | 'finish') {
    if (action === 'finish') {
      const open = snapshot?.history.exams.some(
        (e) => e.regId === regId && ['PENDING_PAY', 'SCHEDULED'].includes(e.status),
      )
      if (
        !window.confirm(
          (open ? '确认转入检查？报告齐全后，患者会自动回到您的复诊队列。' : '确认结束本次接诊？') +
            '未保存的草稿将被清除。',
        )
      )
        return
    }
    lock(true)
    const n = ++seq.current
    try {
      await post('/doctor/registrations/' + regId + '/' + action, {})
      if (seq.current !== n) return
      if (action === 'finish') go('/queue')
      else {
        mount([])
        activate(undefined)
        await refresh()
      }
    } catch (e) {
      if (n === seq.current) {
        await refresh()
        fail((e as Error).message)
      }
    } finally {
      lock(false)
    }
  }
  const problem = error && (
    <p role="alert">
      {error} <button onClick={refresh}>重新加载</button>
    </p>
  )
  if (!snapshot || snapshot.profile.id !== id)
    return problem || <p className="content">正在加载患者档案…</p>
  const { profile: p, history: h, vitals, bills, drugs, current, waiting } = snapshot
  const v = vitals[0],
    ctx = { profile: p, v, current, waiting, refresh },
    years = age(p.birthDate)
  const visit = current
    ? '在诊中'
    : waiting
      ? '候诊'
      : (states[
          h.registrations.find((r) => r.status === 'IN_CONSULT')?.status ??
            h.registrations[0]?.status
        ] ?? '已建档')
  const available = doctor ? [0, 1, 2, 3, 4] : staff ? [2, 3, 4] : []
  const notes = [...h.records].sort((a, b) => b.id - a.id)
  const rx = [...h.prescriptions]
    .reverse()
    .filter((r) => !['CANCELLED', 'AUDIT_BLOCKED'].includes(r.status))
  const exams = [...h.exams]
    .reverse()
    .filter((r) => r.status !== 'CANCELLED' && (!doctor || r.doctorId === user.id))
  function card(i: number, title: string, body: ReactNode[], action?: number) {
    if (section && section !== i) return null
    const [label, Icon] = sections[i]
    return (
      <section className={'panel chart-card slot' + i}>
        <div className="linehead">
          <h2>
            <Icon size={17} />
            {title}
          </h2>
          {action !== undefined && available.includes(action) ? (
            <button className="textlink" onClick={() => open(action)}>
              {tools[action][0]}
              <ArrowUpRight size={14} />
            </button>
          ) : (
            !section && (
              <button title={label} onClick={() => choose(i)}>
                <ArrowUpRight size={16} />
              </button>
            )
          )}
        </div>
        {!body.length ? (
          <div className="vacant">
            <FileText size={23} />
            暂无{title}
          </div>
        ) : section ? (
          body
        ) : (
          body.slice(0, i === 7 ? 4 : 1)
        )}
        {!section && body.length > 1 && (
          <button className="textlink" onClick={() => choose(i)}>
            查看全部（{body.length}）
          </button>
        )}
      </section>
    )
  }
  return (
    <div
      className={'chart ' + (staff ? 'with-tools ' : '') + (active !== undefined ? 'docked' : '')}
    >
      <div className="banner">
        <div className="identity">
          <div className="initial">{p.name[0]}</div>
          <div>
            <div className="actions">
              <strong>{p.name}</strong>
              {{ MALE: '男', FEMALE: '女', OTHER: '其他' }[p.gender]}
              <span className="badge blue">{visit}</span>
              <Risk tags={p.allergyTags} />
            </div>
            <div className="actions">
              {years !== undefined ? years + ' 岁' : '年龄未登记'}　{p.birthDate}
              <span className="badge">就诊卡号　{p.patientNo}</span>
            </div>
          </div>
          <div className="banner-actions">
            <button className="textlink" onClick={() => options(!more)}>
              更多操作 <Ellipsis size={16} />
            </button>
            {more && (
              <div className="more-menu">
                <button
                  onClick={() => {
                    editing(true)
                    options(false)
                  }}
                >
                  维护档案
                </button>
                <button
                  onClick={() => {
                    void refresh()
                    options(false)
                  }}
                >
                  刷新档案
                </button>
                {!doctor && <button onClick={() => go('/billing')}>收费结算</button>}
              </div>
            )}
            <button className="textlink" onClick={() => toggle(!expanded)}>
              {expanded ? (
                <>
                  收起详情
                  <ChevronUp size={14} />
                </>
              ) : (
                <>
                  展开详情
                  <ChevronDown size={14} />
                </>
              )}
            </button>
          </div>
        </div>
        {expanded && (
          <p className="rowline">
            脱敏证件号　{p.idCardMasked || '—'}　电话　{p.phone || '—'}　应急备注　
            {p.emergencyNote || '—'}
          </p>
        )}
        <div className="summary-strip">
          <VitalStrip v={v} />
          {staff && (
            <button className="textlink" onClick={() => open(2)}>
              录入体征 <ArrowRight size={14} />
            </button>
          )}
        </div>
      </div>
      <div className="chart-content">
        {problem}
        <div className="linehead">
          <h1>{sections[section][0]}</h1>
          {current ? (
            <div className="actions">
              <span>
                第 {current.queueNumber} 号　{current.consultStart?.slice(11, 16)} 开始接诊
              </span>
              <button
                className="outline-btn"
                disabled={busy}
                onClick={() => transition(current.id, 'finish')}
              >
                <CheckCircle2 size={16} />
                {exams.some((e) => e.regId === current.id && e.status !== 'DONE')
                  ? '转入检查'
                  : '完成接诊'}
              </button>
            </div>
          ) : waiting ? (
            <button
              className="solid"
              disabled={busy || snapshot.otherConsultation || user.onDutyStatus !== 'ON_DUTY'}
              title={
                snapshot.otherConsultation
                  ? '请先结束当前接诊'
                  : user.onDutyStatus !== 'ON_DUTY'
                    ? '请先上班打卡'
                    : '叫号接诊'
              }
              onClick={() => transition(waiting.id, 'call')}
            >
              叫号接诊 · {waiting.queueNumber} 号
            </button>
          ) : null}
        </div>
        <div className={'chart-grid ' + (section ? 'single' : '')}>
          {card(
            1,
            '生命体征',
            vitals.map((v) => (
              <div key={v.id}>
                <VitalStrip v={v} full />
                <small>采集于 {time(v.recordedAt)}</small>
              </div>
            )),
            2,
          )}
          {card(2, '过敏与风险', [
            <div key="risk" className="risk-body">
              <Risk tags={p.allergyTags} />
              <p>{p.emergencyNote || '暂无应急备注'}</p>
              <small>血型　{p.bloodType || '未登记'}</small>
              <button className="textlink" onClick={() => editing(true)}>
                维护档案
              </button>
            </div>,
          ])}
          {card(
            3,
            section ? '电子病历' : current ? '当前接诊病历' : '最近病历',
            notes
              .filter((n) => section || !current || n.regId === current.id)
              .map((n) => (
                <div key={n.id} className="rowline">
                  <small>{time(n.createdAt)}</small>
                  <p>主诉　{n.chiefComplaint}</p>
                  <p>现病史　{n.presentIllness || '—'}</p>
                  <p>诊断　{n.diagnosis}</p>
                  <p>医嘱　{n.advice || '—'}</p>
                </div>
              )),
            current ? 1 : undefined,
          )}
          {card(
            4,
            '生效处方',
            rx.map((r) => (
              <div className="rowline" key={r.id}>
                <span className="badge blue">{states[r.status]}</span> {money(r.totalAmount)}{' '}
                <small>· 开方于 {time(r.createdAt)}</small>
                {drugs
                  .filter((d) => d.prescriptionId === r.id)
                  .map((d) => (
                    <p key={d.id}>
                      {d.drugName} × {d.qty}　{d.dosageUsage}
                    </p>
                  ))}
              </div>
            )),
            current ? 0 : undefined,
          )}
          {card(
            5,
            '检查与导诊路线',
            exams.map((e) => (
              <div key={e.id} className="rowline">
                <span className="badge blue">{states[e.status]}</span> 开单时预计 · 传统{' '}
                {e.naiveMinutes} 分钟 · 推荐 {e.optimizedMinutes} 分钟 · 节省 {e.savedMinutes} 分钟
                {user.role === 'PATIENT' && e.status !== 'DONE' ? (
                  <button className="textlink" onClick={() => go('/scheduling')}>
                    查看我的实时路线
                  </button>
                ) : (
                  <RouteList id={e.id} />
                )}
              </div>
            )),
          )}
          {section === 6 &&
            doctor &&
            card(
              6,
              '收费账单',
              h.registrations.map((r) => (
                <div className="rowline" key={r.id}>
                  <b>
                    {time(r.createdAt)} · 第 {r.queueNumber} 号
                  </b>
                  <p>
                    挂号费 {money(r.regFee)}　{states[r.status]}
                  </p>
                  {rx
                    .filter((a) => a.regId === r.id)
                    .map((a) => (
                      <p key={a.id}>
                        处方费 {money(a.totalAmount)}　{states[a.status]}
                      </p>
                    ))}
                  {exams
                    .filter((a) => a.regId === r.id)
                    .map((a) => (
                      <p key={a.id}>
                        检查费 {money(a.totalAmount)}　{states[a.status]}
                      </p>
                    ))}
                  <small>仅列医嘱与挂号金额，实收与退款请向收费窗口核对。</small>
                </div>
              )),
            )}
          {section === 6 &&
            !doctor &&
            card(
              6,
              '收费账单',
              bills.map((b) => (
                <div className="actions rowline" key={b.billNo}>
                  {time(b.createdAt)}　{{ REG: '挂号费', RX: '处方费', EXAM: '检查费' }[b.bizType]}
                  <b>{money(b.amount)}</b>
                  {states[b.status]}{' '}
                  {b.status === 'UNPAID' && (
                    <button className="textlink" onClick={() => go('/billing')}>
                      去缴费
                    </button>
                  )}
                </div>
              )),
            )}
          {card(
            7,
            '就诊时间轴',
            h.registrations.map((r) => (
              <div className="event" key={r.id}>
                <small>{time(r.createdAt)}</small>
                <p>
                  第 {r.queueNumber} 号　{states[r.status]}　挂号费 {money(r.regFee)}
                </p>
                {h.records
                  .filter((n) => n.regId === r.id)
                  .map((n) => (
                    <p key={n.id}>诊断　{n.diagnosis}</p>
                  ))}
                {h.prescriptions
                  .filter((a) => a.regId === r.id)
                  .map((a) => (
                    <p key={a.id}>处方　{states[a.status]}</p>
                  ))}
                {h.exams
                  .filter((a) => a.regId === r.id)
                  .map((a) => (
                    <p key={a.id}>检查　{states[a.status]}</p>
                  ))}
              </div>
            )),
          )}
        </div>
      </div>
      {edit && <ProfileEditor profile={p} close={() => editing(false)} refresh={refresh} />}
      {staff && (
        <>
          <div className="toolrail">
            {available.map((i) => {
              const [name, Icon] = tools[i]
              return (
                <button
                  title={name}
                  aria-pressed={active === i}
                  className={mounted.includes(i) ? 'live' : ''}
                  key={name}
                  onClick={() => (active === i ? activate(undefined) : open(i))}
                >
                  <Icon size={21} />
                </button>
              )
            })}
          </div>
          {mounted.map((i) => (
            <div key={i + '-' + (current?.id ?? 0)} hidden={i !== active} className="drawer">
              <div className="drawer-head">
                <b>{tools[i][0]}</b>
                <button title="最小化" onClick={() => activate(undefined)}>
                  <ArrowRight size={18} />
                </button>
                <button
                  title="关闭并清空草稿"
                  onClick={() => {
                    mount(mounted.filter((k) => k !== i))
                    activate(undefined)
                  }}
                >
                  <X size={18} />
                </button>
              </div>
              <div className="drawer-content">
                <div className="drawer-target">
                  {p.name}　{p.patientNo}
                  <div className="mobile-risk">
                    <Risk tags={p.allergyTags} />
                    <VitalStrip v={v} />
                  </div>
                </div>
                {i === 0 ? (
                  <Orders
                    key={p.allergyTags}
                    {...ctx}
                    waitingForReports={exams.some(
                      (e) => e.regId === current?.id && e.status !== 'DONE',
                    )}
                  />
                ) : i === 1 ? (
                  <Note {...ctx} />
                ) : i === 2 ? (
                  <VitalForm id={id} regId={current?.id} refresh={refresh} />
                ) : i === 3 ? (
                  <Orders key={p.allergyTags} {...ctx} preview />
                ) : (
                  <Assistant key={p.allergyTags + '-' + v?.id} {...ctx} />
                )}
              </div>
            </div>
          ))}
        </>
      )}
    </div>
  )
}
