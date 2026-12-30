import { useState } from 'react'
import { post } from '../api'
export function ExamActions({
  id,
  date,
  refresh,
  refund,
}: {
  id: number
  date?: string
  refresh: () => Promise<void>
  refund?: number | null
}) {
  const [busy, setBusy] = useState(false),
    [notice, show] = useState(''),
    [error, fail] = useState('')
  async function change(value?: string) {
    const reason = value
      ? ''
      : prompt(
          '确认退还本单全部未开始项目的费用 ¥' +
            refund?.toFixed(2) +
            '？已完成的检查和报告将保留。请填写退款原因。',
        )?.trim()
    if (!value && !reason) return
    if (value && !confirm('确认将本单所有尚未开始的检查改约至 ' + value + '？')) return
    setBusy(true)
    fail('')
    show('')
    try {
      await post(
        '/scheduling/orders/' + id + (value ? '/reschedule' : '/refund'),
        value ? { date: value } : { reason, expectedAmount: refund },
      )
      show(value ? '已改约至 ' + value : '已退费')
    } catch (e) {
      fail((e as Error).message)
    } finally {
      await refresh()
      setBusy(false)
    }
  }
  const today = new Date()
  const local = (offset: number) =>
    new Date(Date.UTC(today.getFullYear(), today.getMonth(), today.getDate() + offset))
      .toISOString()
      .slice(0, 10)
  return (
    <div className="my-2">
      {date && <p>预约日期 {date}</p>}
      <form
        className="actions"
        onSubmit={(e) => {
          e.preventDefault()
          void change(String(new FormData(e.currentTarget).get('date')))
        }}
      >
        <input
          className="entry"
          style={{ width: 165 }}
          type="date"
          name="date"
          aria-label="改约日期"
          min={local(0)}
          max={local(30)}
          required
        />
        <button className="outline-btn" disabled={busy}>
          改约未检项目
        </button>
        {refund != null && (
          <button
            type="button"
            disabled={busy}
            className="textlink delete-account"
            onClick={() => void change()}
          >
            退费 ¥{refund.toFixed(2)}
          </button>
        )}
      </form>
      {notice && <p role="status">{notice}</p>}
      {error && <p role="alert">{error}</p>}
    </div>
  )
}
