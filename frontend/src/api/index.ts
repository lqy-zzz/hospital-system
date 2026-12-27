import axios from 'axios'

export type Role = 'ADMIN' | 'DOCTOR' | 'CASHIER' | 'PHARMACIST' | 'PATIENT'
export type User = { id: number; realName: string; username: string; role: Role }
export type Session = { token: string; user: User; patientId: number | null }
export type Patient = { id: number; name: string; patientNo: string; allergyTags: string }
export type Drug = {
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
  id: number
  name: string
  floorNo: number
  currentQueueCount: number
  avgServiceMinutes: number
}
export type Catalog = {
  items: {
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
type Result<T> = { code: number; message: string; data: T; timestamp: number }
export class ApiError extends Error {
  readonly code: number
  readonly data: unknown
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
  if (token && config.url !== '/auth/login') config.headers.Authorization = 'Bearer ' + token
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
