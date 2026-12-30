import { chart } from '../../layouts/navigation'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import {
  AlertTriangle,
  Archive,
  ClipboardList,
  ContactRound,
  FileText,
  HeartPulse,
  Info,
  Pill,
  Plus,
  RefreshCw,
  Search,
  ShieldAlert,
  Stethoscope,
  UserPlus,
} from 'lucide-react'
import { ApiError, get, post, put, type PatientUpdate, type User } from '../../api'

type Gender = 'MALE' | 'FEMALE' | 'OTHER'
type PatientSummary = {
  canDetail?: boolean
  id: number
  patientNo: string
  name: string
  gender: Gender
  birthDate: string | null
  phone: string | null
  idCardMasked: string | null
  allergyTags: string
}
export type ProfileDetail = PatientSummary & {
  userId: number | null
  bloodType: string | null
  emergencyNote: string | null
  createdAt: string
  updatedAt: string
}
type RegistrationRow = {
  id: number
  regNo: string
  patientId: number
  status: string
  queueNumber: number
  regFee: number
  createdAt: string
}
type MedicalRecordRow = {
  id: number
  regId: number
  chiefComplaint: string
  presentIllness: string | null
  diagnosis: string
  advice: string | null
  createdAt: string
}
type PrescriptionRow = {
  id: number
  rxNo: string
  regId: number
  status: string
  auditStatus: string
  totalAmount: number
  dispensedAt: string | null
  createdAt: string
}
type ExamOrderRow = {
  doctorId: number
  id: number
  orderNo: string
  regId: number
  status: string
  totalAmount: number
  naiveMinutes: number | null
  optimizedMinutes: number | null
  savedMinutes: number | null
  createdAt: string
}
export type HistoryData = {
  registrations: RegistrationRow[]
  records: MedicalRecordRow[]
  prescriptions: PrescriptionRow[]
  exams: ExamOrderRow[]
}
type VisitGroup = {
  regId: number
  reg: RegistrationRow | null
  records: MedicalRecordRow[]
  prescriptions: PrescriptionRow[]
  exams: ExamOrderRow[]
}
type FormFields = {
  name: string
  gender: Gender
  birthDate: string
  phone: string
  allergyTags: string
  bloodType: string
  emergencyNote: string
  idCardMasked: string
}

