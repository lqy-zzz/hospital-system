import axios from 'axios'

export type Role = 'TECH' | 'ADMIN' | 'DOCTOR' | 'CASHIER' | 'PHARMACIST' | 'PATIENT'
export type DutyStatus = 'ON_DUTY' | 'PAUSED' | 'OFF_DUTY'
export type User = {
  id: number
  realName: string
  username: string
  role: Role
  deptId?: number | null
  onDutyStatus: DutyStatus
  // 由服务端按当前账号解析，绝不能用 sys_user.id 代替档案 ID。
  patientId: number | null
}
export type Session = { token: string; user: User; patientId: number | null }
export type Patient = {
  canDetail?: boolean
  phone?: string | null
  activeSlotsToday?: string[]
  id: number
  name: string
  patientNo: string
  allergyTags: string | null
}
export type PatientUpdate = {
  name: string
  gender: 'MALE' | 'FEMALE' | 'OTHER'
  birthDate?: string
  phone?: string
  allergyTags?: string
  bloodType?: string
  emergencyNote?: string
}
export type DoctorQueueItem = {
  id: number
  regNo: string
  patientId: number
  patientName: string | null
  allergyTags: string | null
  scheduleId: number
  deptId: number
  doctorId: number
  queueNumber: number
  regFee: number
  status: 'WAITING' | 'RETURN_WAIT'
  triagePriority: 'NORMAL' | 'URGENT' | 'PRIORITY'
  checkedInAt: string
}
export type DoctorSummary = { completed: number; waiting: number; remainQuota: number }
export type CurrentConsultation = Pick<
  DoctorQueueItem,
  'id' | 'patientId' | 'patientName' | 'allergyTags' | 'scheduleId' | 'queueNumber'
> & {
  status: 'IN_CONSULT'
  consultStart: string | null
  record: {
    chiefComplaint: string
    presentIllness: string | null
    diagnosis: string
    advice: string | null
  } | null
}

// 不传医生 ID。仅恢复服务端已保存的内容，失败时不得当作空闲。
export function getCurrentConsultation() {
  return get<CurrentConsultation | null>('/doctor/current-consultation')
}
export type Overview = {
  demoData?: boolean
  deptId?: number | null
  waiting?: number
  inConsult?: number
  completed?: number
  registrations: number
  revenue: number | null
  blocked: number
  // 兼容未发布扩展统计的服务器。缺失时显示暂无数据，不能当作零。
  warned?: number
  totalSavedMinutes?: number
  generatedAt?: string
  averageSavedMinutes: number
  lowStock: number | null
}
export type Congestion = {
  deptId: number
  name: string
  queue: number
  waitMinutes: number
  hourlyLoadPercent: number
  level: 'LOW' | 'MEDIUM' | 'HIGH'
  code?: string
  deptType?: string
  avgServiceMinutes?: number
  sampledAt?: string
  sampleCount?: number
  sampleWindowSeconds?: number
  recentSamples?: { sampledAt: string; queue: number }[]
  forecastAvailable?: boolean
  forecastNote?: string
  movingAverage?: number | null
  peakValleyFactor?: number | null
  forecast?: ForecastPoint[]
}
export type ForecastPoint = {
  hourOffset: number
  label: string
  predictedQueue: number
  predictedWaitMinutes: number
  predictedLoadPercent: number
  predictedLevel: Congestion['level']
}

