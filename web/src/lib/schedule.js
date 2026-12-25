export const WEEKDAY_NAMES = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']
export const MAX_WEEK = 30

// 每节课的默认起止时间（用于周课表左侧时间轴）
export const SECTION_TIMES = [
  { start: '08:00', end: '08:45' },
  { start: '08:50', end: '09:35' },
  { start: '09:55', end: '10:40' },
  { start: '10:45', end: '11:30' },
  { start: '13:30', end: '14:15' },
  { start: '14:20', end: '15:05' },
  { start: '15:25', end: '16:10' },
  { start: '16:15', end: '17:00' },
  { start: '19:00', end: '19:45' },
  { start: '19:50', end: '20:35' },
  { start: '20:45', end: '21:30' },
  { start: '21:35', end: '22:20' }
]

export function defaultSectionTimes() {
  return SECTION_TIMES.map((t) => ({ ...t }))
}

export function sectionTime(section, times) {
  const list = Array.isArray(times) && times.length ? times : SECTION_TIMES
  const t = list[Number(section) - 1]
  return { start: (t && t.start) || '', end: (t && t.end) || '' }
}

/**
 * 把 "HH:mm" 转成自 0 点起的分钟数；格式不合法返回 null。
 */
export function timeToMinutes(value) {
  const m = /^(\d{1,2}):(\d{2})$/.exec(String(value || '').trim())
  if (!m) return null
  const h = Number(m[1])
  const min = Number(m[2])
  if (h > 23 || min > 59) return null
  return h * 60 + min
}

/**
 * 把分钟数格式化为 "HH:mm"，超出当天范围时截断到 00:00 ~ 23:59。
 */
export function minutesToTime(minutes) {
  const n = Math.min(Math.max(Math.round(Number(minutes) || 0), 0), 23 * 60 + 59)
  const h = String(Math.floor(n / 60)).padStart(2, '0')
  const m = String(n % 60).padStart(2, '0')
  return `${h}:${m}`
}

export function isValidTime(value) {
  return timeToMinutes(value) !== null
}

/**
 * 把 "8:5"、带秒的字符串等规范化为 "HH:mm"；无法识别时返回空字符串。
 */
export function normalizeTimeValue(value) {
  const m = /^(\d{1,2}):(\d{2})(?::\d{2})?$/.exec(String(value || '').trim())
  if (!m) return ''
  const h = Number(m[1])
  const min = Number(m[2])
  if (h > 23 || min > 59) return ''
  return `${String(h).padStart(2, '0')}:${String(min).padStart(2, '0')}`
}
const DAY_MS = 24 * 60 * 60 * 1000

export function toDate(value) {
  if (value instanceof Date) return value
  const parts = String(value || '')
    .split('-')
    .map(Number)
  if (parts.length < 3 || parts.some((n) => Number.isNaN(n))) return null
  return new Date(parts[0], parts[1] - 1, parts[2])
}

export function startOfDay(date) {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate())
}

export function addDays(date, days) {
  const d = startOfDay(date)
  d.setDate(d.getDate() + days)
  return d
}

export function mondayOf(date) {
  const d = startOfDay(date)
  const offset = (d.getDay() + 6) % 7
  return addDays(d, -offset)
}

export function toISODate(date) {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

export function formatMonthDay(date) {
  return `${date.getMonth() + 1}月${date.getDate()}日`
}

export function isSameDay(a, b) {
  return (
    a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate()
  )
}

/**
 * 默认学期开始日期：秋季学期取 9 月 1 日所在周的周一，春季学期取 2 月 23 日所在周的周一。
 */
export function defaultTermStart(now = new Date()) {
  const y = now.getFullYear()
  const m = now.getMonth() + 1
  let anchor
  if (m >= 8) anchor = new Date(y, 8, 1)
  else if (m === 1) anchor = new Date(y - 1, 8, 1)
  else anchor = new Date(y, 1, 23)
  return toISODate(mondayOf(anchor))
}

/**
 * 根据学期开始日期计算当前是第几周（限制在 1..totalWeeks）。
 */
export function currentWeek(termStart, totalWeeks = 20, now = new Date()) {
  const start = toDate(termStart)
  if (!start) return 1
  const diffDays = Math.floor((startOfDay(now) - mondayOf(start)) / DAY_MS)
  const week = Math.floor(diffDays / 7) + 1
  const max = Math.max(1, Number(totalWeeks) || 20)
  return Math.min(Math.max(week, 1), max)
}

/**
 * 返回某一周周一到周日的 7 个日期。
 */
export function weekDates(termStart, week) {
  const start = toDate(termStart) || new Date()
  const monday = addDays(mondayOf(start), (Math.max(1, Number(week) || 1) - 1) * 7)
  return Array.from({ length: 7 }, (_, i) => addDays(monday, i))
}

/**
 * weeks 为 null / 空数组表示全学期每周都有课。
 */
export function isCourseActive(course, week) {
  if (!course || !Array.isArray(course.weeks) || !course.weeks.length) return true
  return course.weeks.includes(week)
}

export function dayText(day) {
  return WEEKDAY_NAMES[Number(day) - 1] || ''
}

export function sectionText(course) {
  const start = Number(course.start)
  const end = Number(course.end ?? course.start)
  return start === end ? `第${start}节` : `第${start}-${end}节`
}

/**
 * 把周次数组格式化成可读文本：1-16周、1-16周（单周）、1-8、10-16周。
 */
export function formatWeeks(weeks) {
  if (!Array.isArray(weeks) || !weeks.length) return '全学期'
  const sorted = [...new Set(weeks.map(Number).filter((n) => n >= 1))].sort((a, b) => a - b)
  if (!sorted.length) return '全学期'

  const isOdd = sorted.every((w) => w % 2 === 1)
  const isEven = sorted.every((w) => w % 2 === 0)
  const stepTwo = sorted.length > 1 && sorted.every((w, i) => i === 0 || w - sorted[i - 1] === 2)
  if ((isOdd || isEven) && stepTwo) {
    return `${sorted[0]}-${sorted[sorted.length - 1]}周（${isOdd ? '单' : '双'}周）`
  }

  const parts = []
  let start = sorted[0]
  let prev = sorted[0]
  for (let i = 1; i < sorted.length; i++) {
    const w = sorted[i]
    if (w === prev + 1) {
      prev = w
      continue
    }
    parts.push(start === prev ? `${start}` : `${start}-${prev}`)
    start = prev = w
  }
  parts.push(start === prev ? `${start}` : `${start}-${prev}`)
  return `${parts.join('、')}周`
}

export function todayCourses(courses, week, day) {
  return courses
    .filter((c) => Number(c.day) === day && isCourseActive(c, week))
    .sort((a, b) => a.start - b.start)
}