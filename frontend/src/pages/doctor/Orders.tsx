import { useState, useEffect, useRef } from 'react'
import { Trash2, Plus, ShieldAlert } from 'lucide-react'
import {
  ApiError,
  get,
  post,
  type Drug,
  type Catalog,
  type User,
  type Audit,
  type AuditHit,
  type Item,
} from '../../api'
import { cases, hasDemoCases } from '../audit'
import { useFlow } from '../flow'
import type { Context } from './Assist'
type Line = Item & { dosageUsage: string }
function Hits({ hits }: { hits: AuditHit[] }) {
  return (
    <>
      {hits.map((h, i) => (
        <div key={i} className={h.severity === 'BLOCK' ? 'risk-detail' : 'caution'}>
          <b>{h.drugs.join('、')}</b>
          <p>{h.reason}</p>
          <p>{h.suggestion}</p>
        </div>
      ))}
    </>
  )
}
export function Orders({
  profile,
  current,
  refresh,
  preview = false,
  waitingForReports = false,
}: Context & { preview?: boolean; waitingForReports?: boolean }) {
  const returned = useFlow<
    {
      prescription: {
        doseCount?: number
        preparation?: string
        id: number
        rxNo: string
        reviewNote: string
      }
      items: Line[]
    }[]
  >(!preview && current ? '/pharmacy/reviews/returned/' + current.id : null)
  const [replacesId, replace] = useState<number>()
  const [drugs, setDrugs] = useState<
      (Drug & { usableQty: number; stockQty: number; price: number })[]
    >([]),
    [catalog, setCatalog] = useState<Catalog>()
  const [dept, setDept] = useState('')
  const [term, search] = useState('')
  const [group, choose] = useState('')
  const [lines, setLines] = useState<Line[]>([]),
    [codes, setCodes] = useState<string[]>([]),
    [audit, report] = useState<Audit>()
  const [error, fail] = useState(''),
    [notice, show] = useState(''),
    [busy, lock] = useState(false),
    [blocked, block] = useState<AuditHit[]>([])
  const dialog = useRef<HTMLDialogElement>(null)
  const [demo, setDemo] = useState(false)
  const [loaded, setLoaded] = useState(false)
  useEffect(() => {
    if (preview) void hasDemoCases().then(setDemo)
    get<typeof drugs>('/pharmacy/drugs')
      .then((list) => {
        setDrugs(list)
        setLoaded(true)
      })
      .catch((e) => fail(e.message))
    if (!preview) {
      Promise.all([get<User>('/auth/me'), get<{ id: number; code: string }[]>('/departments')])
        .then(([user, units]) => setDept(units.find((d) => d.id === user.deptId)?.code ?? ''))
        .catch(() => setDept(''))
    }
    if (!preview)
      get<Catalog>('/scheduling/exam-items')
        .then(setCatalog)
        .catch((e) => fail(e.message))
  }, [preview])
  const common: Record<string, string[]> = {
    INTERNAL: ['CT_CHEST', 'XR_CHEST', 'SPEC_1'],
    CARDIO: ['ECG', 'US_ABD_1', 'ECG_1', 'ECG_2'],
    GASTRO: ['US_ABD', 'END_1', 'END_2'],
    NEURO: ['MRI_HEAD', 'CT_CHEST_1', 'ECG'],
    ORTHO: ['XR_CHEST_1', 'XR_CHEST_2', 'MRI_HEAD_3'],
    EYE: ['SPEC_2', 'SPEC_3', 'SPEC_4'],
    ENT: ['SPEC_6', 'SPEC_7', 'END_3'],
    UROLOGY: ['LAB_1', 'US_ABD_4'],
    OBGYN: ['US_ABD_7', 'BLOOD_FAST_1'],
    DENTAL: ['BLOOD_FAST_1', 'BLOOD_FAST_8'],
    DERM: ['US_ABD_8', 'BLOOD_FAST_1'],
    SURGERY: ['BLOOD_FAST_8', 'US_ABD', 'ECG'],
    PEDIATRICS: ['BLOOD_FAST_1', 'LAB_1', 'LAB_4'],
    EMERGENCY: ['ECG', 'BLOOD_FAST_1', 'XR_CHEST'],
  }
  const favorites = common[dept] ?? ['BLOOD_FAST_1', 'LAB_1', 'ECG']
  const options = (catalog?.items ?? [])
    .filter(
      (i) =>
        (!group || group === i.category) &&
        (i.name + i.examCode).toUpperCase().includes(term.trim().toUpperCase()),
    )
    .sort((a, b) => Number(favorites.includes(b.examCode)) - Number(favorites.includes(a.examCode)))
  const picked = codes.map((code) => catalog?.items.find((i) => i.examCode === code))
  function edit(next: Line[]) {
    setLines(next)
    report(undefined)
    show('')
    fail('')
  }
  const [doseCount, doses] = useState(1),
    [preparation, prepare] = useState('')
  const herbs = lines.some((l) => drugs.find((d) => d.id === l.drugId)?.pharmacyType === 'TCM')
  const valid =
    lines.length > 0 &&
    lines.every((l) => Number.isInteger(l.qty) && l.qty > 0 && drugs.some((d) => d.id === l.drugId))
  const unused = drugs.find((d) => !lines.some((l) => l.drugId === d.id))
  async function submit(kind: 'check' | 'rx' | 'exam') {
    lock(true)
    show('')
    fail('')
    report(undefined)
    const regId = current?.id
    try {
      if (kind === 'check')
        report(
          await post<Audit>('/audit/prescription', {
            patientId: profile.id,
            items: lines.map(({ drugId, qty }) => ({ drugId, qty })),
          }),
        )
      else if (kind === 'rx' && regId) {
        const result = await post<{
          audit: Audit
          prescriptions: { rxNo: string; pharmacyType: 'WEST' | 'TCM' }[]
        }>('/doctor/prescriptions', {
          regId,
          items: lines,
          replacesId,
          ...(herbs ? { doseCount, preparation } : {}),
        })
        setLines([])
        doses(1)
        prepare('')
        replace(undefined)
        returned.refresh()
        report(result.audit)
        show(
          '处方已开具，待药师审方　' +
            result.prescriptions
              .map((rx) => (rx.pharmacyType === 'TCM' ? '中药房 ' : '西药房 ') + rx.rxNo)
              .join('、'),
        )
        refresh()
      } else if (kind === 'exam' && regId) {
        const order = await post<{
          naiveMinutes: number
          optimizedMinutes: number
          savedMinutes: number
        }>('/doctor/exam-orders', { regId, examCodes: codes })
        setCodes([])
        show(
          '检查已开单，传统 ' +
            order.naiveMinutes +
            ' 分钟，推荐 ' +
            order.optimizedMinutes +
            ' 分钟，节省 ' +
            order.savedMinutes +
            ' 分钟。',
        )
        refresh()
      }
    } catch (e) {
      if (e instanceof ApiError && e.code === 422) {
        block(e.auditHits)
        dialog.current?.showModal()
        refresh()
      } else {
        if (e instanceof ApiError && e.code === 409) refresh()
        fail((e as Error).message)
      }
    } finally {
      lock(false)
    }
  }
  if (!preview && !current) return <p>请先叫号接诊此患者，再提交医嘱。</p>
  return (
    <>
      <fieldset disabled={busy || returned.busy}>
        {!preview &&
          returned.data?.map(({ prescription: p, items }) => (
            <div key={p.id} className="rowline break-all space-y-2">
              <b className="caution">药师退回 · {p.rxNo}</b>
              <p>{p.reviewNote}</p>
              <p>
                {items
                  .map((i) => drugs.find((d) => d.id === i.drugId)?.name + ' × ' + i.qty)
                  .join('、')}
              </p>
              <div className="actions">
                <button
                  className="outline-btn"
                  disabled={replacesId === p.id}
                  onClick={() => {
                    if (!lines.length || confirm('载入原处方将覆盖当前草稿，是否继续？')) {
                      replace(p.id)
                      doses(p.doseCount ?? 1)
                      prepare(p.preparation ?? '')
                      edit(
                        items.map(({ drugId, qty, dosageUsage }) => ({ drugId, qty, dosageUsage })),
                      )
                    }
                  }}
                >
                  {replacesId === p.id ? '正在修改' : '修改重开'}
                </button>
                <button
                  className="textlink"
                  onClick={async () => {
                    if (
                      confirm('确认撤销这张退回处方？') &&
                      (await returned.submit(
                        '/pharmacy/reviews/returned/' + current?.id + '/' + p.id + '/cancel',
                        {},
                        '处方已撤销',
                      ))
                    ) {
                      if (replacesId === p.id) {
                        replace(undefined)
                        edit([])
                      }
                      refresh()
                    }
                  }}
                >
                  撤销处方
                </button>
              </div>
            </div>
          ))}
        {!preview && returned.error && <p role="alert">{returned.error}</p>}
        <h3>{preview ? '处方预检' : '药品处方'}</h3>
        {herbs && !preview && (
          <div className="mt-3 space-y-2">
            <p className="hint">药品数量填写全部剂数的合计用量，计费和发药不再乘以剂数。</p>
            <label className="field">
              中药剂数
              <input
                type="number"
                min={1}
                max={99}
                value={doseCount || ''}
                onChange={(e) => doses(Number(e.target.value))}
              />
            </label>
            <label className="field">
              煎服方式
              <input
                maxLength={200}
                value={preparation}
                onChange={(e) => prepare(e.target.value)}
              />
            </label>
          </div>
        )}
        {loaded && !drugs.length && <p className="hint">暂无药品，请联系药房维护药品目录。</p>}
        {preview && demo && (
          <>
            <p className="hint">按当前患者的过敏史预检，仅替换药品，不会开单。</p>
            <div className="actions">
              {cases.map(([name, , items]) => (
                <button
                  className="outline-btn"
                  key={name}
                  onClick={() => edit(items.map((i) => ({ ...i, dosageUsage: '' })))}
                >
                  {name}
                </button>
              ))}
            </div>
          </>
        )}
        {lines.map((line, i) => {
          const drug = drugs.find((d) => d.id === line.drugId)
          const update = (change: Partial<Line>) =>
            edit(lines.map((l, j) => (i === j ? { ...l, ...change } : l)))
          return (
            <div key={i} className="rx-line">
              <div className="actions">
                <select
                  aria-label="选择药品"
                  value={line.drugId}
                  onChange={(e) =>
                    update({ drugId: Number(e.target.value), dosageUsage: '', qty: 1 })
                  }
                >
                  {drugs.map((d) => (
                    <option
                      disabled={d.id !== line.drugId && lines.some((l) => l.drugId === d.id)}
                      key={d.id}
                      value={d.id}
                    >
                      {d.name}
                    </option>
                  ))}
                </select>
                <input
                  aria-label="开药数量"
                  type="number"
                  min={1}
                  value={line.qty || ''}
                  onChange={(e) => update({ qty: Number(e.target.value) })}
                />
                {drug?.unit}
                <button title="移除药品" onClick={() => edit(lines.filter((_, j) => j !== i))}>
                  <Trash2 size={17} />
                </button>
              </div>
              <small>
                {drug?.spec}　{drug?.pharmacyType === 'TCM' ? '中药房' : '西药房'}　可发{' '}
                {drug?.usableQty}　单价 ¥{drug?.price.toFixed(2)}
              </small>
              {!preview && (
                <input
                  aria-label="用法用量"
                  placeholder="请填写用法用量"
                  maxLength={200}
                  value={line.dosageUsage}
                  onChange={(e) => update({ dosageUsage: e.target.value })}
                />
              )}
            </div>
          )
        })}
        <button
          className="textlink"
          disabled={!unused}
          onClick={() => unused && edit([...lines, { drugId: unused.id, qty: 1, dosageUsage: '' }])}
        >
          <Plus size={16} />
          添加药品
        </button>
        <div className="actions">
          <button className="outline-btn" disabled={!valid} onClick={() => submit('check')}>
            审方预检
          </button>
          {!preview && (
            <button
              className="solid"
              disabled={
                waitingForReports ||
                (herbs &&
                  (!Number.isInteger(doseCount) ||
                    doseCount < 1 ||
                    doseCount > 99 ||
                    !preparation.trim())) ||
                !valid ||
                lines.some((l) => !l.dosageUsage.trim())
              }
              onClick={() => submit('rx')}
            >
              {replacesId ? '重新提交处方' : '提交处方'}
            </button>
          )}
        </div>
        {waitingForReports && (
          <p className="hint">当前有未完成检查。请点击「转入检查」，报告齐全后复诊开方。</p>
        )}
        {audit && (
          <div className="rowline">
            <b>
              {{ BLOCK: '阻断', WARN: '预警', PASS: '通过' }[audit.status]} · {audit.elapsedMs} 毫秒
            </b>
            <Hits hits={audit.hits} />
          </div>
        )}
        {!preview && (
          <>
            <h3>检查申请</h3>
            <div className="grid gap-2">
              <input
                className="entry"
                placeholder="搜索检查名称或编码"
                value={term}
                onChange={(e) => search(e.target.value)}
              />
              <select
                className="entry"
                aria-label="检查分类"
                value={group}
                onChange={(e) => choose(e.target.value)}
              >
                <option value="">全部检查 · 本科常用优先</option>
                {[...new Set(catalog?.items.map((i) => i.category))].map((g) => (
                  <option key={g}>{g}</option>
                ))}
              </select>
              <div className="max-h-64 overflow-y-auto">
                {!options.length && <p className="hint">暂无匹配的检查项目</p>}
                {options.map((item) => (
                  <label key={item.examCode} className="check">
                    <input
                      type="checkbox"
                      checked={codes.includes(item.examCode)}
                      onChange={(e) =>
                        setCodes(
                          e.target.checked
                            ? [...codes, item.examCode]
                            : codes.filter((c) => c !== item.examCode),
                        )
                      }
                    />
                    <span>
                      {item.name}{' '}
                      {favorites.includes(item.examCode) && (
                        <small className="text-teal-800">本科常用</small>
                      )}
                      <small className="block">
                        {catalog?.departments.find((r) => r.id === item.deptId)?.name} ·{' '}
                        {item.durationMinutes} 分钟{item.requiresFasting ? ' · 空腹' : ''}
                      </small>
                    </span>
                    <small className="ml-auto">¥{item.price.toFixed(2)}</small>
                  </label>
                ))}
              </div>
              <b>
                已选 {codes.length} 项　合计 ¥
                {picked.reduce((sum, i) => sum + (i?.price ?? 0), 0).toFixed(2)}
              </b>
              {picked.map(
                (i, index) =>
                  i && (
                    <button
                      key={i.examCode}
                      type="button"
                      className="textlink text-left"
                      onClick={() => setCodes(codes.filter((c) => c !== i.examCode))}
                    >
                      {index + 1}. {i.name}　移除
                    </button>
                  ),
              )}
            </div>
            <button className="solid" disabled={!codes.length} onClick={() => submit('exam')}>
              提交检查并规划路线
            </button>
          </>
        )}
      </fieldset>
      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
      {!preview && (
        <dialog ref={dialog} className="overlay blocked">
          <div>
            <h2>
              <ShieldAlert />
              处方已阻断
            </h2>
            <p>已保留拦截记录，未生成账单。</p>
            <Hits hits={blocked} />
            <button className="solid" onClick={() => dialog.current?.close()}>
              返回修改处方
            </button>
          </div>
        </dialog>
      )}
    </>
  )
}
