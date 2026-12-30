import { ExamActions } from './ExamActions'
import { go } from '../layouts/navigation'
import { useFlow, stamp } from './flow'
type Visit = {
  id: number
  department: string
  doctorName: string
  workDate: string
  queueNumber: number
  status: string
  payment: string
  paidTotal: number
  dueTotal: number
  diagnosis?: string
  advice?: string
}
type Exam = {
  orderId: number
  appointmentDate?: string
  refundAmount?: number
  id: number
  regId: number
  examName: string
  room: string
  price?: number | null
  floorNo: number
  status: string
  reportText?: string
  finishedAt?: string
  reporter?: string
}
type Rx = {
  doseCount?: number
  preparation?: string
  id: number
  regId: number
  rxNo: string
  pharmacyType: 'WEST' | 'TCM'
  status: string
  reviewNote?: string
  dispensedAt?: string
}
type Journey = { visits: Visit[]; exams: Exam[]; prescriptions: Rx[] }
const money = (value: number) => '¥' + Number(value).toFixed(2)
const labels: Record<string, string> = {
  RESCHEDULED: '已改约',
  CANCELLED: '已取消',
  WAITING: '等待医生叫号',
  IN_CONSULT: '医生接诊中',
  WAIT_EXAM: '等待检查报告',
  RETURN_WAIT: '等待原医生复诊',
  COMPLETED: '医生已完成接诊',
  PENDING_PAY: '待缴费',
  PENDING: '待签到 · 已保留排队资格',
  READY: '已签到 · 等待叫号',
  MISSED: '未到场 · 请重新签到',
  CALLED: '已叫号，请到检查室',
  DONE: '已完成',
  PENDING_REVIEW: '待药师审方',
  RETURNED: '药师已退回医生处理',
  PAID: '已缴费，请到药房取药',
  DISPENSED: '已发药',
}
function VisitCard({
  visit: v,
  exams,
  rx,
  refresh,
}: {
  refresh: () => Promise<void>
  visit: Visit
  exams: Exam[]
  rx: Rx[]
}) {
  const unpaid = v.payment === 'UNPAID',
    pay = unpaid || [...exams, ...rx].some((i) => i.status === 'PENDING_PAY')
  const route = exams.some((e) => ['PENDING', 'READY', 'MISSED', 'CALLED'].includes(e.status))
  const future = exams.find((e) => e.status === 'RESCHEDULED')
  const actions = exams.filter(
    (e, i) =>
      ['PENDING', 'READY', 'MISSED', 'RESCHEDULED'].includes(e.status) &&
      !exams.some((x) => x.orderId === e.orderId && x.status === 'CALLED') &&
      exams.findIndex(
        (x) =>
          x.orderId === e.orderId &&
          ['PENDING', 'READY', 'MISSED', 'RESCHEDULED'].includes(x.status),
      ) === i,
  )
  const activeRx = rx.find((x) => x.status !== 'DISPENSED')
  const complete = v.status === 'COMPLETED' && !activeRx && !pay && !route && !future
  const next = unpaid
    ? '请先缴挂号费'
    : v.status === 'RETURN_WAIT'
      ? '请回原诊室等候复诊，无需重新挂号'
      : pay
        ? '有待缴费用'
        : route
          ? '请按实时路线完成检查'
          : future
            ? '请于 ' + future.appointmentDate + ' 前往检查'
            : v.status === 'COMPLETED'
              ? activeRx
                ? labels[activeRx.status]
                : '本次就诊已完成'
              : labels[v.status]
  return (
    <section className="panel mb-5 space-y-4">
      <div className="linehead flex-wrap gap-3">
        <div>
          <h2>
            {v.department}　{v.doctorName}
          </h2>
          <p className="hint mt-1">
            {v.workDate}　门诊 {v.queueNumber} 号
          </p>
        </div>
        <strong className={complete ? 'text-green-700' : 'text-blue-700'}>{next}</strong>
      </div>
      <p className="hint">
        已缴合计 {money(v.paidTotal)} · 待缴合计 {money(v.dueTotal)}
      </p>
      <div className="actions">
        {pay && (
          <button className="solid" onClick={() => go('/billing')}>
            去缴费
          </button>
        )}
        {route && (
          <button className="solid" onClick={() => go('/scheduling')}>
            查看实时检查路线
          </button>
        )}
      </div>
      <div className="border-t border-gray-200 pt-3">
        <h3>挂号与接诊</h3>
        <p>{unpaid ? '待缴挂号费' : '挂号已缴费 · ' + labels[v.status]}</p>
        {v.diagnosis && <p className="break-all">诊断　{v.diagnosis}</p>}
        {v.advice && <p className="break-all">医嘱　{v.advice}</p>}
      </div>
      {!!exams.length && (
        <div className="border-t border-gray-200 pt-3 space-y-3">
          <h3>
            检查与报告　{exams.filter((i) => i.status === 'DONE').length} / {exams.length}
          </h3>
          {exams.map((e) => (
            <div key={e.id}>
              <div className="linehead flex-wrap">
                <b>{e.examName}</b>
                <span className="badge blue">{labels[e.status]}</span>
              </div>
              <p className="hint">
                {e.room} · {e.floorNo} 楼 ·{' '}
                {e.price == null ? '历史单项价格未留存' : money(e.price)}
              </p>
              {e.status === 'CANCELLED' &&
                e.refundAmount != null &&
                exams.find((x) => x.orderId === e.orderId && x.status === 'CANCELLED') === e && (
                  <p>该单已退 {money(e.refundAmount)}</p>
                )}
              {actions.includes(e) && (
                <>
                  <p className="hint">
                    改约会撤销本单未检项目的签到，保留原缴费顺序。退费请联系收费窗口。
                  </p>
                  <ExamActions id={e.orderId} date={e.appointmentDate} refresh={refresh} />
                </>
              )}
              {e.reportText && (
                <div className="bg-gray-50 p-3 mt-2 border-l-2 border-teal-700">
                  <p className="whitespace-pre-wrap break-all">{e.reportText}</p>
                  <small>
                    报告人　{e.reporter}　{stamp(e.finishedAt)}
                  </small>
                </div>
              )}
            </div>
          ))}
        </div>
      )}
      {!!rx.length && (
        <div className="border-t border-gray-200 pt-3 space-y-2">
          <h3>处方与取药</h3>
          {rx.map((x) => (
            <div key={x.id}>
              <div className="linehead flex-wrap">
                <span className="break-all">
                  {x.rxNo} · {x.pharmacyType === 'TCM' ? '中药房' : '西药房'}
                </span>
                <b>
                  {labels[x.status]}　{stamp(x.dispensedAt)}
                </b>
              </div>
              {x.doseCount && (
                <p className="break-all">
                  共 {x.doseCount} 剂 · 煎服方式　{x.preparation}
                </p>
              )}
              {x.reviewNote && <p className="hint break-all">药师意见　{x.reviewNote}</p>}
            </div>
          ))}
        </div>
      )}
    </section>
  )
}
export default function JourneyPage() {
  const { data, header, refresh } = useFlow<Journey>('/scheduling/journey')
  return (
    <>
      {header('我的就诊', '按挂号记录查看候诊、检查报告、复诊和取药进度。每 10 秒自动更新。')}
      {data?.visits.length === 0 && (
        <section className="panel space-y-4">
          <h2>暂无就诊记录</h2>
          <button className="solid" onClick={() => go('/registration')}>
            去挂号
          </button>
        </section>
      )}
      {data?.visits.map((v) => (
        <VisitCard
          key={v.id}
          visit={v}
          refresh={refresh}
          exams={data.exams.filter((e) => e.regId === v.id)}
          rx={data.prescriptions.filter((r) => r.regId === v.id)}
        />
      ))}
    </>
  )
}
