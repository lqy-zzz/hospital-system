import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import {
  CalendarDays,
  CheckCircle2,
  ClipboardPlus,
  Clock3,
  Plus,
  ReceiptText,
  RefreshCw,
  Search,
  Ticket,
  UserRound,
  WalletCards,
  XCircle,
} from 'lucide-react'
import './departments.css'
import { go } from '../../layouts/navigation'
import { ApiError, get, post, type Patient, type User } from '../../api'

type Dept = {
  id: number
  code: string
  name: string
  deptType: 'OUTPATIENT' | 'EXAM' | 'PHARMACY' | 'CASHIER'
  building: string
  floorNo: number
  zoneIndex: number
  avgServiceMinutes: number
  currentQueueCount: number
  enabled: boolean
}

type Slot = {
  expired: boolean
  endTime?: string
  id: number
  doctorId: number
  deptId: number
  workDate: string
  timeSlot: 'AM' | 'PM' | 'NIGHT'
  totalQuota: number
  remainQuota: number
  regFee: number
  status: 'OPEN' | 'FULL' | 'CLOSED'
  version: number
  doctorName?: string | null
  dutyRequired: boolean
  doctorOnDutyStatus: User['onDutyStatus']
}

type Reg = {
  id: number
  regNo: string
  patientId: number
  scheduleId: number
  deptId: number
  doctorId: number
  queueNumber: number
  regFee: number
  status: 'RETURN_WAIT' | 'WAIT_EXAM' | 'WAITING' | 'IN_CONSULT' | 'COMPLETED' | 'CANCELLED'
  checkedInAt: string | null
  createdAt: string
  workDate?: string | null
  timeSlot?: Slot['timeSlot'] | null
  doctorName?: string | null
}

type StaffUser = {
  id: number
  realName: string
  role: string
  deptId: number | null
  enabled: boolean
}

type UserPage = { total: number; records: StaffUser[] }

async function loadDoctors() {
  const doctors: StaffUser[] = []
  for (let page = 1; ; page++) {
    const { records, total } = await get<UserPage>(`/admin/users?page=${page}&size=100`)
    doctors.push(...records.filter((user) => user.role === 'DOCTOR' && user.enabled))
    if (!records.length || page * 100 >= total) return doctors
  }
}

type PendingBill = { id: number; bizType: string; bizId: number; amount: number }

function DepartmentInfo({ dept }: { dept: Dept }) {
  const queue = Math.max(0, dept.currentQueueCount ?? 0)
  return (
    <span className="dept-info">
      <strong>{dept.name}</strong>
      <span className="dept-queue">
        排队{' '}
        <b
          style={{
            color: queue >= 15 ? 'var(--danger)' : queue >= 8 ? '#a34b00' : 'var(--success)',
          }}
        >
          {queue} 人
        </b>
      </span>
      <span className="hint">
        {dept.building} {dept.floorNo}F · {dept.zoneIndex}区 · 单次约 {dept.avgServiceMinutes} 分
      </span>
    </span>
  )
}

