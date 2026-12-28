import { Component, useState, lazy, Suspense, type ReactNode } from 'react'
import {
  CalendarDays,
  ChartNoAxesCombined,
  ChevronRight,
  ClipboardPlus,
  ContactRound,
  Hospital,
  LogOut,
  Menu,
  Pill,
  Route,
  ShieldPlus,
  Stethoscope,
  WalletCards,
  X,
} from 'lucide-react'
import { Brand } from './Brand'
import type { User, Role } from '../api'
import Patient from '../pages/patient'
import Registration from '../pages/registration'
import Doctor from '../pages/doctor'
import Billing from '../pages/billing'
import Pharmacy from '../pages/pharmacy'

const Analytics = lazy(() => import('../pages/analytics'))
const Scheduling = lazy(() => import('../pages/scheduling'))
const Audit = lazy(() => import('../pages/audit'))
const roles: Record<Role, string> = {
  ADMIN: '管理员',
  DOCTOR: '医生',
  PATIENT: '患者',
  CASHIER: '收费员',
  PHARMACIST: '药师',
}
const menu = [
  { name: '检查调度', icon: Route, page: Scheduling, roles: Object.keys(roles) },
  { name: '处方审方', icon: ShieldPlus, page: Audit, roles: ['ADMIN', 'DOCTOR', 'PHARMACIST'] },
  {
    name: '患者档案',
    icon: ContactRound,
    page: Patient,
    roles: ['ADMIN', 'PATIENT', 'DOCTOR', 'CASHIER'],
  },
  { name: '挂号大厅', icon: ClipboardPlus, page: Registration, roles: ['ADMIN', 'PATIENT', 'CASHIER'] },
  { name: '医生工作站', icon: Stethoscope, page: Doctor, roles: ['DOCTOR'] },
  { name: '收费结算', icon: WalletCards, page: Billing, roles: ['ADMIN', 'CASHIER', 'PATIENT'] },
  { name: '药房管理', icon: Pill, page: Pharmacy, roles: ['ADMIN', 'PHARMACIST'] },
  { name: '运营看板', icon: ChartNoAxesCombined, page: Analytics, roles: ['ADMIN', 'DOCTOR'] },
]

// 分包加载失败时保留导航与退出入口，切换菜单后重置当前页的错误状态。
class PageBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false }

  static getDerivedStateFromError() {
    return { failed: true }
  }

  render() {
    if (!this.state.failed) return this.props.children
    return (
      <section className="panel">
        <p role="alert">当前页面加载失败，请检查网络并刷新，或切换到其他页面。</p>
        <button className="outline-btn mt-4" onClick={() => window.location.reload()}>
          刷新页面
        </button>
      </section>
    )
  }
}

export default function Shell({ user, logout }: { user: User; logout: () => void }) {
  const [active, select] = useState(menu[0])
  const [open, expand] = useState(false)
  const Page = active.page
  const visible = menu.filter((m) => m.roles.includes(user.role))
  return (
    <div className="shell">
      {open && <button className="backdrop" aria-label="关闭导航" onClick={() => expand(false)} />}
      <aside className={open ? 'open' : ''}>
        <Brand />
        {['智能辅助', '门诊业务'].map((group, i) => (
          <nav key={group}>
            <h3>{group}</h3>
            {visible
              .filter((m) => Number(menu.indexOf(m) > 1) === i)
              .map((m) => (
                <button
                  key={m.name}
                  aria-current={m === active ? 'page' : undefined}
                  onClick={() => {
                    select(m)
                    expand(false)
                  }}
                >
                  <m.icon size={19} />
                  {m.name}
                </button>
              ))}
          </nav>
        ))}
        <div className="mt-auto p-3 text-sm text-slate-500 flex gap-2 items-center">
          <Hospital size={18} />
          本地实训演示
        </div>
      </aside>
      <div className="workspace">
        <header>
          <button className="nav-open" aria-label="导航" onClick={() => expand(!open)}>
            {open ? <X /> : <Menu />}
          </button>
          <div className="breadcrumb">
            智慧门诊 <ChevronRight size={15} />
            <b>{active.name}</b>
          </div>
          <div className="date">
            <CalendarDays size={16} />
            {new Date().toLocaleDateString('zh-CN', { dateStyle: 'full' })}
          </div>
          <span className="avatar">{user.realName[0]}</span>
          <div className="who">
            <b>{user.realName}</b>
            <small>{roles[user.role]}</small>
          </div>
          <button title="退出登录" aria-label="退出登录" onClick={logout}>
            <LogOut size={19} />
          </button>
        </header>
        <main className="content">
          <PageBoundary key={active.name}>
            <Suspense fallback={<p>正在加载…</p>}>
              <Page user={user} />
            </Suspense>
          </PageBoundary>
        </main>
      </div>
    </div>
  )
}
