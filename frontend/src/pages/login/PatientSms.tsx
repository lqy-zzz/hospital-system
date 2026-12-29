import { useEffect, useState } from 'react'
import { MessageSquareText } from 'lucide-react'
import { ApiError, post } from '../../api'

type Message = { demoCode: string; expiresInSeconds: number; resendAfterSeconds: number }

export default function PatientSms({
  phone,
  purpose,
  lock,
  fail,
}: {
  phone: string
  purpose: 'signup' | 'reset'
  lock: (busy: boolean) => void
  fail: (error: string) => void
}) {
  const [message, setMessage] = useState<Message | null>(null)
  const [code, setCode] = useState('')
  const [retryAt, setRetryAt] = useState(0)
  const [seconds, setSeconds] = useState(0)

  useEffect(() => {
    if (!retryAt) return
    function tick() {
      const left = Math.max(0, Math.ceil((retryAt - Date.now()) / 1000))
      setSeconds(left)
      if (!left) setRetryAt(0)
    }
    tick()
    const timer = window.setInterval(tick, 1000)
    return () => window.clearInterval(timer)
  }, [retryAt])

  useEffect(() => {
    if (!message) return
    const timer = window.setTimeout(() => {
      setMessage(null)
      setCode('')
      fail('验证码已过期，请重新获取')
    }, message.expiresInSeconds * 1000)
    return () => window.clearTimeout(timer)
  }, [message, fail])

  async function send() {
    if (!/^1[3-9]\d{9}$/.test(phone)) return fail('请输入 11 位手机号')
    lock(true)
    fail('')
    try {
      const path = purpose === 'signup' ? '/auth/patient-sms/signup' : '/auth/patient-sms'
      const data = await post<Message>(path, { phone })
      setCode('')
      setMessage(data)
      setRetryAt(Date.now() + data.resendAfterSeconds * 1000)
    } catch (err) {
      if (err instanceof ApiError && err.code === 429 && typeof err.data === 'number') {
        setRetryAt(Date.now() + err.data * 1000)
      }
      fail((err as Error).message)
    } finally {
      lock(false)
    }
  }

  return (
    <>
      <label htmlFor="code">短信验证码</label>
      <div className="sms-line">
        <div className="access-field">
          <MessageSquareText />
          <input
            id="code"
            name="code"
            inputMode="numeric"
            autoComplete="one-time-code"
            placeholder="6 位验证码"
            maxLength={6}
            required
            value={code}
            onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))}
          />
        </div>
        <button type="button" className="sms-send" disabled={seconds > 0} onClick={send}>
          {seconds ? seconds + ' 秒后重发' : message ? '重新获取' : '获取验证码'}
        </button>
      </div>
      {message && (
        <div className="sms-message" role="status">
          <span>模拟短信 · 尾号 {phone.slice(-4)}</span>
          <strong>{message.demoCode}</strong>
          <span>{message.expiresInSeconds / 60} 分钟内有效</span>
        </div>
      )}
    </>
  )
}