const slotNames: Record<Slot['timeSlot'], string> = {
  AM: '上午',
  PM: '下午',
  NIGHT: '夜诊',
}
const regStatus: Record<Reg['status'], string> = {
  RETURN_WAIT: '待复诊',
  WAIT_EXAM: '待检查',
  WAITING: '待诊',
  IN_CONSULT: '接诊中',
  COMPLETED: '已完诊',
  CANCELLED: '已退号',
}
function localToday() {
  const now = new Date()
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(
    now.getDate(),
  ).padStart(2, '0')}`
}

function money(value: number) {
  return `¥${Number(value).toFixed(2)}`
}

function messageOf(e: unknown) {
  return e instanceof Error ? e.message : '操作失败，请稍后重试'
}

function unavailableToday(slot: Slot) {
  return slot.dutyRequired && slot.doctorOnDutyStatus !== 'ON_DUTY'
}

function available(slot: Slot) {
  return !slot.expired && slot.status === 'OPEN' && slot.remainQuota > 0 && !unavailableToday(slot)
}

const dutyLabels = { ON_DUTY: '在岗接诊', PAUSED: '暂停接诊', OFF_DUTY: '未打卡' }
const duplicateMessage = '该患者在本日此时段已有有效挂号，请先完成就诊或退号'

function PayNow() {
  return (
    <button
      type="button"
      className="solid mt-2 max-w-full whitespace-normal"
      onClick={() => go('/billing')}
    >
      去缴费（缴费后进入医生队列）→
    </button>
  )
}

export default function RegistrationPage({
  user,
  clinic = 0,
  onClinicChange,
}: {
  user: User
  clinic?: number
  onClinicChange?: (id: number) => void
}) {
  const isPatient = user.role === 'PATIENT'
  const isAdmin = user.role === 'ADMIN'
  const cashier = user.role === 'CASHIER'
  const initialDate = localToday()

  const [departments, setDepartments] = useState<Dept[]>([])
  const [daySlots, setDaySlots] = useState<Slot[]>()
  const [schedules, setSchedules] = useState<Slot[]>()
  const [scheduleError, setScheduleError] = useState('')
  const scheduleRequest = useRef(0)
  const patientRequest = useRef(0)
  const [mine, setMine] = useState<Reg[]>([])
  // null 表示未知（未取到或取失败），此时不推断缴费状态
  const [unpaidRegs, setUnpaidRegs] = useState<Set<number> | null>(null)
  // 退号是不可逆操作（回补号源 + 账单作废/退款），先就地二次确认再提交
  const [confirmCancelId, setConfirmCancelId] = useState<number | null>(null)
  const [issued, setIssued] = useState<Reg[]>([])
  const [receipt, setReceipt] = useState<{ reg: Reg; slot: Slot }>()
  const [date, setDate] = useState(initialDate)
  const [deptId, setDeptId] = useState<number | null>(clinic || null)

  const [staff, setStaff] = useState<StaffUser[]>([])
  const [doctorNames, setDoctorNames] = useState<Record<number, string>>({})
  const [patients, setPatients] = useState<Patient[]>([])
  const [keyword, setKeyword] = useState('')
  const [patient, setPatient] = useState<Patient>()

  const [form, setForm] = useState({
    doctorId: '',
    deptId: '',
    workDate: initialDate,
    timeSlot: 'AM',
    totalQuota: '30',
    regFee: '15.00',
  })

  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')

  const deptById = new Map(departments.map((d) => [d.id, d]))
  const doctorName = (id: number) => doctorNames[id] ?? `医生 #${id}`
  const outpatientDepts = departments.filter((d) => d.enabled && d.deptType === 'OUTPATIENT')
  const services = departments.filter((d) => d.enabled && d.deptType !== 'OUTPATIENT')
  const doctorOptions = staff.filter((s) => String(s.deptId ?? '') === form.deptId)

  async function loadSchedules(nextDate = date, nextDept = deptId, quiet = false) {
    const request = ++scheduleRequest.current
    if (!quiet) {
      setDaySlots(undefined)
      setSchedules(undefined)
    }
    setScheduleError('')
    if (!nextDate) {
      setScheduleError('请选择出诊日期。')
      return
    }
    const params = new URLSearchParams({ date: nextDate })
    if (nextDept != null) params.set('deptId', String(nextDept))
    let list: Slot[]
    try {
      const filtered = get<Slot[]>('/schedules?' + params.toString())
      const [slots, all] = await Promise.all([
        filtered,
        nextDept == null ? filtered : get<Slot[]>('/schedules?date=' + nextDate),
      ])
      if (request !== scheduleRequest.current) return
      setDaySlots(all)
      list = slots
    } catch (e) {
      if (request === scheduleRequest.current) setScheduleError(messageOf(e))
      return
    }
    if (request !== scheduleRequest.current) return
    setSchedules(list)
    // 排班响应已带医生姓名，登记进姓名表，患者/收费员视角也不再显示「医生 #id」
    setDoctorNames((prev) => {
      const next = { ...prev }
      for (const slot of list) if (slot.doctorName) next[slot.doctorId] = slot.doctorName
      return next
    })
  }

  useEffect(() => {
    if (loading || busy || !date) return
    let active = true
    function update() {
      if (document.hidden) return
      void loadSchedules(date, deptId, true)
      void get<Dept[]>('/departments')
        .then((list) => {
          if (active) setDepartments(list)
        })
        .catch(() => {})
    }
    const timer = setInterval(update, 10000)
    window.addEventListener('focus', update)
    return () => {
      active = false
      clearInterval(timer)
      window.removeEventListener('focus', update)
    }
  }, [loading, busy, date, deptId])
  async function loadMine() {
    // /registrations/my 仅对 PATIENT 开放，员工代挂不得调用。
    if (!isPatient) return
    setMine(await get<Reg[]>('/registrations/my'))
    await loadPending()
  }

  // 患者只知道自己有没有缴费；用待缴清单反推每张挂号单的支付状态。
  async function loadPending() {
    try {
      const bills = await get<PendingBill[]>('/billing/pending')
      const ids = new Set<number>()
      for (const bill of bills) {
        if (bill.bizType === 'REG' && bill.bizId != null) ids.add(bill.bizId)
      }
      setUnpaidRegs(ids)
    } catch {
      // 待缴清单不可用时不影响挂号单展示，但也不臆测缴费状态
      setUnpaidRegs(null)
    }
  }

  function choosePatient(next?: Patient) {
    if (next?.id === patient?.id) return
    setPatient(next)
    setConfirmCancelId(null)
    setReceipt(undefined)
    setNotice('')
    setError('')
  }

  async function searchPatients(word = keyword) {
    const request = ++patientRequest.current
    const q = word.trim()
    setPatients([])
    if (cashier && !q) return
    try {
      const list = await get<Patient[]>(`/patients${q ? `?keyword=${encodeURIComponent(q)}` : ''}`)
      if (request === patientRequest.current) {
        setPatients(list)
        if (cashier) setPatient((prev) => list.find((p) => p.id === prev?.id))
      }
    } catch (e) {
      if (request === patientRequest.current) throw e
    }
  }

  function refreshBooking() {
    return Promise.allSettled([loadSchedules(), loadMine(), ...(cashier ? [searchPatients()] : [])])
  }

  // 409 只刷新受影响的资源，由操作者决定下一步；任何写操作都不自动重放。
  async function handleError(
    e: unknown,
    refresh = true,
    scene: 'book' | 'cancel' | 'schedule' | 'view' = 'book',
  ) {
    const code = e instanceof ApiError ? e.code : 0
    if (code === 409) {
      const hint =
        scene === 'schedule'
          ? '已刷新排班与余号。'
          : scene === 'cancel'
            ? '已刷新最新排班与挂号状态，请核对后再决定，系统不会自动重放退号。'
            : scene === 'book'
              ? '已刷新最新余号与挂号状态，请核对后重新选择排班，系统不会自动重放挂号。'
              : ''
      setError(`冲突（409）：${messageOf(e)}${hint ? `。${hint}` : ''}`)
      if (refresh) {
        // loadMine 对员工账号不发起请求；代挂回执由 cancel() 就地清理。
        await refreshBooking()
      }
    } else if (code === 403) {
      setError(`无权限（403）：${messageOf(e)}`)
    } else {
      setError(messageOf(e))
    }
  }

  async function load() {
    setLoading(true)
    scheduleRequest.current++
    setSchedules(undefined)
    setScheduleError('')
    setError('')
    try {
      const [list, users] = await Promise.all([
        get<Dept[]>('/departments'),
        isAdmin ? loadDoctors() : Promise.resolve(null),
      ])
      setDepartments(list)
      if (users) {
        setStaff(users)
        setDoctorNames(Object.fromEntries(users.map((u) => [u.id, u.realName])))
        setForm((prev) => ({
          ...prev,
          deptId:
            prev.deptId ||
            (clinic ? String(clinic) : '') ||
            String(list.find((d) => d.enabled && d.deptType === 'OUTPATIENT')?.id ?? ''),
        }))
      }
      if (isPatient) {
        if (user.patientId != null) {
          setPatient(await get<Patient>(`/patients/${user.patientId}`))
        } else {
          setError('当前患者账号未绑定档案，无法挂号。请先到「患者档案」核对后重试。')
        }
      } else {
        await searchPatients()
      }
      await Promise.all([loadSchedules(), loadMine()])
    } catch (e) {
      await handleError(e, false, 'view')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    void load()
    // 仅在登录角色切换时重新初始化
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [user.role, user.patientId])

  async function changeDate(next: string) {
    setDate(next)
    setForm((prev) => ({ ...prev, workDate: next }))
    setError('')
    await loadSchedules(next, deptId)
  }

  function syncDepartment(next: number | null) {
    setDeptId(next)
    if (!isPatient) {
      setConfirmCancelId(null)
      setReceipt((prev) => (next && prev?.reg.deptId !== next ? undefined : prev))
      if (isAdmin && next)
        setForm((prev) =>
          prev.deptId === String(next) ? prev : { ...prev, deptId: String(next), doctorId: '' },
        )
      onClinicChange?.(next ?? 0)
    }
  }
  useLayoutEffect(() => {
    if (isPatient || (deptId ?? 0) === clinic || busy || loading) return
    void selectDept(clinic || null)
  }, [clinic, busy, loading])
  async function selectDept(next: number | null) {
    syncDepartment(next)
    setNotice('')
    setError('')
    await loadSchedules(date, next)
  }

  async function resetFilters() {
    setDate(initialDate)
    syncDepartment(null)
    setNotice('')
    setForm((prev) => ({ ...prev, workDate: initialDate }))
    setError('')
    await loadSchedules(initialDate, null)
  }

  async function book(slot: Slot) {
    if (!patient) {
      setError(
        isPatient
          ? '尚未核对到本人患者档案，不能挂号。'
          : '请先检索并选定就诊患者档案，不能使用账号编号代挂。',
      )
      return
    }
    if (unavailableToday(slot))
      return setError('今日仅限在岗医生挂号，请选择其他医生或预约其他日期。')
    if (hasConflict(slot)) return setError(duplicateMessage)
    if (
      !window.confirm(
        `确认给${patient.name}办理挂号？${slot.workDate} ${slotNames[slot.timeSlot]} ${doctorName(slot.doctorId)}，挂号费 ${money(slot.regFee)}。`,
      )
    )
      return
    setBusy(true)
    setError('')
    setNotice('')
    try {
      const reg = await post<Reg>('/registrations', {
        patientId: patient.id,
        scheduleId: slot.id,
      })
      setReceipt({ reg, slot })
      setIssued((prev) => [reg, ...prev])
      setNotice(
        `挂号成功，队列号 ${reg.queueNumber}。已生成 ${money(reg.regFee)} 待缴挂号账单，请前往「${isPatient ? '我的缴费' : '收费结算'}」完成支付；未支付前医生无法叫号。`,
      )
      await refreshBooking()
    } catch (e) {
      await handleError(e)
    } finally {
      setBusy(false)
    }
  }

  async function cancel(reg: Reg) {
    setBusy(true)
    setError('')
    setNotice('')
    try {
      const cancelled = await post<Reg>(`/registrations/${reg.id}/cancel`, {})
      // 员工不调用「我的挂号」，用退号响应就地更新本次代挂回执，避免重复退号。
      setIssued((prev) => prev.map((item) => (item.id === cancelled.id ? cancelled : item)))
      setNotice(`挂号单 ${cancelled.regNo} 已退号，号源已回补；未缴账单作废，已缴账单已退款。`)
      if (receipt?.reg.id === cancelled.id) setReceipt(undefined)
      await refreshBooking()
    } catch (e) {
      await handleError(e, true, 'cancel')
    } finally {
      setConfirmCancelId(null)
      setBusy(false)
    }
  }

  async function createSchedule() {
    const doctorId = Number(form.doctorId)
    const dept = Number(form.deptId)
    const totalQuota = Number(form.totalQuota)
    const regFee = Number(form.regFee)
    const doctor = staff.find((s) => s.id === doctorId)
    if (!doctor || doctor.role !== 'DOCTOR' || !doctor.enabled) {
      setError('请选择有效的在职医生。')
      return
    }
    if (!form.deptId || doctor.deptId !== dept) {
      setError('所选医生不属于该科室，无法创建排班。')
      return
    }
    if (!form.workDate || form.workDate < initialDate) {
      setError('出诊日期不能早于今天。')
      return
    }
    if (!Number.isSafeInteger(totalQuota) || totalQuota < 1 || totalQuota > 10000) {
      setError('总号源需为 1–10000 的整数。')
      return
    }
    if (!Number.isFinite(regFee) || regFee < 0 || regFee > 99999) {
      setError('挂号费无效。')
      return
    }
    setBusy(true)
    setError('')
    setNotice('')
    try {
      const created = await post<Slot>('/schedules', {
        doctorId,
        deptId: dept,
        workDate: form.workDate,
        timeSlot: form.timeSlot,
        totalQuota,
        regFee,
      })
      setNotice(
        `排班已创建：${deptById.get(dept)?.name ?? dept} · ${doctorName(doctorId)} · ${created.workDate} ${slotNames[created.timeSlot]}，共 ${created.totalQuota} 个号。已切换到该日期，便于直接核对新号源。`,
      )
      // 新排班可能不属于当前筛选日期/科室，切到该排班所属范围再刷新，避免「建了却看不到」
      setDate(created.workDate)
      syncDepartment(created.deptId)
      setForm((prev) => ({ ...prev, workDate: created.workDate }))
      await loadSchedules(created.workDate, created.deptId)
    } catch (e) {
      await handleError(e, true, 'schedule')
    } finally {
      setBusy(false)
    }
  }

  const patientRecords = isPatient ? mine : issued.filter((reg) => reg.patientId === patient?.id)
  const records =
    isPatient || !deptId ? patientRecords : patientRecords.filter((reg) => reg.deptId === deptId)
  function hasConflict(slot: Slot) {
    if (cashier && slot.workDate === initialDate)
      return patient?.activeSlotsToday?.includes(slot.timeSlot) ?? false
    return patientRecords.some(
      (r) =>
        (r.status === 'WAITING' ||
          r.status === 'IN_CONSULT' ||
          r.status === 'WAIT_EXAM' ||
          r.status === 'RETURN_WAIT') &&
        r.workDate === slot.workDate &&
        r.timeSlot === slot.timeSlot,
    )
  }
  const candidates = schedules?.filter((s) => available(s) && !hasConflict(s)) ?? []
  const selectedSlot = receipt?.slot
  const receiptDept = receipt ? deptById.get(receipt.reg.deptId) : undefined

  return (
    <>
      <div className="pagehead">
        <div>
          <h1>挂号与排班</h1>
          <p>查询排班与剩余号源，办理挂号、取号和退号</p>
        </div>
        <button className="outline-btn" disabled={loading || busy} onClick={() => void load()}>
          <RefreshCw size={15} />
          刷新号源
        </button>
      </div>

      {error && (
        <div role="alert" aria-live="assertive">
          {error}
        </div>
      )}
      {notice && (
        <div className="outcome PASS mb-4" aria-live="polite">
          <CheckCircle2 size={20} />
          <span>{notice}</span>
        </div>
      )}

      <section className="panel mb-5" aria-label="科室与实时排队">
        <div className="linehead">
          <h2>
            <CalendarDays />
            门诊挂号
          </h2>
          <span className="hint">{date || '请选择日期'} · 选择科室查看排班和余号</span>
        </div>
        <div className="dept-choices">
          {outpatientDepts.map((d) => {
            const active = deptId === d.id
            const slots = daySlots?.filter(
              (s) => s.deptId === d.id && s.status !== 'CLOSED' && !s.expired,
            )
            const left = slots?.filter(available).reduce((n, s) => n + s.remainQuota, 0)
            const waitingForDuty = slots?.some((s) => unavailableToday(s) && s.remainQuota > 0)
            return (
              <button
                key={d.id}
                type="button"
                aria-pressed={active}
                disabled={busy || loading}
                onClick={() => void selectDept(active ? null : d.id)}
              >
                <DepartmentInfo dept={d} />
                <span className="dept-action">
                  {active
                    ? '取消筛选'
                    : !slots
                      ? '查看排班'
                      : !slots.length
                        ? '暂无号源'
                        : left
                          ? '余 ' + left + ' 号'
                          : waitingForDuty
                            ? '暂不可挂'
                            : '已约满'}
                </span>
              </button>
            )
          })}
          {!loading && !outpatientDepts.length && <p className="hint">暂无开放的门诊科室</p>}
        </div>
        {services.length > 0 && (
          <details className="dept-services">
            <summary>
              检查、取药与缴费排队<span>无需挂号</span>
            </summary>
            <p className="hint">检查需医生开单，取药需已缴费的处方。收费窗口办理缴费。</p>
            <ul>
              {services.map((d) => (
                <li key={d.id}>
                  <DepartmentInfo dept={d} />
                </li>
              ))}
            </ul>
          </details>
        )}
      </section>

      <div className="columns">
        <div className="space-y-5">
          <section className="panel">
            <h2>
              <UserRound />
              {isPatient ? '就诊人（本人档案）' : '代挂患者档案'}
            </h2>
            {isPatient ? (
              loading ? (
                <p className="hint mt-4">正在核对本人档案…</p>
              ) : patient ? (
                <div className="mt-4">
                  <div className="rounded-lg border border-slate-200 bg-slate-50 p-3">
                    <b>{patient.name}</b>
                    <span className="hint ml-3">{patient.patientNo}</span>
                  </div>
                  <p className={patient.allergyTags ? 'caution mt-3' : 'hint mt-3'}>
                    过敏标签　{patient.allergyTags || '未记录（不能视为已确认无过敏）'}
                  </p>
                  <p className="hint mt-2">档案由当前登录会话解析，患者仅可为本人挂号。</p>
                </div>
              ) : (
                <p className="caution mt-4">当前未绑定患者档案，请先在「患者档案」页核对。</p>
              )
            ) : (
              <div className="mt-4">
                <p className="hint mb-3">
                  {cashier
                    ? '请按姓名、就诊卡号或手机号精确检索，核对后选择患者。'
                    : '请检索并选定患者档案。'}
                </p>
                <div className="flex gap-2">
                  <input
                    className="control flex-1 min-w-0"
                    aria-label="检索患者档案"
                    placeholder="姓名 / 就诊卡号 / 手机号"
                    value={keyword}
                    disabled={busy || loading}
                    onChange={(e) => {
                      patientRequest.current++
                      setKeyword(e.target.value)
                      setPatients([])
                      choosePatient()
                    }}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter')
                        void searchPatients().catch((err) => void handleError(err, false, 'view'))
                    }}
                  />
                  <button
                    className="outline-btn shrink-0"
                    disabled={busy || loading}
                    onClick={() =>
                      void searchPatients().catch((err) => void handleError(err, false, 'view'))
                    }
                  >
                    <Search size={15} />
                    检索
                  </button>
                </div>
                {patient && (
                  <div className="outcome PASS mt-3 text-sm font-normal">
                    <CheckCircle2 size={17} />
                    <span>
                      已选定：<b>{patient.name}</b>（{patient.patientNo}）
                      {patient.allergyTags ? ` · 过敏：${patient.allergyTags}` : ''}
                    </span>
                  </div>
                )}
                <div className="mt-3 grid gap-2 max-h-60 overflow-auto pr-1">
                  {patients.length === 0 && (!cashier || keyword.trim()) && (
                    <p className="hint">未检索到匹配的患者档案。</p>
                  )}
                  {patients.map((p) => {
                    const chosen = patient?.id === p.id
                    return (
                      <button
                        key={p.id}
                        type="button"
                        aria-pressed={chosen}
                        disabled={busy || loading}
                        onClick={() => choosePatient(p)}
                        className={`text-left rounded-lg border px-3 py-2.5 ${
                          chosen
                            ? 'border-sky-400 bg-sky-50'
                            : 'border-slate-200 bg-white hover:bg-sky-50/40'
                        }`}
                      >
                        <div className="flex items-center gap-2">
                          <b className="text-sm">{p.name}</b>
                          <span className="hint">{p.patientNo}</span>
                          {chosen && (
                            <span className="ml-auto text-xs font-semibold text-sky-700">
                              已选定
                            </span>
                          )}
                        </div>
                        {cashier && (
                          <div className="hint mt-1">
                            {p.phone}　
                            {p.activeSlotsToday?.length
                              ? '今日已有有效挂号（' +
                                p.activeSlotsToday
                                  .map((s) => slotNames[s as Slot['timeSlot']])
                                  .join('、') +
                                '），请勿重复代挂'
                              : '今日暂无有效挂号'}
                          </div>
                        )}
                        {p.allergyTags && (
                          <div className="text-xs text-amber-700 mt-1">过敏：{p.allergyTags}</div>
                        )}
                      </button>
                    )
                  })}
                </div>
              </div>
            )}
          </section>

          <section className="panel" aria-live="polite">
            <h2>
              <ReceiptText />
              挂号回执与待缴提示
            </h2>
            {!receipt ? (
              <div className="empty">
                <Ticket size={34} />
                选择排班并点击「立即挂号」后，此处展示队列号与待缴账单提示
              </div>
            ) : (
              <div className="mt-4 space-y-3">
                <div className="outcome PASS">
                  <CheckCircle2 size={20} />
                  取号成功 · 队列号 {receipt.reg.queueNumber}
                </div>
                <dl className="grid grid-cols-2 gap-y-2 text-sm">
                  <dt className="text-slate-500">挂号流水号</dt>
                  <dd className="font-medium break-all">{receipt.reg.regNo}</dd>
                  <dt className="text-slate-500">就诊科室</dt>
                  <dd>{receiptDept?.name ?? `科室 #${receipt.reg.deptId}`}</dd>
                  <dt className="text-slate-500">接诊医生</dt>
                  <dd>{receipt.reg.doctorName ?? doctorName(receipt.reg.doctorId)}</dd>
                  <dt className="text-slate-500">排班时段</dt>
                  <dd>
                    {selectedSlot
                      ? `${selectedSlot.workDate} ${slotNames[selectedSlot.timeSlot]}`
                      : '—'}
                  </dd>
                  <dt className="text-slate-500">挂号费</dt>
                  <dd className="font-semibold text-sky-700">{money(receipt.reg.regFee)}</dd>
                </dl>
                <div className="caution flex gap-2">
                  <WalletCards size={18} className="shrink-0 mt-0.5" />
                  <div>
                    {!isPatient ? (
                      '请前往「收费结算」缴纳挂号费，缴费后进入医生队列。'
                    ) : !unpaidRegs ? (
                      '请到「我的缴费」核对账单状态。'
                    ) : unpaidRegs.has(receipt.reg.id) ? (
                      <>
                        <p>挂号费待缴</p>
                        <PayNow />
                      </>
                    ) : (
                      '当前没有待缴挂号费。'
                    )}
                  </div>
                </div>
              </div>
            )}
          </section>
        </div>

        <div className="space-y-5">
          <section className="panel">
            <div className="linehead">
              <h2>
                <CalendarDays />
                医生排班与号源池
              </h2>
              <span className="hint">余号以挂号提交时的实际结果为准</span>
            </div>
            <div className="flex flex-wrap items-center gap-3 mt-4">
              <label className="flex items-center gap-2 text-sm">
                出诊日期
                <input
                  type="date"
                  className="control"
                  aria-label="出诊日期"
                  disabled={busy || loading}
                  value={date}
                  onChange={(e) => void changeDate(e.target.value)}
                />
              </label>
              <label className="flex items-center gap-2 text-sm">
                门诊科室
                <select
                  className="control"
                  aria-label="门诊科室筛选"
                  disabled={busy || loading}
                  value={deptId ?? ''}
                  onChange={(e) => void selectDept(e.target.value ? Number(e.target.value) : null)}
                >
                  <option value="">全部门诊科室</option>
                  {outpatientDepts.map((d) => (
                    <option key={d.id} value={d.id}>
                      {d.name}
                    </option>
                  ))}
                </select>
              </label>
              {(deptId != null || date !== initialDate) && (
                <button
                  className="link text-sm"
                  disabled={busy || loading}
                  onClick={() => void resetFilters()}
                >
                  重置筛选
                </button>
              )}
            </div>

            <div className="mt-5 grid gap-3">
              <div className="actions">
                <button
                  className="outline-btn"
                  disabled={!deptId || busy || loading || !candidates.length || !patient}
                  onClick={() => {
                    const candidate = candidates.slice().sort((a, b) => {
                      const rank = (s: Slot) =>
                        s.timeSlot === 'AM' ? 0 : s.timeSlot === 'PM' ? 1 : 2
                      const used = (s: Slot) => 1 - s.remainQuota / Math.max(1, s.totalQuota)
                      return (
                        rank(a) - rank(b) ||
                        used(a) - used(b) ||
                        b.remainQuota - a.remainQuota ||
                        a.id - b.id
                      )
                    })[0]
                    if (!candidate) return setError('所选门诊当天没有符合条件的号源。')
                    void book(candidate)
                  }}
                >
                  智能分配号源
                </button>
                <small className="hint">
                  当天仅可挂在岗医生，未来预约不受打卡影响。智能分配优先选择较早、负荷较低的可约班次。
                </small>
              </div>
              {scheduleError && <p role="alert">{scheduleError}</p>}
              {!schedules && !error && !scheduleError && (
                <p className="hint">正在加载排班与号源…</p>
              )}
              {!loading && schedules?.length === 0 && (
                <div className="empty">
                  <CalendarDays size={34} />
                  暂无号源，请选择其他日期或门诊
                </div>
              )}
              {schedules?.map((slot) => {
                const total = Math.max(0, slot.totalQuota)
                const remain = Math.max(0, slot.remainQuota)
                const usedPct = total > 0 ? Math.round(((total - remain) / total) * 100) : 100
                const full = slot.expired || remain === 0 || slot.status !== 'OPEN'
                const blocked = unavailableToday(slot) && !full
                const duplicate = hasConflict(slot)
                const tight = !full && remain <= Math.max(1, Math.ceil(total * 0.2))
                const bar = full ? 'bg-rose-500' : tight ? 'bg-amber-500' : 'bg-emerald-500'
                const dept = deptById.get(slot.deptId)
                return (
                  <article
                    key={slot.id}
                    className="rounded-xl border border-slate-200 bg-white p-4 flex flex-col sm:flex-row sm:items-center gap-4"
                  >
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <b className="text-[15px]">{dept?.name ?? `科室 #${slot.deptId}`}</b>
                        <span className="text-xs px-2 py-0.5 rounded bg-sky-50 text-sky-700">
                          {slotNames[slot.timeSlot]}
                          {slot.endTime && ' · ' + slot.endTime + ' 截止'}
                        </span>
                        <span className="text-xs px-2 py-0.5 rounded bg-slate-100 text-slate-600">
                          {doctorName(slot.doctorId)}
                        </span>
                        {slot.dutyRequired ? (
                          <span
                            className="badge"
                            style={{
                              color:
                                slot.doctorOnDutyStatus === 'ON_DUTY'
                                  ? '#126534'
                                  : slot.doctorOnDutyStatus === 'PAUSED'
                                    ? '#934500'
                                    : '#525252',
                              background:
                                slot.doctorOnDutyStatus === 'ON_DUTY'
                                  ? '#defbe6'
                                  : slot.doctorOnDutyStatus === 'PAUSED'
                                    ? '#fff2d9'
                                    : '#e0e0e0',
                            }}
                          >
                            {dutyLabels[slot.doctorOnDutyStatus] ?? '未打卡'}
                          </span>
                        ) : (
                          !slot.expired && <span className="badge">预约班次</span>
                        )}
                        {full && (
                          <span className="text-xs px-2 py-0.5 rounded bg-rose-50 text-rose-700">
                            {slot.expired
                              ? '班次已结束'
                              : slot.status === 'CLOSED'
                                ? '已停诊'
                                : '号源已满'}
                          </span>
                        )}
                      </div>
                      <div className="hint mt-2 flex flex-wrap gap-x-4 gap-y-1">
                        <span>
                          排班 #{slot.id} · {slot.workDate}
                        </span>
                        <span>
                          挂号费 <b className="text-slate-700">{money(slot.regFee)}</b>
                        </span>
                        {isAdmin && <span>号源版本 {slot.version}</span>}
                      </div>
                      <div className="mt-3">
                        <div className="flex justify-between text-xs text-slate-600 mb-1">
                          <span>
                            已约 {Math.max(0, total - remain)} / {total}
                          </span>
                          <span
                            className={
                              full
                                ? 'text-rose-600 font-semibold'
                                : tight
                                  ? 'text-amber-700 font-semibold'
                                  : 'text-emerald-700 font-semibold'
                            }
                          >
                            {blocked ? '今日暂不可挂' : '剩余 ' + remain + ' 号'}
                          </span>
                        </div>
                        <div className="h-2 rounded-full bg-slate-100 overflow-hidden">
                          <div
                            className={`h-full rounded-full ${bar}`}
                            style={{ width: `${usedPct}%` }}
                          />
                        </div>
                      </div>
                    </div>
                    <div className="w-full sm:w-[132px] shrink-0">
                      <button
                        className="primary"
                        disabled={loading || busy || !available(slot) || !patient || duplicate}
                        aria-label={
                          duplicate
                            ? '同时段已挂号'
                            : blocked
                              ? '暂不可挂'
                              : full
                                ? `无余号：${dept?.name ?? ''} ${slotNames[slot.timeSlot]}`
                                : '立即挂号'
                        }
                        title={
                          !patient ? (isPatient ? '未绑定本人档案' : '请先选定代挂患者') : undefined
                        }
                        onClick={() => void book(slot)}
                      >
                        <ClipboardPlus size={17} />
                        {duplicate
                          ? '同时段已挂号'
                          : blocked
                            ? '暂不可挂'
                            : slot.expired
                              ? '已结束'
                              : full
                                ? '无余号'
                                : '立即挂号'}
                      </button>
                      {duplicate && <p className="hint mt-1">{duplicateMessage}</p>}
                    </div>
                  </article>
                )
              })}
            </div>
          </section>

          {isAdmin && (
            <section className="panel">
              <h2>
                <Plus />
                医生智能排班
              </h2>
              <p className="hint mt-2">
                系统在医生审核通过后自动放号，每天零点补齐未来 7 天。可在「系统管理 →
                门诊管理」查看或补排。
              </p>
              <details className="mt-4">
                <summary className="cursor-pointer">手动加班与额外号源</summary>
                <div className="grid sm:grid-cols-2 gap-3 mt-4">
                  <label className="text-sm">
                    门诊科室
                    <select
                      className="control w-full mt-1"
                      aria-label="新增排班科室"
                      value={form.deptId}
                      onChange={(e) => setForm({ ...form, deptId: e.target.value, doctorId: '' })}
                    >
                      <option value="">请选择科室</option>
                      {outpatientDepts.map((d) => (
                        <option key={d.id} value={d.id}>
                          {d.name}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label className="text-sm">
                    出诊医生
                    <select
                      className="control w-full mt-1"
                      aria-label="新增排班医生"
                      value={form.doctorId}
                      onChange={(e) => setForm({ ...form, doctorId: e.target.value })}
                    >
                      <option value="">
                        {!loading && form.deptId && !doctorOptions.length
                          ? '暂无可选医生，请先审核该科室的医生账号'
                          : '请选择医生'}
                      </option>
                      {doctorOptions.map((s) => (
                        <option key={s.id} value={s.id}>
                          {s.realName}（#{s.id}）
                        </option>
                      ))}
                    </select>
                  </label>
                  <label className="text-sm">
                    出诊日期
                    <input
                      type="date"
                      className="control w-full mt-1"
                      aria-label="新增排班日期"
                      value={form.workDate}
                      onChange={(e) => setForm({ ...form, workDate: e.target.value })}
                    />
                  </label>
                  <label className="text-sm">
                    时段
                    <select
                      className="control w-full mt-1"
                      aria-label="新增排班时段"
                      value={form.timeSlot}
                      onChange={(e) => setForm({ ...form, timeSlot: e.target.value })}
                    >
                      {Object.entries(slotNames).map(([code, label]) => (
                        <option key={code} value={code}>
                          {label}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label className="text-sm">
                    总号源
                    <input
                      type="number"
                      min="1"
                      max="10000"
                      className="control w-full mt-1"
                      aria-label="总号源"
                      value={form.totalQuota}
                      onChange={(e) => setForm({ ...form, totalQuota: e.target.value })}
                    />
                  </label>
                  <label className="text-sm">
                    挂号费（元）
                    <input
                      type="number"
                      min="0"
                      step="0.01"
                      className="control w-full mt-1"
                      aria-label="挂号费"
                      value={form.regFee}
                      onChange={(e) => setForm({ ...form, regFee: e.target.value })}
                    />
                  </label>
                </div>
                <button
                  className="primary mt-4"
                  disabled={
                    busy ||
                    loading ||
                    !form.deptId ||
                    !form.workDate ||
                    !doctorOptions.some((doctor) => String(doctor.id) === form.doctorId)
                  }
                  onClick={() => void createSchedule()}
                >
                  <Plus size={17} />
                  {busy ? '提交中…' : '创建排班与号源池'}
                </button>
              </details>
            </section>
          )}
        </div>
      </div>

      <section className="panel mt-5">
        <div className="linehead">
          <h2>
            <Clock3 />
            {isPatient ? '我的挂号' : '本次代挂回执'}
          </h2>
          {/* 代挂回执只来自当前会话，员工侧没有可「刷新」的远端记录，按钮仅对患者展示 */}
          {isPatient && (
            <button
              className="outline-btn"
              disabled={busy}
              onClick={() => void loadMine().catch((e) => void handleError(e, false, 'view'))}
            >
              <RefreshCw size={14} />
              刷新记录
            </button>
          )}
        </div>
        {!isPatient && (
          <p className="hint mt-2">
            仅展示当前选定患者在本页办理的代挂回执，切换患者后可重新选回查看。
          </p>
        )}
        <div className="mt-4 grid gap-3 md:grid-cols-2">
          {records.length === 0 && <p className="hint col-span-full">暂无挂号记录。</p>}
          {records.map((reg) => {
            const dept = deptById.get(reg.deptId)
            return (
              <article
                key={reg.id}
                className="rounded-xl border border-slate-200 p-4 flex items-start justify-between gap-3"
              >
                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-2">
                    <b>第 {reg.queueNumber} 号</b>
                    <span
                      className={`text-xs px-2 py-0.5 rounded-full ${
                        reg.status === 'CANCELLED'
                          ? 'bg-slate-100 text-slate-500'
                          : reg.status === 'COMPLETED'
                            ? 'bg-emerald-50 text-emerald-700'
                            : 'bg-sky-50 text-sky-700'
                      }`}
                    >
                      {regStatus[reg.status]}
                    </span>
                    {isPatient &&
                      reg.status === 'WAITING' &&
                      unpaidRegs &&
                      (unpaidRegs.has(reg.id) ? (
                        <span className="text-xs px-2 py-0.5 rounded-full bg-amber-50 text-amber-700">
                          未缴费
                        </span>
                      ) : (
                        <span className="text-xs px-2 py-0.5 rounded-full bg-emerald-50 text-emerald-700">
                          已缴费
                        </span>
                      ))}
                    <span className="hint">{money(reg.regFee)}</span>
                  </div>
                  <p className="text-sm mt-2">
                    {dept?.name ?? `科室 #${reg.deptId}`} ·{' '}
                    {reg.doctorName ?? doctorName(reg.doctorId)}
                  </p>
                  <p className="text-xs text-slate-500 mt-1">
                    {reg.workDate
                      ? `${reg.workDate} ${reg.timeSlot ? slotNames[reg.timeSlot] : ''}`.trim()
                      : `排班 #${reg.scheduleId}`}
                  </p>
                  <p className="hint mt-1 break-all">{reg.regNo}</p>
                  {isPatient && reg.status === 'WAITING' && unpaidRegs?.has(reg.id) && <PayNow />}
                </div>
                {reg.status === 'WAITING' && confirmCancelId !== reg.id && (
                  <button
                    className="outline-btn shrink-0"
                    style={{ color: '#be123c', borderColor: '#fecdd3' }}
                    disabled={busy}
                    onClick={() => setConfirmCancelId(reg.id)}
                  >
                    <XCircle size={15} />
                    退号
                  </button>
                )}
                {reg.status === 'WAITING' && confirmCancelId === reg.id && (
                  <div className="shrink-0 w-[122px] space-y-2">
                    <p className="text-xs text-rose-700 leading-snug">
                      退号后号源立即回补，账单作废或退款，不可撤销。
                    </p>
                    <button
                      className="primary w-full"
                      style={{ background: '#be123c' }}
                      disabled={busy}
                      onClick={() => void cancel(reg)}
                    >
                      确定退号
                    </button>
                    <button
                      className="outline-btn w-full"
                      disabled={busy}
                      onClick={() => setConfirmCancelId(null)}
                    >
                      取消
                    </button>
                  </div>
                )}
              </article>
            )
          })}
        </div>
      </section>

      <p className="footnote mt-4">如号源或挂号状态已变化，系统会刷新记录，请核对后再操作。</p>
    </>
  )
}
