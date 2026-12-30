import { useState, useEffect } from 'react'
import { get, post, type Catalog } from '../api'

type Exam = Catalog['items'][number]
type Line = { id: number; orderNo: string; examName: string; deptId: number; paidAt: string }
type Rule = Omit<Catalog['dependencies'][number], 'afterExamCode'>
type Draft = Omit<Exam, 'id'> & { id?: number; prerequisites: Rule[] }

export default function ExamManagement() {
  const [catalog, setCatalog] = useState<Catalog>()
  const [queue, setQueue] = useState<Line[]>([])
  const [term, search] = useState('')
  const [group, choose] = useState('')
  const [draft, edit] = useState<Draft>()
  const [busy, lock] = useState(false)
  const [message, notify] = useState('')
  const [error, fail] = useState('')
  async function load() {
    const [list, pending] = await Promise.all([
      get<Catalog>('/admin/exams'),
      get<Line[]>('/scheduling/queue'),
    ])
    setCatalog(list)
    setQueue(pending)
  }
  useEffect(() => {
    void load().catch((e) => fail(e.message))
  }, [])
  async function run(url?: string, body?: Draft | { text: string }) {
    lock(true)
    fail('')
    notify('')
    try {
      if (url) {
        await post(url, body ?? {})
        notify(body && !('text' in body) ? '检查项目已保存' : '检查已完成，患者路线将自动更新')
        edit(undefined)
      }
      await load()
    } catch (e) {
      fail((e as Error).message)
    } finally {
      lock(false)
    }
  }
  function start(item?: Exam) {
    if (!catalog) return
    edit(
      item
        ? {
            ...item,
            prerequisites: catalog.dependencies
              .filter((e) => e.afterExamCode === item.examCode)
              .map(({ beforeExamCode, minGapMinutes, reason }) => ({
                beforeExamCode,
                minGapMinutes,
                reason,
              })),
          }
        : {
            name: '',
            category: '',
            examCode: '',
            enabled: true,
            deptId: catalog.departments[0]?.id ?? 0,
            price: 0,
            durationMinutes: 10,
            prepMinutes: 0,
            requiresFasting: false,
            prerequisites: [],
          },
    )
    notify('')
    fail('')
  }
  if (!catalog) return <p role="status">{error || '正在读取检查目录…'}</p>
  const rooms = catalog.departments
  const groups = [...new Set(catalog.items.map((i) => i.category))]
  const filtered = catalog.items.filter(
    (i) =>
      (!group || i.category === group) &&
      (i.name + i.examCode).toUpperCase().includes(term.trim().toUpperCase()),
  )
  function patch(change: Partial<Draft>) {
    edit((old) => old && { ...old, ...change })
  }
  function rule(index: number, change: Partial<Rule>) {
    patch({
      prerequisites: draft!.prerequisites.map((r, i) => (i === index ? { ...r, ...change } : r)),
    })
  }
  return (
    <section className="mt-5 space-y-4">
      {message && <p role="status">{message}</p>}
      {error && <p role="alert">{error}</p>}
      {draft ? (
        <form
          onSubmit={(e) => {
            e.preventDefault()
            void run('/admin/exams', draft)
          }}
        >
          <fieldset className="space-y-4" disabled={busy}>
            <h2>{draft.id ? '编辑检查项目' : '新增检查项目'}</h2>
            <div className="grid gap-4 md:grid-cols-3">
              <label>
                检查名称
                <input
                  className="entry"
                  required
                  maxLength={80}
                  value={draft.name}
                  onChange={(e) => patch({ name: e.target.value })}
                />
              </label>
              <label>
                项目编码
                <input
                  className="entry"
                  required
                  pattern="[A-Z][A-Z0-9_]{0,31}"
                  readOnly={!!draft.id}
                  placeholder="以大写字母开头，可含数字、下划线"
                  value={draft.examCode}
                  onChange={(e) => patch({ examCode: e.target.value.toUpperCase() })}
                />
              </label>
              <label>
                项目分类
                <input
                  required
                  className="entry"
                  list="exam-groups"
                  maxLength={32}
                  value={draft.category}
                  onChange={(e) => patch({ category: e.target.value })}
                />
              </label>
              <datalist id="exam-groups">
                {groups.map((g) => (
                  <option key={g}>{g}</option>
                ))}
              </datalist>
              <label>
                执行地点
                <select
                  className="entry"
                  value={draft.deptId}
                  onChange={(e) => patch({ deptId: +e.target.value })}
                >
                  {rooms.map((r) => (
                    <option key={r.id} value={r.id}>
                      {r.name} · {r.floorNo} 楼
                    </option>
                  ))}
                </select>
              </label>
              {(
                [
                  ['price', '费用（元）'],
                  ['durationMinutes', '检查耗时（分）'],
                  ['prepMinutes', '准备耗时（分）'],
                ] as const
              ).map(([key, label]) => (
                <label key={key}>
                  {label}
                  <input
                    className="entry"
                    type="number"
                    min={key === 'prepMinutes' ? 0 : key === 'price' ? 0.01 : 1}
                    max={key === 'price' ? 99999999 : 480}
                    required
                    step={key === 'price' ? 0.01 : 1}
                    value={draft[key]}
                    onChange={(e) => patch({ [key]: +e.target.value })}
                  />
                </label>
              ))}
            </div>
            <label>
              <input
                type="checkbox"
                checked={draft.requiresFasting}
                onChange={(e) => patch({ requiresFasting: e.target.checked })}
              />{' '}
              需空腹
            </label>
            <h3>同单前置条件</h3>
            {draft.prerequisites.map((p, i) => (
              <div className="grid gap-2 md:grid-cols-4" key={i}>
                <label>
                  先做项目
                  <select
                    className="entry"
                    required
                    value={p.beforeExamCode}
                    onChange={(e) => rule(i, { beforeExamCode: e.target.value })}
                  >
                    <option value="">请选择</option>
                    {catalog.items
                      .filter((it) => it.id !== draft.id)
                      .map((it) => (
                        <option key={it.id} value={it.examCode}>
                          {it.name}
                        </option>
                      ))}
                  </select>
                </label>
                <label>
                  最小间隔（分）
                  <input
                    className="entry"
                    type="number"
                    required
                    min={0}
                    max={1440}
                    value={p.minGapMinutes}
                    onChange={(e) => rule(i, { minGapMinutes: +e.target.value })}
                  />
                </label>
                <label>
                  原因
                  <input
                    className="entry"
                    required
                    maxLength={200}
                    value={p.reason}
                    onChange={(e) => rule(i, { reason: e.target.value })}
                  />
                </label>
                <button
                  type="button"
                  className="textlink"
                  onClick={() =>
                    patch({ prerequisites: draft.prerequisites.filter((_, n) => n !== i) })
                  }
                >
                  移除条件
                </button>
              </div>
            ))}
            <div className="actions">
              <button
                type="button"
                className="outline-btn"
                onClick={() =>
                  patch({
                    prerequisites: [
                      ...draft.prerequisites,
                      { beforeExamCode: '', reason: '', minGapMinutes: 0 },
                    ],
                  })
                }
              >
                添加前置条件
              </button>
              <button className="solid">保存检查项目</button>
              <button
                className="textlink"
                type="button"
                onClick={() => {
                  edit(undefined)
                  fail('')
                }}
              >
                取消
              </button>
            </div>
          </fieldset>
        </form>
      ) : (
        <>
          <div className="actions">
            <button className="solid" disabled={busy} onClick={() => start()}>
              新增检查项目
            </button>
            <button className="outline-btn" disabled={busy} onClick={() => run()}>
              刷新目录与队列
            </button>
          </div>
          <details>
            <summary>已缴费待检查 · {queue.length} 项</summary>
            <p className="hint">核对检查单号和项目，实际完成后再确认。完成后将移出排队列表。</p>
            {queue.map((l) => (
              <div key={l.id} className="linehead border-b py-3 flex-wrap">
                <span>
                  {l.orderNo} · {l.examName} · {rooms.find((r) => r.id === l.deptId)?.name}
                </span>
                <button
                  className="outline-btn"
                  disabled={busy}
                  onClick={() => {
                    const text = prompt(
                      '管理员补录报告 · ' + l.examName + '（仅在医技人员未能提交时使用）',
                    )?.trim()
                    if (text) void run('/scheduling/queue/' + l.id + '/complete', { text })
                  }}
                >
                  补录报告
                </button>
              </div>
            ))}
          </details>
          <div className="grid gap-3 md:grid-cols-3">
            <input
              className="entry"
              placeholder="搜索检查名称或编码"
              value={term}
              onChange={(e) => search(e.target.value)}
            />
            <select
              className="entry"
              aria-label="筛选检查分类"
              value={group}
              onChange={(e) => choose(e.target.value)}
            >
              <option value="">全部分类</option>
              {groups.map((g) => (
                <option key={g}>{g}</option>
              ))}
            </select>
            <p>
              显示 {filtered.length} 项 / 共 {catalog.items.length} 项
            </p>
          </div>
          <div className="scroll-table">
            <table className="clinical-table" aria-label="检查项目目录">
              <thead>
                <tr>
                  {['检查名称', '分类', '地点', '费用', '准备 / 检查', '状态', '操作'].map((h) => (
                    <th key={h}>{h}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {filtered.map((item) => (
                  <tr key={item.id}>
                    <td>
                      {item.name}
                      {item.requiresFasting ? '（空腹）' : ''}
                    </td>
                    <td>{item.category}</td>
                    <td>{rooms.find((r) => r.id === item.deptId)?.name ?? '已停用'}</td>
                    <td>¥{item.price.toFixed(2)}</td>
                    <td>
                      {item.prepMinutes} / {item.durationMinutes} 分
                    </td>
                    <td>{item.enabled ? '已启用' : '已停用'}</td>
                    <td>
                      <div className="actions">
                        <button disabled={busy} className="textlink" onClick={() => start(item)}>
                          编辑
                        </button>
                        <button
                          disabled={busy}
                          className="textlink"
                          onClick={() => {
                            if (
                              !item.enabled ||
                              confirm('停用「' + item.name + '」？已开检查单将保留。')
                            )
                              void run('/admin/exams', {
                                ...item,
                                enabled: !item.enabled,
                                prerequisites: catalog.dependencies.filter(
                                  (e) => e.afterExamCode === item.examCode,
                                ),
                              })
                          }}
                        >
                          {item.enabled ? '停用' : '启用'}
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </section>
  )
}
