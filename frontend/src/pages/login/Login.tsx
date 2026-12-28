import { useEffect, useState, type FormEvent } from 'react'
import {
  ArrowRight,
  Eye,
  EyeOff,
  LockKeyhole,
  Pill,
  ShieldCheck,
  Stethoscope,
  UserRound,
  UsersRound,
  WalletCards,
} from 'lucide-react'
import { post, type Session, type User } from '../../api'
import { Brand } from '../../layouts/Brand'
import Hospital from './Hospital'

const accounts = [
  ['admin', '管理员', ShieldCheck],
  ['dr_zhang', '医生', Stethoscope],
  ['cashier1', '收费员', WalletCards],
  ['pharm1', '药师', Pill],
  ['patient1', '患者', UsersRound],
] as const
export default function Login({ onLogin }: { onLogin: (user: User) => void }) {
  const [username, setName] = useState('admin')
  const [password, setPassword] = useState('123456')
  const [visible, setVisible] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  // 返回登录页说明旧会话已结束，清除上一账号的档案绑定，避免挂号页沿用旧数据。
  useEffect(() => {
    sessionStorage.removeItem('his.patientId')
    window.dispatchEvent(
      new CustomEvent('his:profile-change', { detail: { userId: null, patientId: null } }),
    )
  }, [])
  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError('')
    try {
      const session = await post<Session>('/auth/login', { username, password })
      sessionStorage.setItem('his.token', session.token)
      const patientId = session.user.patientId
      if (patientId == null) sessionStorage.removeItem('his.patientId')
      else sessionStorage.setItem('his.patientId', String(patientId))
      window.dispatchEvent(
        new CustomEvent('his:profile-change', {
          detail: { userId: session.user.id, patientId, reason: 'login' },
        }),
      )
      onLogin(session.user)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }
  return (
    <main className="login">
      <section className="cover">
        <Brand />
        <div className="intro">
          <h1>智慧门诊系统</h1>
          <p>从接诊到发药，连接每一次门诊服务</p>
        </div>
        <Hospital />
      </section>
      <section className="gate">
        <form onSubmit={submit}>
          <div className="small-brand">
            <Brand />
          </div>
          <h2>欢迎登录</h2>
          <p className="muted">选择演示角色自动填入账号，或使用个人账号登录</p>
          <div className="accounts">
            {accounts.map(([id, name, Icon]) => (
              <button
                type="button"
                key={id}
                aria-pressed={username === id}
                onClick={() => {
                  setName(id)
                  setPassword('123456')
                  setError('')
                  setVisible(false)
                }}
              >
                <Icon size={23} />
                {name}
              </button>
            ))}
          </div>
          <label htmlFor="username">登录账号</label>
          <div className="field">
            <UserRound />
            <input
              autoComplete="username"
              id="username"
              required
              value={username}
              onChange={(e) => setName(e.target.value)}
            />
          </div>
          <label htmlFor="password">密码</label>
          <div className="field">
            <LockKeyhole />
            <input
              type={visible ? 'text' : 'password'}
              required
              autoComplete="current-password"
              id="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
            <button
              type="button"
              aria-label={visible ? '隐藏密码' : '显示密码'}
              onClick={() => setVisible(!visible)}
            >
              {visible ? <EyeOff /> : <Eye />}
            </button>
          </div>
          {error && <div role="alert">{error}</div>}
          <button className="primary enter" disabled={busy}>
            {busy ? '登录中…' : '登录系统'}
            <ArrowRight size={18} />
          </button>
          <p className="footnote">
            <ShieldCheck size={16} />
            仅供本地实训演示，请勿录入真实患者信息
          </p>
        </form>
      </section>
    </main>
  )
}
