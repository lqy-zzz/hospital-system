import { useEffect, useState } from 'react'
import {
  Activity,
  BadgeAlert,
  CheckCircle2,
  Clock3,
  DatabaseZap,
  Gauge,
  HeartPulse,
  PackageOpen,
  RefreshCw,
  RotateCcw,
  ShieldAlert,
  Sparkles,
  Stethoscope,
  TrendingUp,
  Users,
  WalletCards,
  X,
  Zap,
  type LucideIcon,
} from 'lucide-react'
import type { User } from '../../api'
import { analyticsApi, type Congestion, type DailyRevenue, type Overview } from './api'
import { CongestionChart, RevenueChart } from './charts'
import './analytics.css'

type Card = {
  label: string
  value: string
  unit: string
  detail: string
  icon: LucideIcon
  tone: 'blue' | 'green' | 'red' | 'amber' | 'violet'
}

const levelLabel = { HIGH: '高负荷', MEDIUM: '关注', LOW: '畅通' } as const
const typeLabel: Record<string, string> = {
  OUTPATIENT: '门诊',
  EXAM: '医技',
  PHARMACY: '药房',
  CASHIER: '收费',
}

const money = new Intl.NumberFormat('zh-CN', {
  style: 'currency',
  currency: 'CNY',
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
})

function errorMessage(error: unknown) {
  return error instanceof Error ? error.message : '加载失败，请稍后重试'
}

function percentWidth(value: number) {
  return `${Math.max(4, Math.min(100, value))}%`
}

