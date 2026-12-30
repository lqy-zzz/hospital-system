import { useState } from 'react'
import { go } from '../layouts/navigation'
import { useFlow, stamp } from './flow'
type Review = {
  context: {
    patientName: string
    patientNo: string
    allergyTags?: string
    diagnosis?: string
    doctorName: string
    department: string
  }
  prescription: {
    doseCount?: number
    preparation?: string
    id: number
    createdAt: string
    rxNo: string
    totalAmount: number
    auditStatus: string
    auditSummary: string
  }
  items: { id: number; drugName: string; qty: number; dosageUsage: string }[]
}

export default function ReviewDesk() {
  const { data, busy, submit, header } = useFlow<Review[]>('/pharmacy/reviews')
  const [notes, set] = useState<Record<number, string>>({})
  return (
    <>
      {header('处方审方', '核对患者、诊断与用药明细。审核通过后生成药费账单，退回时请注明原因。')}
      <div className="linehead mb-4">
        <h2>待审处方　{data?.length ?? 0} 张</h2>
        <button className="textlink" onClick={() => go('/pharmacy')}>
          查看待发处方 →
        </button>
      </div>
      {data?.length === 0 && <section className="panel">暂无待审处方</section>}
      {data?.map(({ context: c, prescription: p, items }) => {
        const note = notes[p.id] ?? ''
        function decide(approve: boolean) {
          const action = approve ? '审核通过' : '退回医生'
          if (confirm('确认将 ' + c.patientName + ' 的处方' + action + '？'))
            void submit(
              '/pharmacy/reviews/' + p.id,
              { approve, reason: note.trim() },
              approve ? '审核通过，药费账单已生成' : '已退回开方医生',
            )
        }
        return (
          <section className="panel mb-4 space-y-3" key={p.id}>
            <div className="linehead flex-wrap">
              <h2>
                {c.patientName}　<span className="hint break-all">{c.patientNo}</span>
              </h2>
              <span>
                {c.department} · {c.doctorName}
              </span>
            </div>
            <p className="hint break-all">
              {p.rxNo}　{stamp(p.createdAt)}　合计 ¥{p.totalAmount.toFixed(2)}
            </p>
            <p>诊断　{c.diagnosis || '未填写'}</p>
            <p className="caution">过敏史　{c.allergyTags || '未采集，请核对'}</p>
            <p className={p.auditStatus === 'WARN' ? 'caution' : 'hint'}>
              前置审方　
              {p.auditStatus === 'WARN'
                ? '有预警，请复核 · ' + p.auditSummary.replace(/\b[A-Z][A-Z0-9_]+ /g, '')
                : '通过'}
            </p>
            {p.doseCount && (
              <p className="break-all">
                共 {p.doseCount} 剂 · 煎服方式　{p.preparation}
              </p>
            )}
            {items.map((i) => (
              <div key={i.id} className="rowline">
                <strong className="mr-3">
                  {i.drugName} × {i.qty}
                </strong>
                　{i.dosageUsage}
              </div>
            ))}
            <label className="block">
              审核意见
              <input
                className="entry w-full mt-2"
                maxLength={500}
                value={note}
                placeholder="退回时必填，说明需要医生修改的内容"
                onChange={(e) => set({ ...notes, [p.id]: e.target.value })}
              />
            </label>
            <div className="actions">
              <button disabled={busy} className="solid" onClick={() => decide(true)}>
                审核通过
              </button>
              <button
                disabled={busy || !note.trim()}
                className="outline-btn"
                onClick={() => decide(false)}
              >
                退回医生
              </button>
            </div>
          </section>
        )
      })}
    </>
  )
}
