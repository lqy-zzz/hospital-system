import { useEffect, useState, type FormEvent } from 'react'
import { get, post, type Drug } from '../../api'

type Inventory = Drug & { stockQty: number; safetyStock: number; lowStock: boolean }
type Pending = {
  prescription: { id: number; rxNo: string; patientId: number }
  items: { id: number; drugName: string; qty: number; dosageUsage: string }[]
}

export default function Pharmacy() {
  const [drugs, setDrugs] = useState<Inventory[]>([])
  const [pending, setPending] = useState<Pending[]>([])
  const [busy, setBusy] = useState(true)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')

  async function refresh() {
    setBusy(true)
    try {
      const [inventory, prescriptions] = await Promise.all([
        get<Inventory[]>('/pharmacy/drugs'),
        get<Pending[]>('/pharmacy/prescriptions/pending'),
      ])
      setDrugs(inventory)
      setPending(prescriptions)
    } catch (e) {
      setError((prior) => [prior, (e as Error).message].filter(Boolean).join('。'))
      setPending([])
      setDrugs([])
    } finally {
      setBusy(false)
    }
  }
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
      ? { id: drug.id, stockQty }
      : {
          ...Object.fromEntries(values),
          stockQty,
          price: Number(values.get('price')),
          safetyStock: Number(values.get('safetyStock')),
          maxSingleDose: Number(values.get('maxSingleDose')),
        }
    if (await write('/pharmacy/drugs', input, drug ? drug.name + ' 已补货' : '药品已新增')) form.reset()
  }
  return (
    <>
      <div className="pagehead">
        <h1>药房管理</h1>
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
      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
      <section className="panel space-y-3">
        <h2>待发处方复核</h2>
        {busy && <p>正在更新…</p>}
        {!busy && !error && !pending.length && <p>暂无待发处方</p>}
        {pending.map(({ prescription: rx, items }) => (
          <article className="border-t py-3 space-y-2" key={rx.id}>
            <b>{rx.rxNo}</b> · 患者 #{rx.patientId}
            <ul>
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
                  void write('/pharmacy/prescriptions/' + rx.id + '/dispense', {}, rx.rxNo + ' 已发药')
              }}
            >
              确认发药
            </button>
          </article>
        ))}
      </section>
      <section className="panel mt-5 space-y-3">
        <h2>药品库存</h2>
        {drugs.map((drug) => (
          <form
            className="flex flex-wrap gap-3 items-center border-t py-3"
            key={drug.id}
            onSubmit={(e) => supply(e, drug)}
          >
            <b>{drug.name}</b>
            <span>{drug.spec}</span>
            <span>
              库存 {drug.stockQty} {drug.unit}
            </span>
            <span>安全线 {drug.safetyStock}</span>
            {drug.lowStock && <strong className="text-amber-700">低库存</strong>}
            <label className="field">
              补货数量{' '}
              <input className="w-20" type="number" name="stockQty" min="1" step="1" required />
            </label>
            <button className="outline-btn" disabled={busy}>
              补货
            </button>
          </form>
        ))}
      </section>
      <details className="panel mt-5">
        <summary>新增药品</summary>
        <form className="mt-4 grid gap-3 sm:grid-cols-2" onSubmit={(e) => supply(e)}>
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
          <button className="outline-btn" disabled={busy}>
            保存药品
          </button>
        </form>
      </details>
    </>
  )
}
