import { ExamActions } from '../ExamActions'
import { useRef, useEffect, useState } from 'react'
import { get, post, type User } from '../../api'

type Bill = {
  bizId: number
  orderStatus?: string
  appointmentDate?: string
  refundAmount?: number
  refundable?: number | null
  id: number
  billNo: string
  regId: number
  patientId: number
  bizType: 'REG' | 'RX' | 'EXAM'
  amount: number
  status: string
  paidAt: string
}
type Summary = { records: Bill[]; todayTotal: number }
const labels = { REG: '挂号费', RX: '处方费', EXAM: '检查费' }
const money = (amount: number) => '¥' + Number(amount).toFixed(2)

export default function Billing({
  user,
  clinic = 0,
  scopeName,
}: {
  user: User
  clinic?: number
  scopeName?: string
}) {
  const staff = user.role === 'ADMIN' || user.role === 'CASHIER'
  const filter = staff && clinic ? '?deptId=' + clinic : ''
  const [bills, setBills] = useState<Bill[]>([])
  const [summary, setSummary] = useState<Summary>()
  const [regFilter, setRegFilter] = useState('')
  const visible = bills.filter((bill) => !regFilter || bill.regId === Number(regFilter))
  const [method, setMethod] = useState('MOCK_CASH')
  const [busy, setBusy] = useState(true)
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')

  const version = useRef(0)
  async function refresh(quiet = false) {
    const n = ++version.current
    if (!quiet) setBusy(true)
    try {
      const [pending, history] = await Promise.all([
        get<Bill[]>('/billing/pending' + filter),
        staff ? get<Summary>('/billing/records' + filter) : undefined,
      ])
      if (n !== version.current) return
      setBills(pending)
      setSummary(history)
    } catch (e) {
      if (n !== version.current || quiet) return
      setError((prior) => [prior, (e as Error).message].filter(Boolean).join('。'))
      setBills([])
      setSummary(undefined)
    } finally {
      if (!quiet) setBusy(false)
    }
  }
  useEffect(() => {
    if (busy) return
    const sync = () => {
      if (!document.hidden) void refresh(true)
    }
    const timer = setInterval(sync, 10000)
    window.addEventListener('focus', sync)
    return () => {
      clearInterval(timer)
      window.removeEventListener('focus', sync)
    }
  }, [busy, filter])
  useEffect(() => {
    void refresh()
    return () => {
      version.current++
    }
  }, [staff, filter])

  async function pay(bill: Bill) {
    if (!window.confirm('确认支付' + labels[bill.bizType] + ' ' + money(bill.amount) + '？')) return
    setBusy(true)
    setNotice('')
    setError('')
    try {
      await post('/billing/' + bill.id + '/pay', { payMethod: method })
      setNotice(bill.billNo + ' 已缴费')
    } catch (e) {
      setError((e as Error).message)
    }
    await refresh()
  }
  return (
    <>
      <div className="pagehead">
        <h1>{staff ? '收费结算' : '我的缴费'}</h1>
        <button
          className="outline-btn"
          disabled={busy}
          onClick={() => {
            setError('')
            void refresh()
          }}
        >
          刷新账单
        </button>
      </div>
      {staff && (
        <p className="hint mb-3">
          收费范围 · <strong>{scopeName}</strong>　按挂号所属门诊统计挂号费、检查费和处方费
        </p>
      )}
      <div className="metrics compact">
        <div>
          待缴账单<strong>{bills.length}</strong>笔
        </div>
        <div>
          待缴金额
          <strong>
            {money(bills.reduce((sum, b) => sum + Math.round(b.amount * 100), 0) / 100)}
          </strong>
        </div>
        {summary && (
          <div>
            今日实收<strong>{money(summary.todayTotal)}</strong>
          </div>
        )}
      </div>
      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
      <section className="panel space-y-3">
        <h2>{staff ? '待缴账单' : '我的待缴账单'}</h2>
        <label className="field block">
          按挂号编号 筛选{' '}
          <input
            type="number"
            min="1"
            placeholder="全部挂号"
            value={regFilter}
            onChange={(e) => setRegFilter(e.target.value)}
          />
        </label>
        <label>
          模拟支付方式{' '}
          <select disabled={busy} value={method} onChange={(e) => setMethod(e.target.value)}>
            <option value="MOCK_CASH">现金</option>
            <option value="MOCK_WECHAT">微信</option>
            <option value="MOCK_ALIPAY">支付宝</option>
          </select>
        </label>
        {busy && <p>正在更新账单…</p>}
        {!busy && !error && !visible.length && <p>暂无待缴账单</p>}
        {visible.map((bill) => (
          <div className="flex flex-wrap items-center gap-3 border-t py-3" key={bill.id}>
            <b>{labels[bill.bizType]}</b>
            <span>{bill.billNo}</span>
            <span>挂号 #{bill.regId}</span>
            {staff && <span>患者 #{bill.patientId}</span>}
            <strong>{money(bill.amount)}</strong>
            <button className="outline-btn ml-auto" disabled={busy} onClick={() => pay(bill)}>
              缴费
            </button>
          </div>
        ))}
      </section>
      {staff && summary && (
        <section className="panel mt-5 space-y-3">
          <h2>收款记录</h2>
          <p>
            今日实收 <strong>{money(summary.todayTotal)}</strong>
          </p>
          {summary.records.length === 0 && <p>暂无收款记录</p>}
          <div className="scroll-table">
            <table className="clinical-table">
              <thead>
                <tr>
                  {['费用类别', '单据编号', '金额', '收款状态', '收款时间'].map((v) => (
                    <th key={v}>{v}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {summary.records.map((bill) => (
                  <tr key={bill.id}>
                    <td>{labels[bill.bizType]}</td>
                    <td>
                      {bill.billNo} · 挂号 #{bill.regId}
                      {bill.bizType === 'EXAM' &&
                        bill.status === 'PAID' &&
                        bill.orderStatus === 'SCHEDULED' && (
                          <ExamActions
                            id={bill.bizId}
                            date={bill.appointmentDate}
                            refund={bill.refundable}
                            refresh={refresh}
                          />
                        )}
                      {bill.refundAmount != null && <p>已退 {money(bill.refundAmount)}</p>}
                    </td>
                    <td>{money(bill.amount)}</td>
                    <td>
                      <span className={bill.status === 'REFUNDED' ? 'badge amber' : 'badge NORMAL'}>
                        {bill.status === 'REFUNDED' ? '已退款' : '已收款'}
                      </span>
                    </td>
                    <td>{bill.paidAt?.replace('T', ' ')}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}
    </>
  )
}
