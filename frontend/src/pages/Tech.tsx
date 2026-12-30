import { useState } from 'react'
import type { User } from '../api'
import { useFlow, stamp } from './flow'
type Ticket = {
  id: number
  orderNo: string
  examName: string
  patientName: string
  status: string
  paidAt: string
  technicianId?: number
}
export default function Tech({ user }: { user: User }) {
  const { data, busy, submit, header, refresh } = useFlow<Ticket[]>('/scheduling/tech/queue')
  const duty = useFlow<boolean>('/scheduling/tech/duty')
  const peers = useFlow<{ id: number; name: string }[]>(
    duty.data ? '/scheduling/tech/colleagues' : null,
  )
  const [target, pick] = useState<Record<number, number>>({})
  const [drafts, edit] = useState<Record<number, string>>({})
  return (
    <>
      {header(
        '医技工作台',
        '本科室已缴费项目按缴费时间排列。核对患者和项目后叫号，完成检查后发布报告。',
      )}
      <section className="panel space-y-4">
        <div className="actions">
          <strong>
            {duty.data === true ? '已上班' : duty.data === false ? '已下班' : '正在查询在岗状态'}
          </strong>
          <button
            className="outline-btn"
            disabled={duty.busy || duty.data === undefined}
            onClick={async () => {
              if (await duty.submit('/scheduling/tech/duty', { onDuty: !duty.data }, '')) {
                edit({})
                pick({})
                await refresh()
              }
            }}
          >
            {duty.data ? '下班打卡' : '上班打卡'}
          </button>
          {duty.error && <p role="alert">{duty.error}</p>}
        </div>
        {!duty.data && (
          <p className="hint">请先上班打卡，打卡仅当天有效。离岗前请完成或交接已叫号项目。</p>
        )}
        <h2>检查队列　{data?.length ?? 0} 项</h2>
        {data?.length === 0 && <p className="hint">本科室暂无待检查项目</p>}
        {duty.data &&
          data?.map((t) => {
            const text = drafts[t.id] ?? '',
              path = '/scheduling/tech/' + t.id,
              mine = t.technicianId === user.id
            return (
              <article key={t.id} className="border-t border-gray-200 pt-4 space-y-3">
                <div className="linehead flex-wrap gap-3">
                  <div>
                    <h3>
                      {t.patientName}　{t.examName}
                    </h3>
                    <p className="hint break-all">
                      {t.orderNo} · {stamp(t.paidAt)} 缴费
                    </p>
                  </div>
                  {t.status === 'PENDING' ? (
                    <button
                      disabled={busy || duty.data !== true}
                      className="solid"
                      onClick={() => submit(path + '/call', {}, '已叫号，请核对患者后检查')}
                    >
                      叫号检查
                    </button>
                  ) : (
                    <span className="badge blue">{mine ? '检查中' : '其他医技人员已叫号'}</span>
                  )}
                </div>
                {mine && t.status === 'CALLED' && (
                  <>
                    <label className="block">
                      检查报告
                      <textarea
                        className="entry w-full mt-2"
                        rows={5}
                        style={{ height: 'auto' }}
                        maxLength={2000}
                        value={text}
                        placeholder="填写检查所见和结论，发布后将同步给患者和开单医生"
                        onChange={(e) => edit({ ...drafts, [t.id]: e.target.value })}
                      />
                    </label>
                    <div className="actions">
                      <button
                        className="solid"
                        disabled={busy || !duty.data || !text.trim()}
                        onClick={async () => {
                          if (
                            confirm(
                              '确认发布 ' +
                                t.patientName +
                                ' 的' +
                                t.examName +
                                '报告？发布后无法修改。',
                            ) &&
                            (await submit(
                              path + '/report',
                              { text },
                              '报告已发布，全部检查完成后自动安排复诊',
                            ))
                          )
                            edit((prev) => ({ ...prev, [t.id]: '' }))
                        }}
                      >
                        发布报告
                      </button>
                      <span className="hint">{text.length} / 2000</span>
                    </div>
                    <div className="actions">
                      <select
                        className="entry"
                        aria-label="接班医技人员"
                        value={target[t.id] || ''}
                        onChange={(e) => pick({ ...target, [t.id]: Number(e.target.value) })}
                      >
                        <option value="">
                          {peers.data?.length ? '请选择同室接班人' : '暂无同室在岗同事'}
                        </option>
                        {peers.data?.map((u) => (
                          <option value={u.id} key={u.id}>
                            {u.name}（工号 {u.id}）
                          </option>
                        ))}
                      </select>
                      <button
                        className="outline-btn"
                        disabled={busy || !peers.data?.some((u) => u.id === target[t.id])}
                        onClick={async () => {
                          if (
                            confirm('确认交接此项目？未发布的报告草稿将清除。') &&
                            (await submit(
                              path + '/handover',
                              { targetId: target[t.id] },
                              '已交接，请由接班人发布报告',
                            ))
                          )
                            edit({ ...drafts, [t.id]: '' })
                        }}
                      >
                        交接检查
                      </button>
                    </div>
                  </>
                )}
              </article>
            )
          })}
      </section>
    </>
  )
}