export const css = `
.pf-grid { display: grid; grid-template-columns: minmax(330px, 40%) minmax(0, 1fr); gap: 20px; align-items: start; }
.pf-stack { display: grid; gap: 18px; }
.pf-card { background: #fff; border: 1px solid #e2e8f0; border-radius: 2px; padding: 20px 22px; min-width: 0; }
.pf-card h2 { font-size: 16px; font-weight: 650; display: flex; align-items: center; gap: 8px; margin-bottom: 14px; }
.pf-card h2 svg { color: #0f62fe; }
.pf-row { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px 14px; }
.pf-kv { font-size: 13px; min-width: 0; }
.pf-kv small { display: block; color: #63778e; margin-bottom: 3px; }
.pf-kv b { font-weight: 600; word-break: break-all; }
.pf-label { display: block; font-size: 13px; font-weight: 600; margin: 12px 0 5px; }
.pf-input { width: 100%; border: 1px solid #d7e1ea; border-radius: 2px; height: 38px; padding: 0 10px; font-size: 14px; background: #fff; }
.pf-input:focus { outline: 0; border-color: #0f62fe; box-shadow: 0 0 0 3px #e1f4ff; }
.pf-search { display: flex; gap: 8px; }
.pf-search input { flex: 1; min-width: 0; }
.pf-btn { border: 1px solid #d9e4ee; background: #fff; color: #456079; border-radius: 2px; padding: 7px 12px; font-size: 13px; font-weight: 600; }
.pf-btn:hover:not(:disabled) { background: #f0f9ff; border-color: #7dd3fc; color: #0369a1; }
.pf-btn-main { background: #0f62fe; border-color: #0f62fe; color: #fff; }
.pf-btn-main:hover:not(:disabled) { background: #036da9; color: #fff; }
.pf-list { display: grid; gap: 8px; margin-top: 14px; max-height: 360px; overflow: auto; }
.pf-item { border: 1px solid #e2e8f0; border-radius: 2px; padding: 10px 12px; display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.pf-item[aria-selected='true'] { border-color: #38a8e4; background: #f0f9ff; }
.pf-item-main { flex: 1; min-width: 160px; }
.pf-item-main b { font-size: 14px; }
.pf-item-meta { font-size: 12px; color: #63778e; margin-top: 2px; word-break: break-all; }
.pf-badge { display: inline-flex; align-items: center; gap: 5px; font-size: 12px; font-weight: 600; border-radius: 2px; padding: 3px 8px; white-space: nowrap; }
.pf-danger { background: #fff1f2; color: #b91c1c; border: 1px solid #fecdd3; }
.pf-warn { background: #fffbeb; color: #985007; border: 1px solid #fde68a; }
.pf-success { background: #ecfdf5; color: #047857; border: 1px solid #a7f3d0; }
.pf-info { background: #f0f9ff; color: #0369a1; border: 1px solid #bae6fd; }
.pf-muted { background: #f1f5f9; color: #475569; border: 1px solid #e2e8f0; }
.pf-allergy { background: #fff1f2; border: 1px solid #fca5a5; border-left: 4px solid #ef4444; color: #b91c1c; border-radius: 2px; padding: 11px 13px; font-size: 13px; display: flex; align-items: center; gap: 8px; margin-bottom: 14px; font-weight: 600; }
.pf-uncollected { background: #fffbeb; border: 1px solid #fde68a; border-left: 4px solid #f59e0b; color: #985007; border-radius: 2px; padding: 11px 13px; font-size: 13px; display: flex; align-items: center; gap: 8px; margin-bottom: 14px; }
.pf-notice { background: #ecfdf5; border: 1px solid #a7f3d0; color: #047857; border-radius: 2px; padding: 10px 13px; font-size: 13px; margin: 12px 0; }
.pf-alert { background: #fff1f2; border: 1px solid #fecdd3; color: #b91c1c; border-radius: 2px; padding: 10px 13px; font-size: 13px; margin: 12px 0; }
.pf-actions { display: flex; gap: 8px; flex-wrap: wrap; margin-top: 14px; }
.pf-timeline { display: grid; gap: 14px; }
.pf-visit { border: 1px solid #e2e8f0; border-radius: 2px; padding: 14px 16px; }
.pf-visit-head { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; font-size: 14px; }
.pf-visit-head b { font-weight: 650; }
.pf-visit-meta { font-size: 12px; color: #63778e; margin-top: 4px; }
.pf-section { margin-top: 12px; border-top: 1px dashed #e2e8f0; padding-top: 10px; font-size: 13px; }
.pf-section-title { display: flex; align-items: center; gap: 6px; font-weight: 650; margin-bottom: 6px; }
.pf-section-title svg { width: 15px; height: 15px; color: #0f62fe; }
.pf-line { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding: 4px 0; line-height: 1.5; }
.pf-quote { color: #475569; font-size: 12px; margin: 3px 0 0 21px; }
.pf-empty { color: #63778e; text-align: center; padding: 26px 10px; font-size: 13px; }
@media (max-width: 900px) { .pf-grid { grid-template-columns: minmax(0, 1fr); } }
@media (max-width: 520px) { .pf-row { grid-template-columns: minmax(0, 1fr); } }
`

function blankForm(): FormFields {
  return {
    name: '',
    gender: 'OTHER',
    birthDate: '',
    phone: '',
    allergyTags: '',
    bloodType: '',
    emergencyNote: '',
    idCardMasked: '',
  }
}

