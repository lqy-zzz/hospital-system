import PatientAlerts from '../pages/PatientAlerts'
import { Component, useEffect, useRef, useState, lazy, Suspense, type ReactNode } from 'react'
import {
  ArrowLeft,
  ChartNoAxesCombined,
  ContactRound,
  CalendarDays,
  LogOut,
  Menu,
  Pill,
  Route,
  ShieldPlus,
  Stethoscope,
  WalletCards,
  X,
  Grid3X3,
  MapPin,
  Search,
  UserPlus,
  Settings,
  ChevronDown,
  UserRound,
  Cross,
} from 'lucide-react'
import { get, type User } from '../api'
import { go, sections, duty } from './navigation'
import { Administration, Finder, DutySelect, roles } from './Console'
import Patient from '../pages/patient'
import Registration from '../pages/registration'
import Doctor from '../pages/doctor'
import Billing from '../pages/billing'
import Pharmacy from '../pages/pharmacy'
const Chart = lazy(() => import('../pages/doctor/Chart'))
const Analytics = lazy(() => import('../pages/analytics'))
const Scheduling = lazy(() => import('../pages/scheduling'))
const Audit = lazy(() => import('../pages/audit'))
const Tech = lazy(() => import('../pages/Tech'))
const Journey = lazy(() => import('../pages/Journey'))
const Review = lazy(() => import('../pages/Review'))
const menu = [
  { path: '/tech', name: '医技工作台', icon: Stethoscope, page: Tech, roles: ['TECH'] },
  { path: '/queue', name: '门诊服务队列', icon: Stethoscope, page: Doctor, roles: ['DOCTOR'] },
  {
    path: '/registration',
    name: '挂号与排班',
    icon: CalendarDays,
    page: Registration,
    roles: ['ADMIN', 'PATIENT', 'CASHIER'],
  },
  {
    path: '/journey',
    name: '我的就诊',
    icon: Stethoscope,
    page: Journey,
    roles: ['PATIENT'],
  },
  {
    path: '/patients',
    name: '患者名录',
    icon: ContactRound,
    page: Patient,
    roles: ['ADMIN', 'PATIENT', 'DOCTOR', 'CASHIER'],
  },
  {
    path: '/scheduling',
    name: '检查调度',
    icon: Route,
    page: Scheduling,
    roles: Object.keys(roles).filter((r) => r !== 'TECH'),
  },
  {
    path: '/audit',
    name: '处方审方',
    icon: ShieldPlus,
    page: Audit,
    roles: ['ADMIN', 'DOCTOR', 'PHARMACIST'],
  },
  {
    path: '/billing',
    name: '收费结算',
    icon: WalletCards,
    page: Billing,
    roles: ['ADMIN', 'CASHIER', 'PATIENT'],
  },
  {
    path: '/pharmacy',
    name: '药房发药',
    icon: Pill,
    page: Pharmacy,
    roles: ['ADMIN', 'PHARMACIST'],
  },
  {
    path: '/analytics',
    name: '运营指挥台',
    icon: ChartNoAxesCombined,
    page: Analytics,
    roles: ['ADMIN', 'DOCTOR'],
  },
  { path: '/admin', name: '系统管理', icon: Settings, page: Administration, roles: ['ADMIN'] },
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
  const [path, locate] = useState(location.pathname),
    [section, choose] = useState(0),
    [open, expand] = useState(false),
    [popup, show] = useState('')
  const [me, identify] = useState(user),
    [clinics, setClinics] = useState<
      { id: number; name: string; deptType: string; enabled: boolean }[]
    >([]),
    [clinic, change] = useState(0)
  const dialog = useRef<HTMLDialogElement>(null)
  const visible = menu.filter((m) => m.roles.includes(user.role))
  const home =
    visible.find(
      (m) =>
        m.path ===
        {
          TECH: '/tech',
          PHARMACIST: '/pharmacy',
          ADMIN: '/analytics',
          PATIENT: '/registration',
          DOCTOR: '/queue',
          CASHIER: '/billing',
        }[user.role],
    ) ?? visible[0]
  const active = visible.find((m) => m.path === path) ?? home
  const Page = active.page
  const staff = ['ADMIN', 'DOCTOR', 'CASHIER'].includes(user.role)
  const patientId = Number(path.match(/^\/patients\/(\d+)\/chart$/)?.[1])
  const allowed =
    ['ADMIN', 'DOCTOR'].includes(user.role) ||
    (user.role === 'PATIENT' && user.patientId === patientId)
  const inChart = !!patientId && allowed
  const tech = user.role === 'TECH'
  const doctor = user.role === 'DOCTOR'
  function reload() {
    show('')
    get<User>('/auth/me')
      .then(identify)
      .catch(() => {})
    window.dispatchEvent(new Event('his:duty'))
  }
  useEffect(() => {
    function navigate() {
      locate(location.pathname)
      expand(false)
      show('')
      choose(0)
      window.scrollTo(0, 0)
    }
    let revision = 0
    function refreshClinics() {
      const request = ++revision
      get<typeof clinics>('/departments')
        .then((rows) => {
          if (request === revision) {
            const active = rows.filter(
              (r) =>
                (r.enabled || ((doctor || tech) && r.id === me.deptId)) &&
                r.deptType === (tech ? 'EXAM' : 'OUTPATIENT'),
            )
            setClinics(active)
            change((id) => (active.some((c) => c.id === id) ? id : 0))
          }
        })
        .catch(() => {
          if (request === revision) setClinics([])
        })
    }
    window.addEventListener('popstate', navigate)
    window.addEventListener('his:departments', refreshClinics)
    refreshClinics()
    return () => {
      revision++
      window.removeEventListener('popstate', navigate)
      window.removeEventListener('his:departments', refreshClinics)
    }
  }, [])
  useEffect(() => {
    if (popup) dialog.current?.showModal()
    else dialog.current?.close()
  }, [popup])
  const nav = visible.map((m) => (
    <button
      key={m.path}
      aria-current={!inChart && m === active ? 'page' : undefined}
      onClick={() => go(m.path)}
    >
      <m.icon size={18} />
      {m.path === '/patients' && user.role === 'PATIENT'
        ? '我的档案'
        : m.path === '/billing' && user.role === 'PATIENT'
          ? '我的缴费'
          : m.name}
    </button>
  ))
  return (
    <div className="o3">
      <div className="topbar">
        <button aria-label="导航" className="hamburger" onClick={() => expand(!open)}>
          <Menu />
        </button>
        <button className="wordmark" onClick={() => go(home.path)}>
          <Cross size={21} strokeWidth={3} /> SmartHIS <span>智慧门诊</span>
        </button>
        {doctor || tech ? (
          <div className="clinic" aria-label="本人所属科室">
            <MapPin size={17} />
            <span>
              总院门诊部 · {clinics.find((c) => c.id === me.deptId)?.name ?? '未分配科室'}
            </span>
          </div>
        ) : (
          <button className="clinic" aria-label="切换院区与诊室" onClick={() => show('clinic')}>
            <MapPin size={17} />
            <span>总院门诊部 · {clinics.find((c) => c.id === clinic)?.name ?? '全部诊室'}</span>
            <ChevronDown size={14} />
          </button>
        )}
        <div className="grow" />
        {staff && (
          <>
            <button title="全局患者快搜" onClick={() => show('search')}>
              <Search />
            </button>
            <button title="快速建档" onClick={() => go('/patients/new')}>
              <UserPlus />
            </button>
          </>
        )}
        <button title="当前用户" onClick={() => show('account')}>
          <UserRound />
          <span>
            {me.realName}
            {doctor ? ' · ' + duty[me.onDutyStatus] : ''}
          </span>
          <ChevronDown size={14} />
        </button>
        <button title="切换应用" onClick={() => show('apps')}>
          <Grid3X3 />
        </button>
      </div>
      {open && <button className="veil" aria-label="关闭导航" onClick={() => expand(false)} />}
      <div className={'rail ' + (open ? 'reveal' : '')}>
        <nav>
          {inChart ? (
            <>
              <button className="return" onClick={() => go(doctor ? '/queue' : '/patients')}>
                <ArrowLeft size={16} />
                {doctor ? '返回服务队列' : '返回患者档案'}
              </button>
              {sections.map(([label, Icon], i) => (
                <button
                  key={label}
                  aria-current={section === i ? 'page' : undefined}
                  onClick={() => {
                    choose(i)
                    expand(false)
                    window.scrollTo(0, 0)
                  }}
                >
                  <Icon size={18} />
                  {label}
                </button>
              ))}
            </>
          ) : (
            nav
          )}
        </nav>
      </div>
      <main className="o3-main">
        {me.role === 'PATIENT' && <PatientAlerts key={me.id} />}
        <PageBoundary key={path}>
          <Suspense fallback={<p>正在加载…</p>}>
            {patientId && !allowed ? (
              <p role="alert">无权查看此档案</p>
            ) : inChart ? (
              <Chart user={me} id={patientId} section={section} choose={choose} />
            ) : (
              <div className="content">
                {active.path === '/audit' && user.role === 'PHARMACIST' ? (
                  <Review />
                ) : path === '/patients/new' && staff ? (
                  <Patient user={user} creating />
                ) : active.path === '/registration' ? (
                  <Registration key={clinic} clinic={clinic} user={me} />
                ) : active.path === '/queue' ? (
                  <Doctor user={me} clinic={clinic} identify={identify} />
                ) : (
                  <Page user={me} />
                )}
              </div>
            )}
          </Suspense>
        </PageBoundary>
      </main>
      <dialog
        ref={dialog}
        className={'overlay ' + popup}
        onCancel={() => show('')}
        onClick={(e) => {
          if (e.target === dialog.current) show('')
        }}
      >
        <div>
          <button className="dismiss" aria-label="关闭" onClick={() => show('')}>
            <X size={18} />
          </button>
          {popup === 'apps' && (
            <>
              <h2>切换应用</h2>
              <div className="apps-grid">{nav}</div>
            </>
          )}
          {popup === 'search' && <Finder exact={doctor} cashier={user.role === 'CASHIER'} />}
          {popup === 'account' && (
            <>
              <h2>
                {user.realName} · {roles[user.role]}
              </h2>
              {doctor && <DutySelect refresh={reload} />}
              <button
                onClick={() => {
                  history.replaceState({}, '', '/')
                  logout()
                }}
              >
                <LogOut size={17} />
                退出登录
              </button>
            </>
          )}
          {!doctor && !tech && popup === 'clinic' && (
            <>
              <h2>总院门诊部</h2>
              <p>选择当前工作诊室，医生队列仅显示本人排班。</p>
              {[{ id: 0, name: '全部诊室' }, ...clinics].map((c) => (
                <button
                  key={c.id}
                  aria-pressed={clinic === c.id}
                  onClick={() => {
                    change(c.id)
                    show('')
                  }}
                >
                  {c.name}
                </button>
              ))}
            </>
          )}
        </div>
      </dialog>
    </div>
  )
}
