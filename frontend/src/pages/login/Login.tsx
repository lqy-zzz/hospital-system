import { useEffect, useState, type FormEvent } from 'react'
import {
  ArrowRight,
  Cross,
  Eye,
  EyeOff,
  Info,
  KeyRound,
  LockKeyhole,
  MapPin,
  Pill,
  ShieldCheck,
  Stethoscope,
  UserRound,
  UsersRound,
  WalletCards,
  Smartphone,
} from 'lucide-react'
import PatientSms from './PatientSms'
import { get, post, type Session, type User, type Role } from '../../api'
import campus from './campus.jpg'
import './login.css'

const accounts = [
  ['admin', '管理员', ShieldCheck, 'ADMIN'],
  ['dr_zhang', '医生', Stethoscope, 'DOCTOR'],
  ['cashier1', '收费员', WalletCards, 'CASHIER'],
  ['pharm1', '药师', Pill, 'PHARMACIST'],
  ['patient1', '患者', UsersRound, 'PATIENT'],
] as const
type Mode = 'login' | 'signup' | 'reset' | 'sms'

export default function Login({ onLogin }: { onLogin: (user: User) => void }) {
  const [mode, setMode] = useState<Mode>('login')
  const [role, setRole] = useState<Role>('PATIENT')
  const [username, setName] = useState('')
  const [password, setPassword] = useState('')
  const [visible, setVisible] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [options, setOptions] = useState<{
    patientSms: boolean
    patientSignupSms: boolean
    demoData: boolean
  } | null>(null)
  const sms = mode === 'sms'
  const phoneField = sms || mode === 'signup'
  const login = mode === 'login'
  const signup = mode === 'signup'
  const patient = role === 'PATIENT'
  const smsEnabled = signup ? options?.patientSignupSms : options?.patientSms

  useEffect(() => {
    get<NonNullable<typeof options>>('/auth/reset-options')
      .then(setOptions)
      .catch(() => setOptions(null))
    sessionStorage.removeItem('his.patientId')
    window.dispatchEvent(
      new CustomEvent('his:profile-change', { detail: { userId: null, patientId: null } }),
    )
  }, [])

  function switchTo(next: Mode, message = '') {
    setMode(next)
    setRole('PATIENT')
    setPassword('')
    setVisible(false)
    setError('')
    setNotice(message)
    if (options?.demoData && next === 'sms' && username === 'patient1') setName('13800000006')
    else if ((next === 'signup' || next === 'sms') && !/^1\d{10}$/.test(username)) setName('')
  }

  function forgot() {
    switchTo(options?.patientSms ? 'sms' : 'reset')
  }

  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (busy) return
    setError('')
    setNotice('')
    const form = new FormData(e.currentTarget)
    const account = username.trim()
    if (!account) return setError(phoneField ? '请填写手机号' : '请填写登录账号')
    if (phoneField && !/^1[3-9]\d{9}$/.test(account)) return setError('请填写 11 位手机号码')
    if (!login && password !== form.get('confirm')) return setError('两次密码不一致，请重新确认')
    if (!login && (password.length < 8 || !password.trim()))
      return setError('密码至少 8 个字符，不能全为空格')
    if (new TextEncoder().encode(password).length > 72)
      return setError('密码过长，请缩短到 72 字节以内')
    setBusy(true)
    try {
      if (signup) {
        const realName = String(form.get('realName')).trim()
        if (!realName) return setError('请填写姓名')
        const code = patient ? String(form.get('code') ?? '') : undefined
        if (patient && !/^\d{6}$/.test(code ?? '')) return setError('请输入 6 位短信验证码')
        await post('/auth/signup', { phone: account, password, realName, role, code })
        switchTo(
          'login',
          patient
            ? '注册成功，已创建个人档案。请用手机号和密码登录。'
            : '申请已提交。请联系管理员核对身份和科室，审核通过后即可登录。',
        )
        return
      }
      if (!login) {
        const code = String(form.get('code')).trim()
        if (sms) {
          if (!/^\d{6}$/.test(code)) return setError('请输入 6 位短信验证码')
          const result = await post<{ username: string }>('/auth/patient-sms/reset', {
            phone: account,
            code,
            password,
          })
          setName(result.username)
        } else {
          if (!code) return setError('请填写管理员提供的重置码')
          await post('/auth/reset-password', { username: account, code, password })
        }
        switchTo('login', '密码已重置，原登录会话已失效。请使用新密码登录。')
        return
      }
      const session = await post<Session>('/auth/login', { username: account, password })
      sessionStorage.setItem('his.token', session.token)
      const patientId = session.user.patientId
      if (patientId == null) sessionStorage.removeItem('his.patientId')
      else sessionStorage.setItem('his.patientId', String(patientId))
      window.dispatchEvent(
        new CustomEvent('his:profile-change', {
          detail: { userId: session.user.id, patientId, reason: 'login' },
        }),
      )
      if (session.user.role === 'CASHIER') history.replaceState({}, '', '/billing')
      onLogin(session.user)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="login">
      <header className="topbar">
        <div className="wordmark">
          <Cross size={21} strokeWidth={3} />
          东软云医院HIS <span>智慧门诊</span>
        </div>
        <div className="clinic">
          <MapPin size={17} />
          总院门诊部
        </div>
      </header>
      <img className="hospital" src={campus} alt="深圳大学总医院门诊楼与院区入口实景" />
      <a
        className="campus-credit"
        href="https://commons.wikimedia.org/wiki/File:深圳大学总医院2022.jpg"
        title="深圳大学总医院 · Iswzo · CC BY-SA 4.0（查看图片来源与许可）"
        aria-label="深圳大学总医院照片来源和许可，Iswzo，CC BY-SA 4.0"
        target="_blank"
        rel="noopener noreferrer"
      >
        <Info size={16} />
      </a>
      <div className="access-wrap">
        <div className="access-panel">
          <form key={mode} className="access-form" onSubmit={submit}>
            <fieldset disabled={busy}>
              <div className="access-title">
                <h1>{login ? '账号登录' : signup ? '注册账号' : '重置密码'}</h1>
                <button
                  className="access-link"
                  type="button"
                  onClick={() => switchTo(login ? 'signup' : 'login')}
                >
                  {login ? '注册账号' : '返回登录'}
                </button>
              </div>
              {signup && (
                <>
                  <label htmlFor="role">注册身份</label>
                  <select
                    id="role"
                    value={role}
                    onChange={(e) => {
                      setRole(e.target.value as Role)
                      setError('')
                    }}
                  >
                    <option value="PATIENT">患者</option>
                    <option value="TECH">医技人员</option>
                    {accounts.slice(1, 4).map(([id, name, , key]) => (
                      <option key={id} value={key}>
                        {name}
                      </option>
                    ))}
                  </select>
                  <p className="access-help">
                    {patient
                      ? '注册后自动新建个人档案，不会关联已有病历。'
                      : '提交后由管理员核对身份并分配科室，通过后才可登录。'}
                  </p>
                  <label htmlFor="realName">姓名</label>
                  <div className="access-field">
                    <UserRound />
                    <input
                      id="realName"
                      name="realName"
                      required
                      autoComplete="off"
                      maxLength={50}
                      placeholder="请输入姓名"
                    />
                  </div>
                </>
              )}
              {smsEnabled && (sms || mode === 'reset') && (
                <div className="reset-modes" role="group" aria-label="密码找回方式">
                  <button
                    type="button"
                    aria-pressed={sms}
                    onClick={() => {
                      if (!sms) switchTo('sms')
                    }}
                  >
                    手机号验证码
                  </button>
                  <button
                    type="button"
                    aria-pressed={!sms}
                    onClick={() => {
                      if (sms) switchTo('reset')
                    }}
                  >
                    管理员重置码
                  </button>
                </div>
              )}
              {sms && (
                <p className="access-help reset-help">
                  患者和已审核员工可用绑定手机号找回。模拟验证码仅在本页显示。团队入口请使用最近注册或登录该账号的浏览器。管理员账号请联系系统维护人员。
                </p>
              )}
              {mode === 'reset' && (
                <p className="access-help reset-help">
                  请先联系管理员核验身份，领取 15
                  分钟内有效的一次性重置码。管理员账号请联系系统维护人员。
                </p>
              )}
              <label htmlFor="username">
                {sms ? '注册手机号' : signup ? '手机号' : '登录账号'}
              </label>
              <div className="access-field">
                {phoneField ? <Smartphone /> : <UserRound />}
                <input
                  id="username"
                  autoComplete="username"
                  required
                  type={phoneField ? 'tel' : 'text'}
                  maxLength={phoneField ? 11 : 50}
                  placeholder={
                    sms
                      ? '请输入患者账号绑定的手机号'
                      : signup
                        ? '11 位演示手机号，作为登录账号'
                        : '注册手机号或原有账号'
                  }
                  value={username}
                  onChange={(e) => {
                    setName(e.target.value)
                    setError('')
                  }}
                />
              </div>
              {signup &&
                patient &&
                (smsEnabled ? (
                  <p className="access-help">模拟验证码显示在本页，手机不会收到短信。</p>
                ) : (
                  <p role="alert">当前服务未开启注册短信验证，暂时无法注册患者账号。</p>
                ))}
              {(sms || (signup && patient && smsEnabled)) && (
                <PatientSms
                  key={username}
                  purpose={signup ? 'signup' : 'reset'}
                  phone={username}
                  lock={setBusy}
                  fail={setError}
                />
              )}
              {mode === 'reset' && (
                <>
                  <label htmlFor="code">重置码</label>
                  <div className="access-field">
                    <KeyRound />
                    <input
                      id="code"
                      name="code"
                      maxLength={64}
                      placeholder="粘贴管理员提供的重置码"
                      required
                      autoComplete="one-time-code"
                    />
                  </div>
                </>
              )}
              <div className="password-line">
                <label htmlFor="password">{login ? '密码' : signup ? '设置密码' : '新密码'}</label>
                {login && (
                  <button className="access-link" type="button" onClick={forgot}>
                    忘记密码？
                  </button>
                )}
              </div>
              <div className="access-field">
                <LockKeyhole />
                <input
                  type={visible ? 'text' : 'password'}
                  required
                  autoComplete={login ? 'current-password' : 'new-password'}
                  id="password"
                  placeholder={login ? '请输入密码' : '至少 8 个字符'}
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
              {!login && (
                <>
                  <label htmlFor="confirm">确认密码</label>
                  <div className="access-field">
                    <LockKeyhole />
                    <input
                      id="confirm"
                      name="confirm"
                      type={visible ? 'text' : 'password'}
                      autoComplete="new-password"
                      required
                      placeholder="请再次输入密码"
                    />
                  </div>
                </>
              )}
              {error && <p role="alert">{error}</p>}
              {notice && <p role="status">{notice}</p>}
              <button className="primary" type="submit" disabled={signup && patient && !smsEnabled}>
                {busy
                  ? '正在提交…'
                  : login
                    ? '登录系统'
                    : signup
                      ? patient
                        ? '完成注册'
                        : '提交员工申请'
                      : '确认重置密码'}
                <ArrowRight size={18} />
              </button>
              {login && options?.demoData && (
                <section className="demo-roles">
                  <p>
                    演示账号<span>选择角色自动填入</span>
                  </p>
                  <div>
                    {accounts.map(([id, name, Icon]) => (
                      <button
                        type="button"
                        key={id}
                        aria-pressed={username === id}
                        onClick={() => {
                          switchTo('login')
                          setName(id)
                          setPassword('123456')
                        }}
                      >
                        <Icon size={19} />
                        {name}
                      </button>
                    ))}
                  </div>
                </section>
              )}
            </fieldset>
          </form>
        </div>
      </div>
    </main>
  )
}
