import { useId } from 'react'
import type { Step, Room } from '../../api'
import { Map } from 'lucide-react'
const palette = ['#198038', '#a45100', '#da1e28']
export default function FloorPlan({
  steps,
  rooms,
  queues,
}: {
  steps: Step[]
  rooms: Room[]
  queues: Record<number, number>
}) {
  const marker = useId()
  // 每层按科室分区排列，折线路径经中间换层通道，编号与推荐步骤保持一致。
  const floors = Math.max(3, ...steps.map((s) => s.floorNo))
  const width = Math.max(
    640,
    ...steps.map((s) => 64 + steps.filter((t) => t.floorNo === s.floorNo).length * 196),
  )
  const points = steps.map((s, i) => {
    const same = steps
      .filter((t) => t.floorNo === s.floorNo)
      .sort(
        (a, b) =>
          (rooms.find((r) => r.id === a.deptId)?.zoneIndex ?? 0) -
          (rooms.find((r) => r.id === b.deptId)?.zoneIndex ?? 0),
      )
    const col = same.indexOf(s)
    const x =
      same.length === 1
        ? s.floorNo === 2
          ? 472
          : 170
        : same.length === 2
          ? 170 + col * 302
          : 156 + col * 196
    const y = 55 + (floors - s.floorNo) * 102
    const room = rooms.find((r) => r.id === s.deptId)
    const count = queues[s.deptId] ?? s.queueAhead
    const load = count * (room?.avgServiceMinutes ?? s.serviceMinutes)
    return { i, x, y, room, count, color: palette[load >= 60 ? 2 : load >= 30 ? 1 : 0], step: s }
  })
  return (
    <section className="panel floor-plan">
      <div className="linehead">
        <h2>
          <Map size={18} />
          门诊楼导诊路线
        </h2>
        <div className="actions">
          {['低负荷', '中负荷', '高负荷'].map((s, i) => (
            <small key={s} style={{ color: palette[i] }}>
              ● {s}
            </small>
          ))}
        </div>
      </div>
      <div className="scroll-table">
        <svg
          style={{ minWidth: width }}
          viewBox={'0 0 ' + width + ' ' + (floors * 102 + 13)}
          role="img"
          aria-label="门诊楼检查路线"
        >
          <defs>
            <marker
              id={marker}
              markerWidth="6"
              markerHeight="6"
              viewBox="0 0 10 10"
              refX="8"
              refY="5"
              orient="auto-start-reverse"
            >
              <path d="M0 0 L10 5 L0 10Z" fill="#0f62fe" />
            </marker>
          </defs>
          {Array.from({ length: floors }, (_, i) => floors - i).map((n, i) => (
            <g key={n} transform={'translate(0 ' + (i * 102 + 6) + ')'}>
              <rect x="1" width={width - 2} height="96" fill="#f4f4f4" stroke="#e0e0e0" />
              <rect x="1" width="51" height="96" fill="#e0e0e0" />
              <text x="26" y="55" textAnchor="middle" fontWeight="700" fontSize="18">
                {n}F
              </text>
              <path
                d={'M60 46 H' + (width - 10) + ' M60 54 H' + (width - 10)}
                stroke="#fff"
                strokeWidth="6"
              />
              <path
                d="M283 2 v21 h-28 m106 0 h-17 v-21 M260 95 v-18 h26 m57 0 h20 v18"
                stroke="#c6c6c6"
                fill="none"
              />
            </g>
          ))}
          {points.slice(1).map(({ x, y, i }) => {
            const prev = points[i - 1],
              lane = 297 + (i % 5) * 10
            const sameSide = prev.x === x
            const d =
              prev.y === y
                ? 'M' +
                  (prev.x + Math.sign(x - prev.x) * 86) +
                  ' ' +
                  y +
                  ' H' +
                  (x - Math.sign(x - prev.x) * 88)
                : sameSide
                  ? 'M' +
                    prev.x +
                    ' ' +
                    (prev.y + Math.sign(y - prev.y) * 35) +
                    ' V' +
                    (y - Math.sign(y - prev.y) * 38)
                  : 'M' +
                    (prev.x + (prev.x < lane ? 85 : -85)) +
                    ' ' +
                    prev.y +
                    ' H' +
                    lane +
                    ' V' +
                    y +
                    ' H' +
                    (x + (x < lane ? 88 : -88))
            return (
              <path
                key={i}
                d={d}
                fill="none"
                strokeWidth="3"
                stroke="#0f62fe"
                markerEnd={'url(#' + marker + ')'}
              />
            )
          })}
          {points.map(({ i, x, y, room, count, color, step }) => (
            <g key={step.examCode} transform={'translate(' + x + ' ' + y + ')'}>
              <rect x="-83" y="-34" width="166" height="68" fill="white" stroke={color} />
              <rect x="-82" y="-33" width="164" height="66" fill={color} opacity=".07" />
              <circle cx="-60" cy="-10" r="13" fill="#0f62fe" />
              <text x="-60" y="-5" fontWeight="bold" textAnchor="middle" fill="white">
                {i + 1}
              </text>
              <text x="-39" y="-6" fontSize="14" fontWeight="bold">
                {room?.name ?? step.examName}
              </text>
              <text x="0" textAnchor="middle" y="20" fill={color} fontSize="13">
                {count} 人排队 · 等待 {step.waitMinutes} 分
              </text>
            </g>
          ))}
        </svg>
      </div>
      <ol>
        {steps.map((s, i) => (
          <li className="route-line" key={s.examCode}>
            <b>{i + 1}</b>
            <span>{s.examName}</span>
            <small>
              步行 {s.walkMinutes}　等待 {s.waitMinutes}　准备 {s.prepMinutes}　检查{' '}
              {s.serviceMinutes} 分钟
            </small>
          </li>
        ))}
      </ol>
    </section>
  )
}
