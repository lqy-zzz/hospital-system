import { get, post } from '../../api'

export type CongestionLevel = 'LOW' | 'MEDIUM' | 'HIGH'

export type ForecastPoint = {
  hourOffset: number
  label: string
  predictedQueue: number
  predictedWaitMinutes: number
  predictedLoadPercent: number
  predictedLevel: CongestionLevel
}

export type Overview = {
  registrations: number
  revenue: number
  blocked: number
  warned: number
  totalSavedMinutes: number
  averageSavedMinutes: number
  lowStock: number
  generatedAt: string
}

export type Congestion = {
  deptId: number
  code: string
  name: string
  deptType: string
  avgServiceMinutes: number
  queue: number
  waitMinutes: number
  hourlyLoadPercent: number
  level: CongestionLevel
  movingAverage: number
  peakValleyFactor: number
  forecast: ForecastPoint[]
}

export type DailyRevenue = {
  day: string
  bizType: 'REG' | 'RX' | 'EXAM'
  amount: number
}

export const analyticsApi = {
  overview: () => get<Overview>('/analytics/overview'),
  congestion: () => get<Congestion[]>('/analytics/dept-congestion'),
  revenue: () => get<DailyRevenue[]>('/analytics/daily-revenue'),
  resetRushHour: () => post<string>('/demo/reset-rush-hour', {}),
}
