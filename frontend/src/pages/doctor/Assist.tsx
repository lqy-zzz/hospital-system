import { useState } from 'react'
import { post, type CurrentConsultation, type DoctorQueueItem } from '../../api'
import type { ProfileDetail } from '../patient'
import { priority } from '../../layouts/navigation'
import { measurements, type Vital } from './Vitals'
export type Context = {
  profile: ProfileDetail
  v?: Vital
  current?: CurrentConsultation
  waiting?: DoctorQueueItem
  refresh: () => void
}
type Draft = { s: string; o: string; a: string; p: string; risks: string[]; source: string }
type Advice = {
  department: string
  priority: keyof typeof priority
  risks: string[]
  summary: string
  source: string
}
function payload({ profile, v }: Context, symptoms: string) {
  return {
    symptoms,
    allergyTags: profile.allergyTags,
    vitals: measurements(v),
    age: age(profile.birthDate),
  }
}
export function age(birth: string | null) {
  if (!birth) return
  const now = new Date(),
    d = new Date(birth + 'T00:00:00')
  return (
    now.getFullYear() -
    d.getFullYear() -
    Number(
      now.getMonth() < d.getMonth() ||
        (now.getMonth() === d.getMonth() && now.getDate() < d.getDate()),
    )
  )
}
const warning = (
  <p className="caution">
    AI 辅助建议，仅供参考，须医生确认并经过后端规则护栏。实训数据请勿填写真实个人信息。
  </p>
)
export function Assistant(ctx: Context) {
  const [symptoms, set] = useState(''),
    [result, display] = useState<Advice>(),
    [busy, lock] = useState(false),
    [error, fail] = useState(''),
    [notice, show] = useState('')
  async function run(apply = false) {
    lock(true)
    fail('')
    show('')
    try {
      if (apply && ctx.waiting && result) {
        await post('/doctor/registrations/' + ctx.waiting.id + '/priority', {
          priority: result.priority,
        })
        show('已更新此挂号的分诊优先级')
        ctx.refresh()
      } else display(await post<Advice>('/ai/triage', payload(ctx, symptoms)))
    } catch (e) {
      fail((e as Error).message)
    } finally {
      lock(false)
    }
  }
  return (
    <>
      {warning}
      <label>
        患者自述
        <textarea
          maxLength={500}
          disabled={busy}
          placeholder="请记录症状、部位及持续时间"
          value={symptoms}
          onChange={(e) => {
            set(e.target.value)
            display(undefined)
            show('')
          }}
        />
      </label>
      <button className="solid" disabled={busy || !symptoms.trim()} onClick={() => run()}>
        生成预问诊摘要
      </button>
      {result && (
        <section className="panel">
          <h2>分诊建议</h2>
          <p>{result.summary}</p>
          <p className="rowline">
            <span className={'badge ' + result.priority}>{priority[result.priority]}</span>{' '}
            {result.department}
          </p>
          {result.risks.map((r) => (
            <p key={r}>{r}</p>
          ))}
          <small>{result.source}</small>
          {ctx.waiting && (
            <button className="outline-btn" disabled={busy || !!notice} onClick={() => run(true)}>
              医生确认并更新 {ctx.waiting.queueNumber} 号优先级
            </button>
          )}
        </section>
      )}
      {notice && <p role="status">{notice}</p>}
      {error && <p role="alert">{error}</p>}
    </>
  )
}
export function Note(ctx: Context) {
  const { current } = ctx
  const [note, set] = useState({
    chiefComplaint: current?.record?.chiefComplaint ?? '',
    presentIllness: current?.record?.presentIllness ?? '',
    diagnosis: current?.record?.diagnosis ?? '',
    advice: current?.record?.advice ?? '',
  })
  const [busy, lock] = useState(false),
    [error, fail] = useState(''),
    [notice, show] = useState(''),
    [draft, display] = useState<Draft>(),
    [review, check] = useState(false)
  if (!current) return <p>请先叫号接诊此患者，再填写病历。</p>
  const regId = current.id
  async function submit(ai: boolean) {
    lock(true)
    fail('')
    show('')
    try {
      if (ai) {
        const result = await post<Draft>('/ai/soap-draft', payload(ctx, note.chiefComplaint))
        display(result)
        check(false)
        set({
          ...note,
          presentIllness: [note.presentIllness, result.s, result.o].filter(Boolean).join('\n'),
          advice: note.advice || result.p,
        })
      } else {
        await post('/doctor/records', { ...note, regId })
        show('病历已保存')
        ctx.refresh()
      }
    } catch (e) {
      fail((e as Error).message)
    } finally {
      lock(false)
    }
  }
  return (
    <>
      {warning}
      <fieldset disabled={busy}>
        <label>
          主诉 *
          <textarea
            maxLength={500}
            value={note.chiefComplaint}
            onChange={(e) => {
              set({ ...note, chiefComplaint: e.target.value })
              show('')
              check(false)
            }}
            placeholder="记录患者自述"
          />
        </label>
        <button
          className="textlink"
          disabled={!note.chiefComplaint.trim() || !!draft}
          onClick={() => submit(true)}
        >
          AI 生成 SOAP 草稿
        </button>
        {draft && (
          <div className="caution">
            {draft.a}。{draft.risks.join('，')}（{draft.source}）
          </div>
        )}
        {(
          [
            ['presentIllness', '现病史与客观体征'],
            ['diagnosis', '诊断 *'],
            ['advice', '医嘱'],
          ] as const
        ).map(([k, label]) => (
          <label key={k}>
            {label}
            <textarea
              maxLength={k === 'diagnosis' ? 300 : k === 'advice' ? 500 : 5000}
              value={note[k]}
              onChange={(e) => {
                set({ ...note, [k]: e.target.value })
                show('')
                check(false)
              }}
            />
          </label>
        ))}
        {draft && (
          <label className="check">
            <input type="checkbox" checked={review} onChange={(e) => check(e.target.checked)} />
            已复核草稿并确认诊断和医嘱
          </label>
        )}
        <button
          className="solid"
          disabled={!note.diagnosis.trim() || !note.chiefComplaint.trim() || (!!draft && !review)}
          onClick={() => submit(false)}
        >
          保存病历
        </button>
      </fieldset>
      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
    </>
  )
}
