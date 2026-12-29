import { useEffect, useState } from 'react'
import { get, post, type User, type Patient } from '../api'
import { chart } from './navigation'
export function Finder({ cashier }: { cashier: boolean }) {
  const [term, setTerm] = useState(''),
    [rows, setRows] = useState<Patient[]>([]),
    [error, fail] = useState('')
  useEffect(() => {
    let live = true
    const timer = setTimeout(
      () =>
        get<Patient[]>('/patients?keyword=' + encodeURIComponent(term.trim()))
          .then((data) => {
            if (live) setRows(data)
          })
          .catch((e) => {
            if (live) fail(e.message)
          }),
      180,
    )
    return () => {
      live = false
      clearTimeout(timer)
    }
  }, [term])
  return (
    <>
      <h2>全局患者快搜</h2>
      <input
        autoFocus
        className="entry"
        placeholder="姓名、就诊卡号或手机号"
        value={term}
        onChange={(e) => {
          setTerm(e.target.value)
          setRows([])
          fail('')
        }}
      />
      {error && <p role="alert">{error}</p>}
      {rows.length === 0 && <p>暂无匹配记录</p>}
      {rows.map((row) => (
        <button
          className="search-row"
          disabled={cashier}
          key={row.id}
          onClick={() => chart(row.id)}
        >
          <b>{row.name}</b>
          {row.patientNo}
          <span>{cashier ? '仅供核对' : '打开全景'}</span>
        </button>
      ))}
    </>
  )
}
export const roles = {
  ADMIN: '管理员',
  DOCTOR: '医生',
  CASHIER: '收费员',
  PHARMACIST: '药师',
  PATIENT: '患者',
}
export function Administration() {
  const [rows, setRows] = useState<User[]>([]),
    [error, fail] = useState(''),
    [page, turn] = useState(1),
    [total, count] = useState(0)
  useEffect(() => {
    let live = true
    get<{ records: User[]; total: number }>('/admin/users?page=' + page)
      .then((data) => {
        if (live) {
          setRows(data.records)
          count(data.total)
        }
      })
      .catch((e) => {
        if (live) fail(e.message)
      })
    return () => {
      live = false
    }
  }, [page])
  return (
    <section className="panel">
      <h2>系统管理</h2>
      {error && <p role="alert">{error}</p>}
      <table className="clinical-table">
        <thead>
          <tr>
            <th>账号</th>
            <th>姓名</th>
            <th>角色</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.id}>
              <td>{r.username}</td>
              <td>{r.realName}</td>
              <td>{roles[r.role]}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <div className="actions">
        <button disabled={page <= 1} onClick={() => turn(page - 1)}>
          上一页
        </button>
        第 {page} 页，共 {total} 个账号
        <button disabled={page * 20 >= total} onClick={() => turn(page + 1)}>
          下一页
        </button>
      </div>
    </section>
  )
}
export function DutySelect({ refresh }: { refresh: () => void }) {
  const [busy, lock] = useState(false),
    [error, fail] = useState('')
  return (
    <>
      {Object.entries({ ON_DUTY: '上班打卡', PAUSED: '暂停接诊', OFF_DUTY: '下班离岗' }).map(
        ([onDutyStatus, name]) => (
          <button
            key={name}
            disabled={busy}
            onClick={async () => {
              lock(true)
              try {
                await post('/doctor/duty-status', { onDutyStatus })
                refresh()
              } catch (e) {
                fail((e as Error).message)
              } finally {
                lock(false)
              }
            }}
          >
            {name}
          </button>
        ),
      )}
      {error && <p role="alert">{error}</p>}
    </>
  )
}
