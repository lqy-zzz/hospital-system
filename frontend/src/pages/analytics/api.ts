import {
  get,
  normalizeCongestion,
  post,
  type Congestion as ApiCongestion,
  type DailyRevenue,
  type Overview,
} from '../../api'

export type { DailyRevenue, Overview } from '../../api'

// 页面统一使用共享兼容函数的结果：旧响应保留实时负荷，扩展字段缺失时降级为空样本/空预测。
export type Congestion = ReturnType<typeof normalizeCongestion>
export type CongestionLevel = Congestion['level']

export const analyticsApi = {
  overview: () => get<Overview>('/analytics/overview'),
  congestion: async () =>
    (await get<ApiCongestion[]>('/analytics/dept-congestion')).map(normalizeCongestion),
  revenue: () => get<DailyRevenue[]>('/analytics/daily-revenue'),
  resetRushHour: () => post<string>('/demo/reset-rush-hour', {}),
}
