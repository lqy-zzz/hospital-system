import { useEffect, useState } from 'react'
import {
  CheckCircle2,
  CircleAlert,
  ClipboardList,
  Pill,
  Plus,
  ShieldAlert,
  ShieldCheck,
  Trash2,
  UserRound,
} from 'lucide-react'
import {
  ApiError,
  get,
  post,
  type Audit,
  type Drug,
  type Item,
  type Patient,
  type User,
} from '../../api'

// 场景中的数字仅与演示种子对应。团队库的同号档案、药品含义不同。
export async function hasDemoCases() {
  return get<{ demoData: boolean }>('/auth/reset-options')
    .then((options) => options.demoData === true)
    .catch(() => false)
}

export const cases: [string, number, Item[]][] = [
  ['过敏阻断', 1, [{ drugId: 1, qty: 1 }]],
  [
    '配伍禁忌',
    2,
    [
      { drugId: 4, qty: 1 },
      { drugId: 5, qty: 1 },
    ],
  ],
  [
    '重复用药',
    2,
    [
      { drugId: 6, qty: 1 },
      { drugId: 7, qty: 1 },
    ],
  ],
  ['超量预警', 2, [{ drugId: 7, qty: 3 }]],
  ['正常放行', 2, [{ drugId: 2, qty: 1 }]],
]
const rules: Record<string, string> = {
  ALLERGY: '过敏史',
  INTERACTION: '配伍禁忌',
  DUPLICATE: '重复用药',
  OVERDOSE: '超量用药',
}
export default function AuditPage({ user }: { user: User }) {
  const [drugs, setDrugs] = useState<Drug[]>([])
  const [patients, setPatients] = useState<Patient[]>([])
  const [demo, setDemo] = useState(false)
  const [loading, setLoading] = useState(true)
  const [id, select] = useState(0)
  const [items, setItems] = useState<Item[]>([])
  const [result, show] = useState<Audit>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const pharmacist = user.role === 'PHARMACIST'
  useEffect(() => {
    Promise.all([
      get<Drug[]>('/pharmacy/drugs'),
      pharmacist ? Promise.resolve([]) : get<Patient[]>('/patients'),
      hasDemoCases(),
    ])
      .then(([list, profiles, enabled]) => {
        setDrugs(list)
        setPatients(profiles)
        setDemo(enabled)
        if (enabled) edit(cases[0][1], cases[0][2])
      })
      .catch((e) => setError(e.message))
      .finally(() => setLoading(false))
  }, [pharmacist])
  useEffect(() => {
    if (pharmacist || busy || loading) return
    let latest = 0
    async function refreshPatients() {
      const request = ++latest
      try {
        const rows = await get<Patient[]>('/patients')
        if (request !== latest) return
        setPatients(rows)
        if (id && !rows.some((row) => row.id === id)) {
          edit(0, [])
          setError('原患者档案已不可用，请重新选择患者')
        }
      } catch (e) {
        if (request === latest) setError((e as Error).message)
      }
    }
    window.addEventListener('focus', refreshPatients)
    return () => {
      latest++
      window.removeEventListener('focus', refreshPatients)
    }
  }, [id, pharmacist, busy, loading])
  function edit(patientId: number, lines: Item[]) {
    select(patientId)
    setItems(lines)
    setError('')
    show(undefined)
  }
  async function check() {
    setBusy(true)
    show(undefined)
    setError('')
    try {
      show(await post<Audit>('/audit/prescription', { patientId: id, items }))
    } catch (e) {
      if (e instanceof ApiError && e.code === 404) {
        setPatients((rows) => rows.filter((row) => row.id !== id))
        edit(0, [])
      }
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }
  const patient = patients.find((p) => p.id === id)
  const validPatient = pharmacist ? Number.isSafeInteger(id) && id > 0 : !!patient
  const validLines =
    items.length > 0 &&
    items.every(
      (item) =>
        drugs.some((d) => d.id === item.drugId) && Number.isSafeInteger(item.qty) && item.qty > 0,
    )
  const unused = drugs.find((d) => !items.some((i) => i.drugId === d.id))
  const Icon =
    result?.status === 'PASS' ? CheckCircle2 : result?.status === 'WARN' ? CircleAlert : ShieldAlert
  return (
    <>
      <div className="pagehead">
        <div>
          <h1>处方前置审方</h1>
          <p>使用实训规则预检处方，不会提交医嘱或扣减库存</p>
        </div>
      </div>
      <fieldset disabled={busy || loading}>
        {demo && (
          <div className="scenarios">
            <b>演示场景</b>
            {cases.map(([label, patientId, lines]) => (
              <button
                key={label}
                aria-pressed={patientId === id && lines === items}
                onClick={() => edit(patientId, lines)}
              >
                {label}
              </button>
            ))}
          </div>
        )}
        {loading && <p role="status">正在加载审方资料…</p>}
        {error && <div role="alert">{error}</div>}
        <div className="columns audit">
          <section className="panel">
            <h2>
              <UserRound />
              患者信息
            </h2>
            {pharmacist ? (
              <label className="block mt-4">
                患者档案编号
                <input
                  type="number"
                  className="control ml-3"
                  min="1"
                  value={id || ''}
                  onChange={(e) => edit(Number(e.target.value), items)}
                />
              </label>
            ) : (
              <select
                className="control mt-4 w-full"
                aria-label="选择患者"
                value={id}
                onChange={(e) => edit(Number(e.target.value), items)}
              >
                {!patient && (
                  <option value={id} disabled>
                    请选择患者
                  </option>
                )}
                {patients.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.name}　{p.patientNo}
                  </option>
                ))}
              </select>
            )}
            {!loading && !error && !pharmacist && !patients.length && (
              <p className="hint mt-3">暂无患者，请先在患者名录建档或由患者注册。</p>
            )}
            {patient && (
              <p className={patient.allergyTags ? 'caution mt-3' : 'hint mt-3'}>
                过敏标签　{patient.allergyTags || '未记录'}
              </p>
            )}
            <hr />
            <div className="linehead">
              <h2>
                <Pill />
                处方明细
              </h2>
              <button
                className="link"
                disabled={!unused}
                onClick={() => unused && edit(id, [...items, { drugId: unused.id, qty: 1 }])}
              >
                <Plus size={16} />
                添加药品
              </button>
            </div>
            {!loading && !error && !drugs.length && (
              <p className="hint mt-3">暂无药品，请先在西药房发药页新增药品。</p>
            )}
            {items.map((item, i) => {
              const drug = drugs.find((d) => d.id === item.drugId)
              function update(change: Partial<Item>) {
                edit(
                  id,
                  items.map((line, j) => (i === j ? { ...line, ...change } : line)),
                )
              }
              return (
                <div key={i} className="med">
                  <div className="flex gap-2 items-center">
                    <select
                      className="control flex-1 min-w-0"
                      value={item.drugId}
                      aria-label={'药品' + (i + 1)}
                      onChange={(e) => update({ drugId: Number(e.target.value) })}
                    >
                      {!drug && (
                        <option value={item.drugId} disabled>
                          药品不可用，请重新选择
                        </option>
                      )}
                      {drugs.map((d) => (
                        <option key={d.id} value={d.id}>
                          {d.name}
                        </option>
                      ))}
                    </select>
                    <input
                      type="number"
                      aria-label={'数量' + (i + 1)}
                      min="1"
                      className="control"
                      value={item.qty || ''}
                      onChange={(e) => update({ qty: Number(e.target.value) })}
                    />
                    <span>{drug?.unit}</span>
                    <button
                      aria-label="删除药品"
                      onClick={() =>
                        edit(
                          id,
                          items.filter((_, j) => i !== j),
                        )
                      }
                    >
                      <Trash2 size={17} />
                    </button>
                  </div>
                  {drug && (
                    <p className="hint mt-2">
                      {drug.category}　{drug.spec}　单次处方上限 {drug.maxSingleDose} {drug.unit}
                    </p>
                  )}
                </div>
              )
            })}
            <button
              className="primary mt-6"
              disabled={busy || !validLines || !validPatient}
              onClick={check}
            >
              <ShieldCheck size={18} />
              {busy ? '审方中…' : '开始预检'}
            </button>
          </section>
          <section className="panel" aria-live="polite">
            <h2>
              <ClipboardList />
              审方结果{result && <span className="hint ml-auto">耗时 {result.elapsedMs} 毫秒</span>}
            </h2>
            {!result ? (
              <div className="empty">
                <ShieldCheck size={38} />
                {demo ? '选择场景或编辑处方后，点击开始预检' : '指定患者并添加药品后，点击开始预检'}
              </div>
            ) : (
              <div className="mt-5 space-y-4">
                <div className={'outcome ' + result.status}>
                  <Icon size={22} />
                  {{ BLOCK: '阻断开方', WARN: '需要复核', PASS: '预检通过' }[result.status]} · 命中{' '}
                  {result.hits.length} 条规则
                </div>
                {result.hits.map((hit) => (
                  <article className="hit" key={hit.ruleCode}>
                    <b className={hit.severity}>{rules[hit.ruleType]}</b>　{hit.drugs.join('、')}
                    <p>{hit.reason}</p>
                    <p className="muted">{hit.suggestion}</p>
                  </article>
                ))}
                <p className="hint">结果仅反映当前演示规则库，不能替代临床判断。</p>
              </div>
            )}
          </section>
        </div>
      </fieldset>
    </>
  )
}