// 旧版只有实时负荷。不同窗口可能在短时间内产生多个样本，点数和跨度须同时达标。
export function normalizeCongestion(row: Congestion) {
  const recentSamples = row.recentSamples ?? []
  const sampleWindowSeconds = row.sampleWindowSeconds ?? 0
  const sampleCount = recentSamples.length
  const forecast = row.forecast ?? []
  const available =
    row.forecastAvailable === true &&
    sampleCount >= 3 &&
    (row.sampleCount == null || row.sampleCount === sampleCount) &&
    sampleWindowSeconds >= 20 &&
    forecast.length === 2 &&
    forecast.every(
      (point, index) =>
        point?.hourOffset === index + 1 &&
        Number.isFinite(point.predictedQueue) &&
        point.predictedQueue >= 0 &&
        Number.isFinite(point.predictedWaitMinutes) &&
        point.predictedWaitMinutes >= 0,
    )
  return {
    ...row,
    hourlyLoadPercent: Math.floor((row.waitMinutes * 100) / 60),
    recentSamples,
    sampleCount,
    sampleWindowSeconds,
    forecastAvailable: available,
    forecastNote: available ? row.forecastNote : '样本不足，暂不预测',
    forecast: available
      ? forecast.map((point) => ({
          ...point,
          predictedLoadPercent: Math.floor((point.predictedWaitMinutes * 100) / 60),
        }))
      : [],
  }
}
export type DailyRevenue = { day: string; bizType: 'REG' | 'RX' | 'EXAM'; amount: number }
export type Drug = {
  pharmacyType: 'WEST' | 'TCM'
  id: number
  name: string
  unit: string
  spec: string
  category: string
  maxSingleDose: number
}
export type Item = { drugId: number; qty: number }
export type Audit = {
  status: 'BLOCK' | 'WARN' | 'PASS'
  elapsedMs: number
  hits: {
    ruleCode: string
    ruleType: string
    severity: string
    reason: string
    suggestion: string
    drugs: string[]
  }[]
}
export type Room = {
  zoneIndex?: number
  id: number
  name: string
  floorNo: number
  currentQueueCount: number
  avgServiceMinutes: number
}
export type Catalog = {
  items: {
    id: number
    category: string
    enabled: boolean
    price: number
    prepMinutes: number
    examCode: string
    name: string
    deptId: number
    durationMinutes: number
    requiresFasting: boolean
  }[]
  departments: Room[]
  dependencies: {
    beforeExamCode: string
    afterExamCode: string
    minGapMinutes: number
    reason: string
  }[]
}
export type Step = {
  stepOrder: number
  examCode: string
  examName: string
  floorNo: number
  deptId: number
  queueAhead: number
  walkMinutes: number
  waitMinutes: number
  serviceMinutes: number
  prepMinutes: number
  startOffsetMin: number
  endOffsetMin: number
  reason: string
}
export type Plan = {
  naiveOrder: string[]
  optimizedOrder: string[]
  naiveMinutes: number
  optimizedMinutes: number
  savedMinutes: number
  steps: Step[]
  naiveSteps: Step[]
}
// 查询已存路线只返回落库的步骤，不包含试算专有的 prepMinutes。
export type SavedStep = Omit<Step, 'prepMinutes'> & {
  reportText?: string
  finishedAt?: string
  id: number
  examOrderId: number
  status: string
}
export type QueueChange = { deptId: number; currentQueueCount: number }
export type OptimizeRequest = { examCodes: string[]; queueOverrides?: Record<number, number> }
export type AuditHit = Audit['hits'][number]

function isAuditHit(value: unknown): value is AuditHit {
  if (!value || typeof value !== 'object') return false
  const hit = value as Record<string, unknown>
  return (
    ['ruleCode', 'ruleType', 'severity', 'reason', 'suggestion'].every(
      (key) => typeof hit[key] === 'string',
    ) &&
    Array.isArray(hit.drugs) &&
    hit.drugs.every((name) => typeof name === 'string')
  )
}

export type Result<T> = { code: number; message: string; data: T; timestamp: number }
export class ApiError extends Error {
  readonly code: number
  readonly data: unknown
  // 409 由当前页面重查受影响的资源。支付、挂号、发药等写操作不可自动重放。
  get action() {
    switch (this.code) {
      case 401:
        return 'login'
      case 403:
        return 'forbidden'
      case 409:
        return 'refresh'
      case 422:
        return 'audit'
      default:
        return 'message'
    }
  }

  get auditHits(): AuditHit[] {
    return this.code === 422 && Array.isArray(this.data) ? this.data.filter(isAuditHit) : []
  }

  constructor(code: number, message: string, data: unknown) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.data = data
  }
}
const api = axios.create({ baseURL: '/api/v1', timeout: 12000 })
api.interceptors.request.use((config) => {
  const token = sessionStorage.getItem('his.token')
  if (
    token &&
    ![
      '/auth/login',
      '/auth/register',
      '/auth/signup',
      '/auth/reset-password',
      '/auth/reset-options',
      '/auth/patient-sms',
      '/auth/patient-sms/signup',
      '/auth/patient-sms/reset',
    ].includes(config.url ?? '')
  ) {
    config.headers.Authorization = 'Bearer ' + token
  }
  return config
})
api.interceptors.response.use(
  (response) => response,
  (error) => {
    const token = sessionStorage.getItem('his.token')
    // 切换账号后，上一会话的延迟响应不能清除刚登录的会话。
    if (
      error.response?.status === 401 &&
      token &&
      error.config?.headers?.Authorization === 'Bearer ' + token
    ) {
      sessionStorage.removeItem('his.token')
      window.dispatchEvent(new Event('his:expired'))
    }
    const result: Result<unknown> | undefined = error.response?.data
    return Promise.reject(
      new ApiError(
        result?.code ?? error.response?.status ?? 0,
        result?.message || '连接失败，请检查后端服务后重试',
        result?.data,
      ),
    )
  },
)
export async function get<T>(path: string) {
  return (await api.get<Result<T>>(path)).data.data
}
export async function post<T>(path: string, data: unknown) {
  return (await api.post<Result<T>>(path, data)).data.data
}
export async function put<T>(path: string, data: unknown) {
  return (await api.put<Result<T>>(path, data)).data.data
}