export default function AnalyticsPage({ user }: { user: User }) {
  const [overview, setOverview] = useState<Overview | null>(null)
  const [congestion, setCongestion] = useState<Congestion[]>([])
  const [revenue, setRevenue] = useState<DailyRevenue[]>([])
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [resetting, setResetting] = useState(false)
  const [confirming, setConfirming] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [updatedAt, setUpdatedAt] = useState<Date | null>(null)
  const admin = user.role === 'ADMIN'

  async function loadDashboard(silent = false) {
    if (silent) setRefreshing(true)
    else setLoading(true)
    try {
      const [nextOverview, nextCongestion, nextRevenue] = await Promise.all([
        analyticsApi.overview(),
        analyticsApi.congestion(),
        admin ? analyticsApi.revenue() : Promise.resolve([]),
      ])
      setOverview(nextOverview)
      setCongestion(nextCongestion)
      setRevenue(nextRevenue)
      setUpdatedAt(new Date())
      setError('')
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setLoading(false)
      setRefreshing(false)
    }
  }

  useEffect(() => {
    void loadDashboard()
    const timer = window.setInterval(() => void loadDashboard(true), 30_000)
    return () => window.clearInterval(timer)
    // 用户角色决定是否请求管理员专属营收接口。
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [admin])

  async function resetRushHour() {
    setResetting(true)
    setNotice('')
    try {
      const message = await analyticsApi.resetRushHour()
      setConfirming(false)
      setNotice(message)
      await loadDashboard(true)
      window.setTimeout(() => setNotice(''), 6000)
    } catch (cause) {
      setConfirming(false)
      setError(errorMessage(cause))
    } finally {
      setResetting(false)
    }
  }

  const cards: Card[] = overview
    ? [
        {
          label: '今日有效挂号',
          value: overview.registrations.toLocaleString('zh-CN'),
          unit: '人次',
          detail: '实时汇总今日非取消挂号',
          icon: Users,
          tone: 'blue',
        },
        {
          label: '今日实收金额',
          value: money.format(Number(overview.revenue)),
          unit: '',
          detail: '仅统计已支付且未退费账单',
          icon: WalletCards,
          tone: 'green',
        },
        {
          label: '成功拦截危险处方',
          value: overview.blocked.toLocaleString('zh-CN'),
          unit: '次',
          detail: `另有 ${overview.warned} 条风险预警待复核`,
          icon: ShieldAlert,
          tone: 'red',
        },
        {
          label: '平均省时',
          value: Number(overview.averageSavedMinutes).toFixed(1),
          unit: '分钟',
          detail: `累计为患者节省 ${overview.totalSavedMinutes} 分钟`,
          icon: Clock3,
          tone: 'violet',
        },
        {
          label: '低库存药品预警',
          value: overview.lowStock.toLocaleString('zh-CN'),
          unit: '种',
          detail: '库存已触及或低于安全线',
          icon: PackageOpen,
          tone: 'amber',
        },
      ]
    : []

  const sortedCongestion = [...congestion].sort((a, b) => b.waitMinutes - a.waitMinutes)
  const highCount = congestion.filter((item) => item.level === 'HIGH').length
  const peak = sortedCongestion[0]
  const totalWaiting = congestion.reduce((sum, item) => sum + item.queue, 0)
  const revenueTotal = revenue.reduce((sum, item) => sum + Number(item.amount), 0)

  return (
    <div className="ana-page">
      <section className="ana-hero">
        <div>
          <span className="ana-eyebrow">
            <Activity size={14} />
            SMART HIS · CLINICAL OPERATIONS
          </span>
          <div className="ana-title-row">
            <h1>运营决策指挥台</h1>
            <span className="ana-live">
              <i />
              LIVE
            </span>
          </div>
          <p>聚合门诊实时负荷、审方守护、智能调度与营收趋势，让早高峰运行状态一眼可见。</p>
        </div>
        <div className="ana-hero-actions">
          <span className="ana-updated">
            {updatedAt
              ? `更新于 ${updatedAt.toLocaleTimeString('zh-CN', { hour12: false })}`
              : '正在同步实时数据'}
          </span>
          <button
            className="ana-button ana-button-ghost"
            onClick={() => void loadDashboard(true)}
            disabled={refreshing || loading}
          >
            <RefreshCw size={16} className={refreshing ? 'ana-spin' : ''} />
            {refreshing ? '同步中' : '刷新'}
          </button>
          {admin && (
            <button
              className="ana-button ana-button-reset"
              onClick={() => setConfirming(true)}
              disabled={resetting}
            >
              <RotateCcw size={16} />
              重置早高峰
            </button>
          )}
        </div>
      </section>

      {error && (
        <div className="ana-alert" role="alert">
          <BadgeAlert size={18} />
          <span>{error}</span>
          <button onClick={() => void loadDashboard()}>重试</button>
        </div>
      )}
      {notice && (
        <div className="ana-notice" role="status">
          <CheckCircle2 size={18} />
          {notice}
        </div>
      )}

      <section className="ana-kpi-grid" aria-label="核心运营指标">
        {loading && !overview
          ? Array.from({ length: 5 }, (_, index) => (
              <div className="ana-kpi ana-kpi-skeleton" key={index} aria-hidden="true" />
            ))
          : cards.map((card) => {
              const Icon = card.icon
              return (
                <article className={`ana-kpi ana-kpi-${card.tone}`} key={card.label}>
                  <div className="ana-kpi-head">
                    <span>{card.label}</span>
                    <span className="ana-kpi-icon">
                      <Icon size={19} />
                    </span>
                  </div>
                  <div className="ana-kpi-value">
                    <strong>{card.value}</strong>
                    {card.unit && <small>{card.unit}</small>}
                  </div>
                  <p>{card.detail}</p>
                </article>
              )
            })}
      </section>

      <section className="ana-chart-grid">
        <article className="ana-panel ana-congestion-panel">
          <div className="ana-panel-head">
            <div>
              <span className="ana-section-icon">
                <Gauge size={18} />
              </span>
              <div>
                <h2>科室实时拥堵与两小时预测</h2>
                <p>当前排队来自科室实时数据，预测结合近时段业务量与峰谷系数计算</p>
              </div>
            </div>
            <span className={'ana-status ' + (highCount > 0 ? 'ana-status-red' : 'ana-status-green')}>
              <i />
              {highCount > 0 ? `${highCount} 个高负荷科室` : '全院负荷平稳'}
            </span>
          </div>
          {congestion.length > 0 ? (
            <>
              <CongestionChart data={congestion} />
              <div className="ana-insight-row">
                <div>
                  <span className="ana-insight-icon ana-insight-red">
                    <Zap size={16} />
                  </span>
                  <p>
                    <small>当前峰值</small>
                    <b>{peak ? `${peak.name} · ${peak.waitMinutes} 分钟` : '暂无'}</b>
                  </p>
                </div>
                <div>
                  <span className="ana-insight-icon ana-insight-blue">
                    <Users size={16} />
                  </span>
                  <p>
                    <small>实时排队总量</small>
                    <b>{totalWaiting} 人</b>
                  </p>
                </div>
                <div>
                  <span className="ana-insight-icon ana-insight-amber">
                    <TrendingUp size={16} />
                  </span>
                  <p>
                    <small>预测峰值系数</small>
                    <b>
                      {peak ? Math.max(1, Number(peak.peakValleyFactor)).toFixed(2) : '—'}
                    </b>
                  </p>
                </div>
              </div>
            </>
          ) : (
            <div className="ana-empty">
              <Gauge size={34} />
              {loading ? '正在读取科室负荷…' : '暂无可用科室数据'}
            </div>
          )}
        </article>

        <article className="ana-panel ana-revenue-panel">
          <div className="ana-panel-head">
            <div>
              <span className="ana-section-icon ana-section-green">
                <WalletCards size={18} />
              </span>
              <div>
                <h2>近 7 日分类营收趋势</h2>
                <p>挂号、处方、检查三类已结算账单堆叠汇总</p>
              </div>
            </div>
          </div>
          {admin ? (
            <>
              <div className="ana-revenue-total">
                <small>近 7 日已结算收入</small>
                <strong>{money.format(revenueTotal)}</strong>
                <span>
                  <Sparkles size={14} />
                  数据随收费窗口实时汇总
                </span>
              </div>
              <RevenueChart data={revenue} />
            </>
          ) : (
            <div className="ana-locked">
              <span>
                <DatabaseZap size={28} />
              </span>
              <h3>管理员专属视图</h3>
              <p>医院经营营收明细仅向管理员角色开放，临床运营指标仍会实时刷新。</p>
            </div>
          )}
        </article>
      </section>

      <section className="ana-panel ana-department-panel">
        <div className="ana-panel-head">
          <div>
            <span className="ana-section-icon ana-section-violet">
              <HeartPulse size={18} />
            </span>
            <div>
              <h2>科室运行脉搏</h2>
              <p>按预计等待时间从高到低排列，负荷色带对应低、中、高拥堵等级</p>
            </div>
          </div>
          <span className="ana-refresh-note">30 秒自动更新</span>
        </div>
        {sortedCongestion.length > 0 ? (
          <div className="ana-department-grid">
            {sortedCongestion.map((item) => (
              <article className={`ana-department ana-level-${item.level}`} key={item.deptId}>
                <div className="ana-department-top">
                  <div>
                    <span className="ana-dept-code">{item.code}</span>
                    <h3>{item.name}</h3>
                  </div>
                  <span className={`ana-level ana-level-chip-${item.level}`}>
                    {levelLabel[item.level]}
                  </span>
                </div>
                <div className="ana-department-metrics">
                  <p>
                    <small>当前排队</small>
                    <b>{item.queue}</b>
                    <em>人</em>
                  </p>
                  <p>
                    <small>预计等待</small>
                    <b>{item.waitMinutes}</b>
                    <em>分钟</em>
                  </p>
                  <p>
                    <small>单人均耗</small>
                    <b>{item.avgServiceMinutes}</b>
                    <em>分钟</em>
                  </p>
                </div>
                <div className="ana-load">
                  <div>
                    <span>小时负荷率</span>
                    <b>{item.hourlyLoadPercent}%</b>
                  </div>
                  <div className="ana-load-track">
                    <i style={{ width: percentWidth(item.hourlyLoadPercent) }} />
                  </div>
                </div>
                <div className="ana-forecast">
                  {item.forecast.map((point) => (
                    <div key={point.hourOffset}>
                      <small>{point.label}</small>
                      <b>{point.predictedQueue} 人</b>
                      <span>{point.predictedLoadPercent}% 负荷</span>
                    </div>
                  ))}
                  <div className="ana-forecast-factor">
                    <small>峰谷系数</small>
                    <b>{Number(item.peakValleyFactor).toFixed(2)}</b>
                    <span>{item.deptType in typeLabel ? typeLabel[item.deptType] : '科室'}</span>
                  </div>
                </div>
              </article>
            ))}
          </div>
        ) : (
          <div className="ana-empty">
            <Stethoscope size={34} />
            {loading ? '正在读取科室运行数据…' : '暂无科室运行数据'}
          </div>
        )}
      </section>

      <footer className="ana-footnote">
        <ShieldAlert size={14} />
        所有指标均由本地数据库实时聚合，拥堵预测仅用于实训演示与运营辅助，不替代临床判断。
      </footer>

      {confirming && (
        <div
          className="ana-dialog-backdrop"
          role="presentation"
          onMouseDown={() => !resetting && setConfirming(false)}
        >
          <section
            className="ana-dialog"
            role="dialog"
            aria-modal="true"
            aria-labelledby="rush-hour-dialog-title"
            onMouseDown={(event) => event.stopPropagation()}
          >
            <button
              className="ana-dialog-close"
              aria-label="关闭确认窗口"
              onClick={() => setConfirming(false)}
              disabled={resetting}
            >
              <X size={18} />
            </button>
            <span className="ana-dialog-icon">
              <RotateCcw size={25} />
            </span>
            <h2 id="rush-hour-dialog-title">重置早高峰演示场景？</h2>
            <p>该操作会恢复答辩所需的排队、过敏、号源和库存状态，并保留已有业务记录。</p>
            <div className="ana-dialog-scenarios">
              <span>CT 室 18 人</span>
              <span>B 超 12 人</span>
              <span>心电图 1 人</span>
              <span>赵测试青霉素过敏</span>
              <span>3 号排班余 1 号</span>
              <span>布洛芬仅 3 盒</span>
            </div>
            <div className="ana-dialog-actions">
              <button
                className="ana-button ana-button-ghost"
                onClick={() => setConfirming(false)}
                disabled={resetting}
              >
                取消
              </button>
              <button
                className="ana-button ana-button-danger"
                onClick={() => void resetRushHour()}
                disabled={resetting}
              >
                {resetting ? <RefreshCw size={16} className="ana-spin" /> : <CheckCircle2 size={16} />}
                {resetting ? '正在重置…' : '确认恢复演示场景'}
              </button>
            </div>
          </section>
        </div>
      )}
    </div>
  )
}
