import { useEffect, useRef, useState, type FormEvent } from 'react'
import ExamManagement from './ExamManagement'
import ClinicManagement, { type Unit } from './ClinicManagement'
import { Plus } from 'lucide-react'
import { get, post, type User, type Patient } from '../api'
import { chart } from './navigation'
export function Finder({ cashier, exact }: { cashier: boolean; exact: boolean }) {
  const [term, setTerm] = useState(''),
    [rows, setRows] = useState<Patient[]>([]),
    [error, fail] = useState('')
  useEffect(() => {
    let live = true
    if (cashier && !term.trim()) return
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
  }, [term, cashier])
  return (
    <>
      <h2>全局患者快搜</h2>
      {(cashier || exact) && <p className="hint">请按姓名、就诊卡号或手机号精确检索</p>}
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
          disabled={cashier || row.canDetail === false}
          key={row.id}
          onClick={() => chart(row.id)}
        >
          <b>{row.name}</b>
          {row.patientNo}
          <span>{cashier || row.canDetail === false ? '仅供核对' : '打开全景'}</span>
        </button>
      ))}
    </>
  )
}
export const roles = {
  ADMIN: '管理员',
  DOCTOR: '医生',
  CASHIER: '收费员',
  TECH: '医技人员',
  PHARMACIST: '药师',
  PATIENT: '患者',
}
type ManagedUser = User & { enabled: boolean; pendingReview: boolean; deptId: number | null }

const unitTypes: Partial<Record<User['role'], string>> = {
  DOCTOR: 'OUTPATIENT',
  TECH: 'EXAM',
  PHARMACIST: 'PHARMACY',
  CASHIER: 'CASHIER',
}

