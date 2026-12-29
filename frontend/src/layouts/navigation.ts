import {
  Activity,
  ShieldAlert,
  ScrollText,
  Pill,
  Route,
  Receipt,
  History,
  ClipboardList,
} from 'lucide-react'
export function go(path: string) {
  history.pushState({}, '', path)
  window.dispatchEvent(new PopStateEvent('popstate'))
}
export function chart(id: number) {
  go('/patients/' + id + '/chart')
}
export const sections = [
  ['患者概览', ClipboardList],
  ['生命体征', Activity],
  ['过敏与风险', ShieldAlert],
  ['电子病历', ScrollText],
  ['处方与医嘱', Pill],
  ['检查与导诊路线', Route],
  ['收费账单', Receipt],
  ['就诊时间轴', History],
] as const
export const priority = { URGENT: '紧急', PRIORITY: '优先', NORMAL: '常规' }
export const duty = { ON_DUTY: '在岗', PAUSED: '暂停接诊', OFF_DUTY: '离岗' }
