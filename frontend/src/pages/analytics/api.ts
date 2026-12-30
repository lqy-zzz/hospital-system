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

const filter = (clinic: number) => (clinic ? '?deptId=' + clinic : '')
export const analyticsApi = {
  overview: (clinic: number) => get<Overview>('/analytics/overview' + filter(clinic)),
  congestion: async (clinic: number) =>
    (await get<ApiCongestion[]>('/analytics/dept-congestion' + filter(clinic))).map(
      normalizeCongestion,
    ),
  revenue: (clinic: number) => get<DailyRevenue[]>('/analytics/daily-revenue' + filter(clinic)),
  resetRushHour: () => post<string>('/demo/reset-rush-hour', {}),
}