const genderLabel: Record<Gender, string> = { MALE: '男', FEMALE: '女', OTHER: '其他' }
const regStatus: Record<string, { label: string; tone: string }> = {
  WAIT_EXAM: { label: '待检查', tone: 'pf-info' },
  RETURN_WAIT: { label: '待复诊', tone: 'pf-info' },
  WAITING: { label: '待叫号', tone: 'pf-warn' },
  IN_CONSULT: { label: '接诊中', tone: 'pf-info' },
  COMPLETED: { label: '已诊毕', tone: 'pf-success' },
  CANCELLED: { label: '已退号', tone: 'pf-muted' },
}
const rxStatus: Record<string, { label: string; tone: string }> = {
  PENDING_REVIEW: { label: '待药师审方', tone: 'pf-info' },
  RETURNED: { label: '药师退回', tone: 'pf-warn' },
  REPLACED: { label: '已重开', tone: 'pf-muted' },
  AUDIT_BLOCKED: { label: '审方阻断 · 不可支付/发药', tone: 'pf-danger' },
  PENDING_PAY: { label: '待缴费', tone: 'pf-warn' },
  PAID: { label: '已缴费 · 待发药', tone: 'pf-info' },
  DISPENSED: { label: '已发药', tone: 'pf-success' },
  CANCELLED: { label: '已取消', tone: 'pf-muted' },
}
const examStatus: Record<string, { label: string; tone: string }> = {
  PENDING_PAY: { label: '待缴费', tone: 'pf-warn' },
  SCHEDULED: { label: '已排程', tone: 'pf-info' },
  DONE: { label: '已完成', tone: 'pf-success' },
  CANCELLED: { label: '已取消', tone: 'pf-muted' },
}
const auditStatus: Record<string, { label: string; tone: string }> = {
  BLOCK: { label: '红牌拦截', tone: 'pf-danger' },
  WARN: { label: '预警放行', tone: 'pf-warn' },
  PASS: { label: '审方通过', tone: 'pf-success' },
}

function describe(e: unknown) {
  if (e instanceof ApiError) {
    if (e.code === 403) return '无权限：当前角色不可执行此操作，已保留登录状态'
    if (e.code === 409) return `${e.message}（数据已变化，请刷新后核对最新状态）`
    return e.message
  }
  return e instanceof Error ? e.message : '请求失败，请稍后重试'
}

function formatTime(value: string | null | undefined) {
  if (!value) return '—'
  return value.replace('T', ' ').slice(0, 16)
}

function money(value: number | null | undefined) {
  return value == null ? '—' : `¥${value.toFixed(2)}`
}

function Badge({ label, tone }: { label: string; tone: string }) {
  return <span className={`pf-badge ${tone}`}>{label}</span>
}

function AllergyBadge({ tags }: { tags: string | null | undefined }) {
  const has = !!tags && tags.trim().length > 0
  return has ? (
    <span className="pf-badge pf-danger">
      <AlertTriangle size={13} /> 过敏：{tags}
    </span>
  ) : (
    <span className="pf-badge pf-warn">
      <Info size={13} /> 未采集
    </span>
  )
}

function groupHistory(data: HistoryData): VisitGroup[] {
  const groups = new Map<number, VisitGroup>()
  const ensure = (regId: number): VisitGroup => {
    let g = groups.get(regId)
    if (!g) {
      g = { regId, reg: null, records: [], prescriptions: [], exams: [] }
      groups.set(regId, g)
    }
    return g
  }
  for (const r of data.registrations) ensure(r.id).reg = r
  for (const r of data.records) ensure(r.regId).records.push(r)
  for (const r of data.prescriptions) ensure(r.regId).prescriptions.push(r)
  for (const r of data.exams) ensure(r.regId).exams.push(r)
  return [...groups.values()].sort((a, b) => b.regId - a.regId)
}

function fetchDetail(id: number) {
  return get<ProfileDetail>(`/patients/${id}`)
}

function fetchHistory(id: number) {
  return get<HistoryData>(`/patients/${id}/history`)
}

function fetchList(keyword: string) {
  const suffix = keyword.trim() ? `?keyword=${encodeURIComponent(keyword.trim())}` : ''
  return get<PatientSummary[]>(`/patients${suffix}`)
}

function publishProfile(userId: number | null, patientId: number | null, reason: string) {
  if (patientId == null) sessionStorage.removeItem('his.patientId')
  else sessionStorage.setItem('his.patientId', String(patientId))
  window.dispatchEvent(
    new CustomEvent('his:profile-change', { detail: { userId, patientId, reason } }),
  )
}