function AccountAction({
  user,
  deleting,
  units,
  close,
  refresh,
}: {
  user: ManagedUser
  deleting: boolean
  units: Unit[]
  close: () => void
  refresh: () => void
}) {
  const dialog = useRef<HTMLDialogElement>(null)
  const [unit, setUnit] = useState('')
  const [confirmation, confirm] = useState('')
  const [code, show] = useState<{ code: string; expiresInMinutes: number } | null>(null)
  const [error, fail] = useState('')
  const [busy, lock] = useState(false)
  const pending = user.pendingReview
  useEffect(() => {
    dialog.current?.showModal()
  }, [])
  async function act(approve?: boolean) {
    if (approve === false && !window.confirm('确定驳回本次申请？申请资料将清除，员工可重新注册。'))
      return
    lock(true)
    fail('')
    try {
      const path = '/admin/users/' + user.id
      if (deleting) {
        await post(path + '/delete', { username: confirmation })
        refresh()
        close()
      } else if (pending) {
        await post(path + '/review', { approve, deptId: approve ? Number(unit) : null })
        refresh()
        close()
      } else {
        show(await post<{ code: string; expiresInMinutes: number }>(path + '/reset-code', {}))
      }
    } catch (e) {
      fail((e as Error).message)
    } finally {
      lock(false)
    }
  }
  return (
    <dialog
      ref={dialog}
      className="overlay"
      aria-labelledby="account-action"
      onCancel={(e) => {
        e.preventDefault()
        if (!busy) close()
      }}
    >
      <div>
        <h2 id="account-action">
          {deleting ? '删除账号' : pending ? '审核员工申请' : '发放重置码'}
        </h2>
        <p className="break-all">
          {user.realName} · {roles[user.role]} · {user.username}
        </p>
        {deleting ? (
          <>
            <p className="my-3">
              删除后无法恢复登录，当前会话和重置码将失效。原手机号可重新注册。
              {user.role === 'PATIENT'
                ? '该患者的挂号费、检查费和处方费账单将一并删除，挂号和实收统计会同步更新。历史病历保留，不转给新账号。'
                : '历史病历和患者账单保留。'}
              {user.role === 'DOCTOR' && '该医生今天及以后的排班也将关闭。'}
            </p>
            <label>
              请输入上方账号以确认删除
              <input
                className="entry mt-2 w-full"
                value={confirmation}
                autoComplete="off"
                disabled={busy}
                onChange={(e) => confirm(e.target.value)}
              />
            </label>
          </>
        ) : pending ? (
          <>
            <p className="hint my-3">
              请当面核实员工身份、手机号及岗位后分配科室。
              {user.role === 'DOCTOR' && '审核通过后，系统会自动安排未来 7 天的出诊班次。'}
            </p>
            <label>
              所属科室
              <select
                className="entry ml-2 max-w-full"
                value={unit}
                onChange={(e) => setUnit(e.target.value)}
                disabled={busy}
              >
                <option value="">请选择科室</option>
                {units
                  .filter((u) => u.enabled && u.deptType === unitTypes[user.role])
                  .map((u) => (
                    <option key={u.id} value={u.id}>
                      {u.name}
                    </option>
                  ))}
              </select>
            </label>
          </>
        ) : code ? (
          <>
            <p className="my-3">
              请将重置码单独交给本人。仅显示一次，{code.expiresInMinutes} 分钟内有效。
            </p>
            <output className="block select-all bg-gray-100 p-3 break-all font-mono text-lg">
              {code.code}
            </output>
          </>
        ) : (
          <p className="my-3">
            请先当面核验账号持有人身份。生成新码会作废上次发放的重置码，密码修改后原登录会话将失效。
          </p>
        )}
        {error && <p role="alert">{error}</p>}
        <div className="actions pt-4">
          <button className="outline-btn" disabled={busy} onClick={close}>
            {code ? '关闭' : '取消'}
          </button>
          {pending && (
            <>
              <button className="textlink" disabled={busy} onClick={() => act(false)}>
                驳回申请
              </button>
              <button className="solid" disabled={!unit || busy} onClick={() => act(true)}>
                审核通过
              </button>
            </>
          )}
          {deleting && (
            <button
              className="solid delete-account"
              disabled={busy || confirmation !== user.username}
              onClick={() => act()}
            >
              确认删除
            </button>
          )}
          {!deleting && !pending && !code && (
            <button className="solid" disabled={busy} onClick={() => act()}>
              已核验身份，生成重置码
            </button>
          )}
        </div>
      </div>
    </dialog>
  )
}
function ClinicForm({
  current,
  close,
  onCreated,
}: {
  current?: Unit
  close: () => void
  onCreated: (unit: Unit) => void
}) {
  const dialog = useRef<HTMLDialogElement>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  useEffect(() => {
    dialog.current?.showModal()
  }, [])

  async function create(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    const form = new FormData(event.currentTarget)
    const name = String(form.get('name')).trim()
    const building = String(form.get('building')).trim()
    if (!name || !building) return setError('请填写门诊名称和楼栋。')
    setBusy(true)
    setError('')
    try {
      const unit = await post<Unit>('/departments', {
        id: current?.id,
        name,
        building,
        deptType: 'OUTPATIENT',
        floorNo: Number(form.get('floorNo')),
        zoneIndex: Number(form.get('zoneIndex')),
        avgServiceMinutes: Number(form.get('avgServiceMinutes')),
        amMinutes: Number(form.get('amMinutes')),
        pmMinutes: Number(form.get('pmMinutes')),
        returnPercent: Number(form.get('returnPercent')),
      })
      onCreated(unit)
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <dialog
      ref={dialog}
      className="overlay"
      aria-labelledby="new-clinic-title"
      onCancel={(e) => {
        e.preventDefault()
        if (!busy) close()
      }}
    >
      <form onSubmit={create}>
        <h2 id="new-clinic-title">{current ? '编辑门诊' : '新增门诊'}</h2>
        <p className="hint my-3">
          {current
            ? '调整平均接诊时长仅影响之后新排的班次。'
            : '创建后即可分配医生，审核通过后系统自动排班放号。'}
        </p>
        <fieldset className="grid min-w-0 gap-4" disabled={busy}>
          <label>
            门诊名称
            <input
              name="name"
              defaultValue={current?.name}
              className="entry mt-1"
              required
              maxLength={60}
              placeholder="例如，儿科门诊"
            />
          </label>
          <label>
            楼栋
            <input
              name="building"
              className="entry mt-1"
              required
              maxLength={30}
              defaultValue={current?.building ?? '门诊楼'}
            />
          </label>
          <div className="grid grid-cols-2 gap-4">
            <label>
              楼层
              <input
                name="floorNo"
                type="number"
                className="entry mt-1"
                required
                min={1}
                max={99}
                defaultValue={current?.floorNo ?? 1}
              />
            </label>
            <label>
              分区（1–10）
              <input
                name="zoneIndex"
                type="number"
                className="entry mt-1"
                required
                min={1}
                max={10}
                defaultValue={current?.zoneIndex ?? 1}
              />
            </label>
          </div>
          <label>
            平均接诊时长（分钟）
            <input
              name="avgServiceMinutes"
              className="entry mt-1"
              type="number"
              min={1}
              max={1440}
              required
              defaultValue={current?.avgServiceMinutes ?? 10}
            />
          </label>
          <div className="grid grid-cols-3 gap-2">
            {(
              [
                ['amMinutes', '上午时长（分）', 30, 300, 180],
                ['pmMinutes', '下午时长（分）', 30, 240, 180],
                ['returnPercent', '复诊预留（%）', 0, 50, 10],
              ] as const
            ).map(([key, label, min, max, def]) => (
              <label key={key}>
                {label}
                <input
                  className="entry mt-1"
                  type="number"
                  name={key}
                  min={min}
                  max={max}
                  defaultValue={current?.[key] ?? def}
                  required
                />
              </label>
            ))}
          </div>
          {error && <p role="alert">{error}</p>}
          <div className="actions justify-end">
            <button type="button" className="outline-btn" onClick={close}>
              取消
            </button>
            <button type="submit" className="solid">
              {busy ? '正在保存…' : current ? '保存修改' : '创建门诊'}
            </button>
          </div>
        </fieldset>
      </form>
    </dialog>
  )
}

export function Administration() {
  const [adding, setAdding] = useState(false)
  const [editing, edit] = useState<Unit>()
  const [section, setSection] = useState('accounts')
  const manage = section === 'clinics'
  function refresh(message: string) {
    notify(message)
    reload((n) => n + 1)
    window.dispatchEvent(new Event('his:departments'))
  }
  const [rows, setRows] = useState<ManagedUser[]>([]),
    [units, setUnits] = useState<Unit[]>([]),
    [selected, select] = useState<{ user: ManagedUser; deleting: boolean } | null>(null),
    [notice, notify] = useState(''),
    [revision, reload] = useState(0),
    [error, fail] = useState(''),
    [page, turn] = useState(1),
    [total, count] = useState(0)
  useEffect(() => {
    let live = true
    fail('')
    Promise.all([
      get<{ records: ManagedUser[]; total: number }>('/admin/users?page=' + page),
      get<Unit[]>('/departments'),
    ])
      .then(([data, departments]) => {
        if (live) {
          if (!data.records.length && page > 1) {
            turn(page - 1)
            return
          }
          setUnits(departments)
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
  }, [page, revision])
  return (
    <section className="panel">
      <div className="flex items-center justify-between gap-3">
        <h2>系统管理</h2>
        {section !== 'exams' && (
          <button
            className="solid"
            onClick={() => {
              notify('')
              setAdding(true)
            }}
          >
            <Plus size={16} aria-hidden="true" />
            新增门诊
          </button>
        )}
      </div>
      <div className="actions mt-4">
        <button
          className={section === 'accounts' ? 'solid' : 'outline-btn'}
          aria-pressed={section === 'accounts'}
          onClick={() => {
            setSection('accounts')
            notify('')
          }}
        >
          账号管理
        </button>
        <button
          className={manage ? 'solid' : 'outline-btn'}
          aria-pressed={manage}
          onClick={() => {
            setSection('clinics')
            notify('')
            reload((n) => n + 1)
          }}
        >
          门诊管理
        </button>
        <button
          className={section === 'exams' ? 'solid' : 'outline-btn'}
          aria-pressed={section === 'exams'}
          onClick={() => {
            setSection('exams')
            notify('')
          }}
        >
          检查项目管理
        </button>
      </div>
      {(adding || editing) && (
        <ClinicForm
          current={editing}
          close={() => {
            setAdding(false)
            edit(undefined)
          }}
          onCreated={(unit) => {
            setAdding(false)
            edit(undefined)
            refresh((editing ? '已更新' : '已创建') + '「' + unit.name + '」')
          }}
        />
      )}
      {notice && <p role="status">{notice}</p>}
      {error && <p role="alert">{error}</p>}
      {section === 'exams' ? (
        <ExamManagement />
      ) : manage ? (
        <ClinicManagement units={units} edit={edit} refresh={refresh} />
      ) : (
        <>
          <div className="actions">
            <p className="hint">员工通过身份审核后方可登录。发放重置码前请核对账号和姓名。</p>
            <button className="textlink" onClick={() => reload((n) => n + 1)}>
              刷新列表
            </button>
          </div>
          {selected && (
            <AccountAction
              user={selected.user}
              deleting={selected.deleting}
              units={units}
              close={() => select(null)}
              refresh={() => {
                if (selected.deleting) {
                  setRows((list) => list.filter((r) => r.id !== selected.user.id))
                  notify(
                    selected.user.role === 'PATIENT'
                      ? '账号已删除，患者账单已同步删除。'
                      : '账号已删除，历史业务记录已保留。',
                  )
                }
                reload((n) => n + 1)
              }}
            />
          )}

          <div className="overflow-x-auto">
            <table className="clinical-table">
              <thead>
                <tr>
                  <th>账号</th>
                  <th>姓名</th>
                  <th>角色</th>
                  <th>所属科室</th>
                  <th>状态</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((r) => (
                  <tr key={r.id}>
                    <td>{r.username}</td>
                    <td>{r.realName}</td>
                    <td>{roles[r.role]}</td>
                    <td>{units.find((u) => u.id === r.deptId)?.name ?? '—'}</td>
                    <td>{r.pendingReview ? '待审核' : r.enabled ? '已启用' : '已停用'}</td>
                    <td>
                      {r.role !== 'ADMIN' ? (
                        <div className="actions">
                          {(r.pendingReview || r.enabled) && (
                            <button
                              className="textlink"
                              onClick={() => {
                                notify('')
                                select({ user: r, deleting: false })
                              }}
                            >
                              {r.pendingReview ? '审核申请' : '发放重置码'}
                            </button>
                          )}
                          {!r.pendingReview && (
                            <button
                              className="textlink delete-account"
                              onClick={() => {
                                notify('')
                                select({ user: r, deleting: true })
                              }}
                            >
                              删除账号
                            </button>
                          )}
                        </div>
                      ) : (
                        '—'
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="actions">
            <button disabled={page <= 1} onClick={() => turn(page - 1)}>
              上一页
            </button>
            第 {page} 页，共 {total} 个账号
            <button disabled={page * 20 >= total} onClick={() => turn(page + 1)}>
              下一页
            </button>
          </div>
        </>
      )}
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
                if (onDutyStatus === 'ON_DUTY') {
                  const summary = await get<{ remainQuota: number }>('/doctor/summary')
                  if (summary.remainQuota === 0)
                    window.alert('您今日暂无排班号源，患者暂时无法挂号，请联系管理员放号')
                }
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
