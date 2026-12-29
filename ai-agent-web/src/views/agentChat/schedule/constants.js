/** 定时任务前端常量与格式化。 */

export const FREQUENCY_OPTIONS = [
  { value: 'once', label: '单次' },
  { value: 'hourly', label: '每小时' },
  { value: 'daily', label: '每天' },
  { value: 'workdays', label: '工作日' },
  { value: 'weekly', label: '每周' },
  { value: 'monthly', label: '每月' }
]

export const WEEKDAY_OPTIONS = [
  { value: 1, label: '周一' },
  { value: 2, label: '周二' },
  { value: 3, label: '周三' },
  { value: 4, label: '周四' },
  { value: 5, label: '周五' },
  { value: 6, label: '周六' },
  { value: 7, label: '周日' }
]

const WEEKDAY_NAMES = {
  1: '周一',
  2: '周二',
  3: '周三',
  4: '周四',
  5: '周五',
  6: '周六',
  7: '周日'
}

export const TASK_STATE_META = {
  enabled: { label: '已启用', className: 'is-enabled' },
  paused: { label: '已暂停', className: 'is-paused' },
  completed: { label: '已结束', className: 'is-completed' }
}

export const RUN_STATE_META = {
  running: { label: '执行中', className: 'is-running' },
  success: { label: '成功', className: 'is-success' },
  failed: { label: '失败', className: 'is-failed' }
}

export const TRIGGER_KIND_LABELS = {
  timer: '定时',
  manual: '手动'
}

export const SCHEDULE_MODE_META = {
  chat: { label: '对话', className: 'is-chat' },
  work: { label: '工作', className: 'is-work' }
}

export const PROPOSAL_STATE_META = {
  pending: { label: '待确认', className: 'is-pending' },
  confirmed: { label: '已创建', className: 'is-confirmed' },
  cancelled: { label: '已取消', className: 'is-cancelled' },
  expired: { label: '已过期', className: 'is-expired' }
}

export function proposalStateMeta (state) {
  return PROPOSAL_STATE_META[state] || { label: state || '-', className: '' }
}

export function scheduleModeMeta (mode) {
  return SCHEDULE_MODE_META[mode] || SCHEDULE_MODE_META.chat
}

/** 周期中文文案，例如「每周 周五 17:30」「工作日 09:00」。 */
export function formatSchedule (spec) {
  if (!spec) return ''
  const time = spec.time || ''
  switch (spec.frequency) {
    case 'once':
      return '单次 ' + (spec.date || '') + ' ' + time
    case 'hourly': {
      const minute = time && time.indexOf(':') >= 0 ? time.split(':')[1] : '00'
      return '每小时 第 ' + Number(minute) + ' 分'
    }
    case 'daily':
      return '每天 ' + time
    case 'workdays':
      return '工作日 ' + time
    case 'weekly': {
      const days = Array.isArray(spec.weekdays) ? spec.weekdays : []
      const names = days.map(day => WEEKDAY_NAMES[day] || '').filter(Boolean).join('、')
      return '每周 ' + (names || '未选择') + ' ' + time
    }
    case 'monthly':
      return '每月 ' + (spec.monthDay || 1) + ' 日 ' + time
    default:
      return time
  }
}

export function taskStateMeta (state) {
  return TASK_STATE_META[state] || { label: state || '-', className: '' }
}

export function runStateMeta (state) {
  return RUN_STATE_META[state] || { label: state || '-', className: '' }
}

export function triggerKindLabel (kind) {
  return TRIGGER_KIND_LABELS[kind] || kind || '-'
}

export function truncateText (text, max) {
  const value = text == null ? '' : String(text)
  if (!max || value.length <= max) return value
  return value.slice(0, max) + '…'
}
