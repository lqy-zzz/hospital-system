import { Construction } from 'lucide-react'

export function Pending({ title, task, branch }: { title: string; task: string; branch: string }) {
  return (
    <section className="panel mx-auto max-w-xl mt-14 text-center space-y-4">
      <Construction className="mx-auto text-sky-600" size={38} />
      <h2>{title} · 页面开发中</h2>
      <p>{task}</p>
      <p className="muted break-all">
        开发分支 {branch}
        <br />
        任务说明见该分支的 TASK_ASSIGNMENT.md
      </p>
    </section>
  )
}
