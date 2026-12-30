import { useRef, useEffect, useState, type FormEvent } from 'react'
import { get, post, type Drug, type User } from '../../api'

type Inventory = Drug & {
  batches: { batchNo: string; expiresOn: string; remaining: number }[]
  usableQty: number
  expiredQty: number
  nearExpiryQty: number
  stockQty: number
  safetyStock: number
  lowStock: boolean
}
function BatchFields({ name }: { name: string }) {
  return (
    <>
      <input
        className="entry"
        style={{ width: 110 }}
        aria-label={name + '批号'}
        name="batchNo"
        maxLength={48}
        placeholder="批号"
        required
      />
      <label className="field">
        有效期至
        <input
          className="entry"
          aria-label={name + '有效期'}
          name="expiresOn"
          type="date"
          required
        />
      </label>
    </>
  )
}
type Pending = {
  patientName: string
  patientNo: string
  prescription: {
    doseCount?: number
    preparation?: string
    id: number
    rxNo: string
    patientId: number
  }
  items: { id: number; drugName: string; qty: number; dosageUsage: string }[]
}

export default function Pharmacy({ user }: { user: User }) {
  const [unit, setUnit] = useState('药房')
  useEffect(() => {
    get<{ id: number; name: string }[]>('/departments')
      .then((rows) => setUnit(rows.find((row) => row.id === user.deptId)?.name ?? '药房'))
      .catch(() => setUnit('药房'))
  }, [user.deptId])
  const [drugs, setDrugs] = useState<Inventory[]>([])
  const [pending, setPending] = useState<Pending[]>([])
  const [busy, setBusy] = useState(true)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')

  const version = useRef(0)
  async function refresh(quiet = false) {
    const n = ++version.current
    if (!quiet) setBusy(true)
    try {
      const [inventory, prescriptions] = await Promise.all([
        get<Inventory[]>('/pharmacy/drugs'),
        get<Pending[]>('/pharmacy/prescriptions/pending'),
      ])
      if (n !== version.current) return
      setDrugs(inventory)
      setPending(prescriptions)
    } catch (e) {
      if (n !== version.current || quiet) return
      setError((prior) => [prior, (e as Error).message].filter(Boolean).join('。'))
      setPending([])
      setDrugs([])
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
  }, [busy])
  useEffect(() => {
    void refresh()
  }, [])

  async function write(path: string, body: unknown, success: string) {
    setBusy(true)
    setError('')
    setNotice('')
    let saved = false
    try {
      await post(path, body)
      setNotice(success)
      saved = true
    } catch (e) {
      setError((e as Error).message)
    }
    await refresh()
    return saved
  }
  async function supply(event: FormEvent<HTMLFormElement>, drug?: Inventory) {
    event.preventDefault()
    const form = event.currentTarget
    const values = new FormData(form)
    const stockQty = Number(values.get('stockQty'))
    const input = drug
      ? {
          id: drug.id,
          stockQty,
          batchNo: values.get('batchNo'),
          expiresOn: values.get('expiresOn'),
        }
      : {
          ...Object.fromEntries(values),
          stockQty,
          price: Number(values.get('price')),
          safetyStock: Number(values.get('safetyStock')),
          maxSingleDose: Number(values.get('maxSingleDose')),
        }
    if (await write('/pharmacy/drugs', input, drug ? drug.name + ' 已补货' : '药品已新增'))
      form.reset()
  }
  return (
    <>
      <div className="pagehead">
        <h1>{unit}发药</h1>
        <button
          className="outline-btn"
          disabled={busy}
          onClick={() => {
            setError('')
            void refresh()
          }}
        >
          刷新药房
        </button>
      </div>
      <div className="metrics compact">
        <div>
          待发处方<strong>{pending.length}</strong>张
        </div>
        <div>
          在库药品<strong>{drugs.length}</strong>种
        </div>
        <div>
          低库存<strong>{drugs.filter((d) => d.lowStock).length}</strong>种
        </div>
      </div>
      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
      <section className="panel space-y-3">
        <h2>待发处方复核</h2>
        {busy && <p>正在更新…</p>}
        {!busy && !error && !pending.length && <p>暂无待发处方</p>}
        {pending.map(({ prescription: rx, patientName, patientNo, items }) => (
          <article className="border-t py-3 space-y-2" key={rx.id}>
            <b>{rx.rxNo}</b> · {patientName} · {patientNo}
            <ul>
              {rx.doseCount && (
                <p className="break-all">
                  共 {rx.doseCount} 剂 · 煎服方式　{rx.preparation}
                </p>
              )}
              {items.map((item) => (
                <li key={item.id}>
                  {item.drugName} × {item.qty} · {item.dosageUsage}
                </li>
              ))}
            </ul>
            <button
              disabled={busy}
              className="outline-btn"
              onClick={() => {
                if (window.confirm('已复核 ' + rx.rxNo + ' 的全部明细，确认发药？'))
                  void write(
                    '/pharmacy/prescriptions/' + rx.id + '/dispense',
                    {},
                    rx.rxNo + ' 已发药',
                  )
              }}
            >
              确认发药
            </button>
          </article>
        ))}
      </section>
      <section className="panel mt-5 space-y-3">
        <h2>药品库存</h2>
        <div className="scroll-table">
          <table className="clinical-table">
            <thead>
              <tr>
                {['药品名称', '规格', '库存', '安全线', '状态', '补货数量'].map((name) => (
                  <th key={name}>{name}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {drugs.map((drug) => (
                <tr key={drug.id}>
                  <td>
                    <b>{drug.name}</b>{' '}
                    <small>{drug.pharmacyType === 'TCM' ? '中药' : '西药'}</small>
                    {user.role === 'ADMIN' && (
                      <button
                        className="textlink ml-2"
                        disabled={busy}
                        onClick={() => {
                          const type = drug.pharmacyType === 'TCM' ? 'WEST' : 'TCM'
                          const target = type === 'TCM' ? '中药房' : '西药房'
                          if (window.confirm(`将${drug.name}调整至${target}？`))
                            void write(
                              `/pharmacy/drugs/${drug.id}/assignment`,
                              { pharmacyType: type },
                              `已调整至${target}`,
                            )
                        }}
                      >
                        调整归属
                      </button>
                    )}
                  </td>
                  <td>{drug.spec}</td>
                  <td>
                    可发 {drug.usableQty} {drug.unit}
                    {!!drug.expiredQty && <p className="text-red-700">已过期 {drug.expiredQty}</p>}
                    {!!drug.nearExpiryQty && (
                      <p className="text-amber-700">30 天内到期 {drug.nearExpiryQty}</p>
                    )}
                    <details>
                      <summary>在库 {drug.stockQty} · 批次</summary>
                      {drug.batches.map((b) => (
                        <p key={b.batchNo}>
                          {b.batchNo}　{b.expiresOn} 到期，余 {b.remaining}
                        </p>
                      ))}
                      {drug.stockQty > drug.batches.reduce((n, b) => n + b.remaining, 0) && (
                        <p>
                          批次未登记{' '}
                          {drug.stockQty - drug.batches.reduce((n, b) => n + b.remaining, 0)}
                        </p>
                      )}
                    </details>
                  </td>
                  <td>{drug.safetyStock}</td>
                  <td>
                    <span className={'badge ' + (drug.lowStock ? 'amber' : 'NORMAL')}>
                      {drug.lowStock ? '低库存' : '充足'}
                    </span>
                  </td>
                  <td>
                    <form className="actions" onSubmit={(e) => supply(e, drug)}>
                      <BatchFields name={drug.name} />
                      <input
                        className="entry"
                        style={{ width: 92 }}
                        type="number"
                        aria-label={drug.name + '补货数量'}
                        name="stockQty"
                        min="1"
                        step="1"
                        required
                      />
                      <button className="outline-btn" disabled={busy}>
                        补货
                      </button>
                    </form>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
      <details className="panel mt-5">
        <summary>新增药品</summary>
        <form className="mt-4 grid gap-3 sm:grid-cols-2" onSubmit={(e) => supply(e)}>
          <BatchFields name="新增药品" />
          {Object.entries({
            drugCode: '药品编码',
            name: '药品名称',
            category: '类别',
            spec: '规格',
            unit: '单位',
          }).map(([name, label]) => (
            <label className="field" key={name}>
              {label}
              <input name={name} required />
            </label>
          ))}
          {Object.entries({
            price: '单价（元）',
            stockQty: '入库数量',
            safetyStock: '安全库存',
            maxSingleDose: '单次剂量上限',
          }).map(([name, label]) => (
            <label className="field" key={name}>
              {label}
              <input
                name={name}
                type="number"
                min={['stockQty', 'maxSingleDose'].includes(name) ? 1 : 0}
                step={name === 'price' ? '0.01' : 1}
                required
              />
            </label>
          ))}
          {user.role === 'ADMIN' && (
            <label className="field">
              归属药房
              <select name="pharmacyType">
                <option value="WEST">西药房</option>
                <option value="TCM">中药房</option>
              </select>
            </label>
          )}
          <button className="outline-btn" disabled={busy}>
            保存药品
          </button>
        </form>
      </details>
    </>
  )
}