export default function Page({ user, creating = false }: { user: User; creating?: boolean }) {
  const [me, setMe] = useState<User>(user)
  const [profile, setProfile] = useState<ProfileDetail | null>(null)
  const [history, setHistory] = useState<HistoryData | null>(null)
  const [list, setList] = useState<PatientSummary[]>([])
  const [selectedId, setSelectedId] = useState<number | null>(null)
  const [keyword, setKeyword] = useState('')
  const [editForm, setEditForm] = useState<FormFields | null>(null)
  const [createForm, setCreateForm] = useState<FormFields>(blankForm)
  const [showCreate, setShowCreate] = useState(false)
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')
  const [reloadKey, setReloadKey] = useState(0)

  const isPatient = me.role === 'PATIENT'
  const canStaff = me.role === 'ADMIN' || me.role === 'DOCTOR' || me.role === 'CASHIER'
  const canDetail = me.role === 'ADMIN' || me.role === 'DOCTOR' || isPatient
  const canEdit = canDetail
  const visits = useMemo(() => (history ? groupHistory(history) : []), [history])

  // 保存或取消后仍在 /patients/new。再次点击顶栏时路径不变，页面不会重新挂载。
  useEffect(() => {
    if (!creating || showCreate) return
    function reopen() {
      if (location.pathname !== '/patients/new') return
      setCreateForm(blankForm())
      setShowCreate(true)
      setError('')
      setNotice('')
    }
    window.addEventListener('popstate', reopen)
    return () => window.removeEventListener('popstate', reopen)
  }, [creating, showCreate])

  // 换账号、刷新或从登录页返回时清空上一账号的全部缓存数据，并重新核验绑定。
  useEffect(() => {
    let cancelled = false
    setMe(user)
    setProfile(null)
    setHistory(null)
    setList([])
    setSelectedId(null)
    setKeyword('')
    setEditForm(null)
    setCreateForm(blankForm())
    setShowCreate(creating)
    setNotice('')
    setError('')
    publishProfile(user.id, user.role === 'PATIENT' ? user.patientId : null, 'refresh')

    get<User>('/auth/me')
      .then(async (fresh) => {
        if (cancelled) return
        setMe(fresh)
        const bound = fresh.role === 'PATIENT' ? fresh.patientId : null
        publishProfile(fresh.id, bound, 'refresh')
        if (fresh.role === 'PATIENT') {
          if (bound == null) {
            setError('当前账号尚未绑定患者档案，请联系分诊台/收费窗口核对；已通知挂号页暂停办理。')
            return
          }
          const [p, h] = await Promise.all([fetchDetail(bound), fetchHistory(bound)])
          if (cancelled) return
          setProfile(p)
          setSelectedId(p.id)
          setEditForm(toForm(p))
          setHistory(h)
          return
        }
        if (fresh.role === 'ADMIN' || fresh.role === 'DOCTOR') {
          const rows = await fetchList('')
          if (!cancelled) setList(rows)
        }
      })
      .catch((e) => {
        if (!cancelled) setError(describe(e))
      })

    const onExpired = () => publishProfile(null, null, 'expired')
    window.addEventListener('his:expired', onExpired)
    return () => {
      cancelled = true
      window.removeEventListener('his:expired', onExpired)
    }
  }, [creating, user.id, user.role, user.patientId, reloadKey])

  async function doSearch(e?: FormEvent) {
    e?.preventDefault()
    setBusy(true)
    setError('')
    setNotice('')
    try {
      setList(me.role === 'CASHIER' && !keyword.trim() ? [] : await fetchList(keyword))
    } catch (err) {
      setError(describe(err))
    } finally {
      setBusy(false)
    }
  }

  async function selectPatient(id: number) {
    setBusy(true)
    setError('')
    setNotice('')
    setSelectedId(id)
    setProfile(null)
    setHistory(null)
    setEditForm(null)
    try {
      const [p, h] = await Promise.all([fetchDetail(id), fetchHistory(id)])
      setProfile(p)
      setHistory(h)
      setEditForm(toForm(p))
    } catch (err) {
      setError(describe(err))
    } finally {
      setBusy(false)
    }
  }

  async function saveEdit(e: FormEvent) {
    e.preventDefault()
    if (!editForm || selectedId == null) return
    setBusy(true)
    setError('')
    setNotice('')
    const payload: PatientUpdate & { idCardMasked?: string } = {
      name: editForm.name.trim(),
      gender: editForm.gender,
      birthDate: editForm.birthDate || undefined,
      phone: editForm.phone.trim() || undefined,
      allergyTags: editForm.allergyTags.trim(),
      bloodType: editForm.bloodType.trim() || undefined,
      emergencyNote: editForm.emergencyNote.trim() || undefined,
      idCardMasked: profile?.idCardMasked ?? undefined,
    }
    try {
      const saved = await put<ProfileDetail>(`/patients/${selectedId}`, payload)
      setProfile(saved)
      setEditForm(toForm(saved))
      setHistory(await fetchHistory(selectedId))
      setNotice('档案已保存。若过敏标签有变更，请通知医生重新查询队列并重新审方。')
      window.dispatchEvent(
        new CustomEvent('his:profile-updated', {
          detail: { patientId: selectedId, allergyTags: saved.allergyTags },
        }),
      )
      if (canStaff) await doSearch()
    } catch (err) {
      setError(describe(err))
    } finally {
      setBusy(false)
    }
  }

  async function createPatient(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError('')
    setNotice('')
    const payload = {
      name: createForm.name.trim(),
      gender: createForm.gender,
      birthDate: createForm.birthDate || undefined,
      phone: createForm.phone.trim() || undefined,
      allergyTags: createForm.allergyTags.trim(),
      bloodType: createForm.bloodType.trim() || undefined,
      emergencyNote: createForm.emergencyNote.trim() || undefined,
      idCardMasked: createForm.idCardMasked.trim() || undefined,
    }
    try {
      const created = await post<ProfileDetail>('/patients', payload)
      setCreateForm(blankForm())
      setShowCreate(false)
      await doSearch()
      setNotice(`建档成功：${created.name}（${created.patientNo}），证件号已自动脱敏。`)
    } catch (err) {
      setError(describe(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <style>{css}</style>
      <div className="pagehead">
        <div>
          <h1>{isPatient ? '我的档案' : '患者名录'}</h1>
          {isPatient && me.patientId && (
            <button className="textlink" onClick={() => chart(me.patientId!)}>
              查看本人全景
            </button>
          )}
          <p>
            {isPatient
              ? '维护本人基本信息与过敏标签，查看历次就诊归档'
              : '按姓名、就诊卡号或手机号检索，核对身份后办理建档'}
          </p>
        </div>
        <button className="outline-btn" onClick={() => setReloadKey((k) => k + 1)}>
          <RefreshCw size={15} /> 重新核对绑定
        </button>
      </div>

      {notice && (
        <div className="pf-notice" role="status">
          {notice}
        </div>
      )}
      {error && (
        <div className="pf-alert" role="alert">
          {error}
        </div>
      )}

      {isPatient && profile?.allergyTags?.trim() && (
        <div className="pf-allergy">
          <ShieldAlert size={18} /> 本人过敏红标：{profile.allergyTags.trim()}
        </div>
      )}

      <div className="pf-grid">
        {canStaff && (
          <div className="pf-stack">
            <section className="pf-card">
              <h2>
                <Search size={17} /> 检索患者档案
              </h2>
              {me.role !== 'ADMIN' && (
                <p className="hint mb-2">
                  {me.role === 'DOCTOR' && '默认仅显示本人候诊或接诊患者。'}
                  请按姓名、就诊卡号或手机号精确检索。
                </p>
              )}
              <form className="pf-search" onSubmit={doSearch}>
                <input
                  className="pf-input"
                  aria-label="按姓名、就诊卡号或手机号检索"
                  placeholder="姓名 / 就诊卡号 / 手机号"
                  value={keyword}
                  onChange={(e) => setKeyword(e.target.value)}
                />
                <button className="pf-btn pf-btn-main" disabled={busy} type="submit">
                  检索
                </button>
              </form>
              <div className="pf-list">
                {list.length === 0 ? (
                  <div className="pf-empty">暂无匹配的患者档案</div>
                ) : (
                  list.map((row) => (
                    <div key={row.id} className="pf-item" aria-selected={selectedId === row.id}>
                      <div className="pf-item-main">
                        <b>{row.name}</b> · {genderLabel[row.gender] ?? row.gender}
                        <div className="pf-item-meta">
                          {row.patientNo}
                          {row.phone ? ` · ${row.phone}` : ''}
                          {row.idCardMasked ? ` · 证件 ${row.idCardMasked}` : ''}
                        </div>
                        {row.allergyTags != null && (
                          <div style={{ marginTop: 6 }}>
                            <AllergyBadge tags={row.allergyTags} />
                          </div>
                        )}
                      </div>
                      {canDetail && row.canDetail !== false && (
                        <button className="textlink" onClick={() => chart(row.id)}>
                          患者全景
                        </button>
                      )}
                      {canDetail && row.canDetail !== false ? (
                        <button
                          className="pf-btn"
                          type="button"
                          disabled={busy}
                          onClick={() => selectPatient(row.id)}
                        >
                          维护档案
                        </button>
                      ) : (
                        <span className="pf-badge pf-muted">
                          {me.role === 'DOCTOR' ? '无接诊关系，仅供核对' : '仅检索/建档'}
                        </span>
                      )}
                    </div>
                  ))
                )}
              </div>
              {me.role === 'CASHIER' && (
                <p className="hint" style={{ marginTop: 12 }}>
                  收费员权限：可检索与新建档案；不可读取详情、修改档案或查看历史。
                </p>
              )}
            </section>

            <section className="pf-card">
              <h2>
                <UserPlus size={17} /> 新建患者档案
              </h2>
              {!showCreate ? (
                <button
                  className="pf-btn pf-btn-main"
                  type="button"
                  onClick={() => {
                    setCreateForm(blankForm())
                    setShowCreate(true)
                  }}
                >
                  <Plus size={15} /> 开窗建档
                </button>
              ) : (
                <form onSubmit={createPatient}>
                  <ProfileFields form={createForm} onChange={setCreateForm} showIdCard />
                  <div className="pf-actions">
                    <button className="pf-btn pf-btn-main" disabled={busy} type="submit">
                      保存档案
                    </button>
                    <button
                      className="pf-btn"
                      type="button"
                      disabled={busy}
                      onClick={() => {
                        setCreateForm(blankForm())
                        setShowCreate(false)
                      }}
                    >
                      取消
                    </button>
                  </div>
                </form>
              )}
            </section>
          </div>
        )}

        <div className="pf-stack">
          {canDetail && (
            <section className="pf-card">
              <h2>
                <ContactRound size={17} />
                {isPatient ? '本人档案' : '档案详情'}
              </h2>
              {!profile ? (
                <div className="pf-empty">
                  {isPatient
                    ? me.patientId == null
                      ? '账号未绑定档案：请到分诊台/收费窗口核对，绑定后点击右上角「重新核对绑定」。'
                      : '正在加载本人档案…'
                    : '从左侧选择一位患者查看档案详情'}
                </div>
              ) : (
                <>
                  {profile.allergyTags?.trim() ? (
                    <div className="pf-allergy">
                      <ShieldAlert size={18} /> 过敏红标：{profile.allergyTags.trim()}
                    </div>
                  ) : (
                    <div className="pf-uncollected">
                      <Info size={17} /> 过敏史未采集（不等于无过敏），请当面核实后补录
                    </div>
                  )}
                  <div className="pf-row">
                    <div className="pf-kv">
                      <small>姓名</small>
                      <b>{profile.name}</b>
                    </div>
                    <div className="pf-kv">
                      <small>就诊卡号</small>
                      <b>{profile.patientNo}</b>
                    </div>
                    <div className="pf-kv">
                      <small>性别</small>
                      <b>{genderLabel[profile.gender] ?? profile.gender}</b>
                    </div>
                    <div className="pf-kv">
                      <small>出生日期</small>
                      <b>{profile.birthDate || '—'}</b>
                    </div>
                    <div className="pf-kv">
                      <small>手机号</small>
                      <b>{profile.phone || '—'}</b>
                    </div>
                    <div className="pf-kv">
                      <small>证件号（已脱敏）</small>
                      <b>{profile.idCardMasked || '—'}</b>
                    </div>
                    <div className="pf-kv">
                      <small>血型</small>
                      <b>{profile.bloodType || '—'}</b>
                    </div>
                    <div className="pf-kv">
                      <small>既往病史 / 特殊提示</small>
                      <b>{profile.emergencyNote || '—'}</b>
                    </div>
                  </div>
                  {canEdit && editForm && (
                    <form onSubmit={saveEdit} style={{ marginTop: 16 }}>
                      <hr style={{ borderColor: '#e2e8f0', margin: '14px 0' }} />
                      <h2 style={{ marginBottom: 4 }}>
                        <FileText size={17} /> 编辑档案与过敏标签
                      </h2>
                      <ProfileFields form={editForm} onChange={setEditForm} />
                      <p className="hint" style={{ marginTop: 8 }}>
                        过敏标签可用中英文逗号分隔；清空即表示「未采集」，不等于「无过敏」。
                      </p>
                      <div className="pf-actions">
                        <button className="pf-btn pf-btn-main" disabled={busy} type="submit">
                          保存修改
                        </button>
                      </div>
                    </form>
                  )}
                </>
              )}
            </section>
          )}

          {canDetail && (
            <section className="pf-card">
              <h2>
                <Archive size={17} /> 历史就诊归档
              </h2>
              {!history ? (
                <div className="pf-empty">
                  {profile ? '正在加载历史归档…' : '选择或绑定档案后可查看历次就诊'}
                </div>
              ) : visits.length === 0 ? (
                <div className="pf-empty">暂无历史就诊记录</div>
              ) : (
                <div className="pf-timeline">
                  {visits.map((v) => {
                    const reg = v.reg?.status
                      ? (regStatus[v.reg.status] ?? {
                          label: v.reg.status,
                          tone: 'pf-muted',
                        })
                      : null
                    return (
                      <article className="pf-visit" key={v.regId}>
                        <div className="pf-visit-head">
                          <ClipboardList size={16} color="#0f62fe" />
                          <b>{v.reg ? `挂号 ${v.reg.regNo}` : `挂号 #${v.regId}`}</b>
                          {reg && <Badge label={reg.label} tone={reg.tone} />}
                          <span className="pf-visit-meta">
                            {v.reg ? `${v.reg.queueNumber} 号 · ${money(v.reg.regFee)}` : ''}
                          </span>
                        </div>
                        <div className="pf-visit-meta">
                          {v.reg ? `建档时间 ${formatTime(v.reg.createdAt)}` : ''} · 病历{' '}
                          {v.records.length} · 处方 {v.prescriptions.length} · 检查 {v.exams.length}
                        </div>

                        {v.records.map((r) => (
                          <div className="pf-section" key={`mr-${r.id}`}>
                            <div className="pf-section-title">
                              <Stethoscope /> 电子病历 · {formatTime(r.createdAt)}
                            </div>
                            <div className="pf-line">
                              <b>主诉：</b>
                              {r.chiefComplaint}
                            </div>
                            <div className="pf-line">
                              <b>诊断：</b>
                              {r.diagnosis}
                            </div>
                            {r.presentIllness && (
                              <p className="pf-quote">现病史：{r.presentIllness}</p>
                            )}
                            {r.advice && <p className="pf-quote">医嘱：{r.advice}</p>}
                          </div>
                        ))}

                        {v.prescriptions.map((r) => {
                          const st = rxStatus[r.status] ?? {
                            label: r.status,
                            tone: 'pf-muted',
                          }
                          const au = auditStatus[r.auditStatus]
                          return (
                            <div className="pf-section" key={`rx-${r.id}`}>
                              <div className="pf-section-title">
                                <Pill /> 处方 {r.rxNo}
                              </div>
                              <div className="pf-line">
                                <Badge label={st.label} tone={st.tone} />
                                {au && <Badge label={au.label} tone={au.tone} />}
                                <span>{money(r.totalAmount)}</span>
                              </div>
                              <p className="pf-quote">
                                开具 {formatTime(r.createdAt)}
                                {r.dispensedAt ? ` · 发药 ${formatTime(r.dispensedAt)}` : ''}
                                {r.status === 'AUDIT_BLOCKED'
                                  ? ' · 该处方已被前置审方阻断，不可缴费或发药'
                                  : ''}
                              </p>
                            </div>
                          )
                        })}

                        {v.exams.map((r) => {
                          const st = examStatus[r.status] ?? {
                            label: r.status,
                            tone: 'pf-muted',
                          }
                          return (
                            <div className="pf-section" key={`ex-${r.id}`}>
                              <div className="pf-section-title">
                                <HeartPulse /> 检查单 {r.orderNo}
                              </div>
                              <div className="pf-line">
                                <Badge label={st.label} tone={st.tone} />
                                <span>{money(r.totalAmount)}</span>
                                {r.savedMinutes != null && r.savedMinutes > 0 && (
                                  <span className="pf-badge pf-success">
                                    智能调度省时 {r.savedMinutes} 分钟
                                  </span>
                                )}
                              </div>
                              <p className="pf-quote">
                                创建 {formatTime(r.createdAt)}
                                {r.naiveMinutes != null && r.optimizedMinutes != null
                                  ? ` · 开单时预计 · 传统 ${r.naiveMinutes} 分钟 → 推荐 ${r.optimizedMinutes} 分钟`
                                  : ''}
                              </p>
                            </div>
                          )
                        })}
                      </article>
                    )
                  })}
                </div>
              )}
            </section>
          )}
        </div>
      </div>
    </>
  )
}

export function toForm(p: ProfileDetail): FormFields {
  return {
    name: p.name,
    gender: p.gender,
    birthDate: p.birthDate ?? '',
    phone: p.phone ?? '',
    allergyTags: p.allergyTags ?? '',
    bloodType: p.bloodType ?? '',
    emergencyNote: p.emergencyNote ?? '',
    idCardMasked: p.idCardMasked ?? '',
  }
}

export function ProfileFields({
  form,
  onChange,
  showIdCard = false,
}: {
  form: FormFields
  onChange: (next: FormFields) => void
  showIdCard?: boolean
}) {
  const field = (key: keyof FormFields, value: string) => onChange({ ...form, [key]: value })
  return (
    <>
      <label className="pf-label">
        姓名 <span style={{ color: '#ef4444' }}>*</span>
      </label>
      <input
        className="pf-input"
        required
        maxLength={50}
        value={form.name}
        onChange={(e) => field('name', e.target.value)}
      />
      <div className="pf-row">
        <div>
          <label className="pf-label">
            性别 <span style={{ color: '#ef4444' }}>*</span>
          </label>
          <select
            className="pf-input"
            value={form.gender}
            onChange={(e) => field('gender', e.target.value)}
          >
            <option value="MALE">男</option>
            <option value="FEMALE">女</option>
            <option value="OTHER">其他</option>
          </select>
        </div>
        <div>
          <label className="pf-label">出生日期</label>
          <input
            className="pf-input"
            type="date"
            value={form.birthDate}
            onChange={(e) => field('birthDate', e.target.value)}
          />
        </div>
        <div>
          <label className="pf-label">手机号</label>
          <input
            className="pf-input"
            value={form.phone}
            onChange={(e) => field('phone', e.target.value)}
          />
        </div>
        <div>
          <label className="pf-label">血型</label>
          <input
            className="pf-input"
            maxLength={10}
            value={form.bloodType}
            onChange={(e) => field('bloodType', e.target.value)}
          />
        </div>
      </div>
      {showIdCard && (
        <>
          <label className="pf-label">证件号（仅演示，自动脱敏保存）</label>
          <input
            className="pf-input"
            value={form.idCardMasked}
            onChange={(e) => field('idCardMasked', e.target.value)}
          />
        </>
      )}
      <label className="pf-label">过敏标签（逗号分隔，留空为未采集）</label>
      <input
        className="pf-input"
        placeholder="如：青霉素,磺胺类"
        value={form.allergyTags}
        onChange={(e) => field('allergyTags', e.target.value)}
      />
      <label className="pf-label">既往病史 / 特殊提示</label>
      <input
        className="pf-input"
        value={form.emergencyNote}
        onChange={(e) => field('emergencyNote', e.target.value)}
      />
    </>
  )
}
