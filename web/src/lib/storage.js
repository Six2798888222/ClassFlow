import { defaultSectionTimes, isValidTime } from './schedule'

const STORAGE_KEY = 'course-timetable-state-v1'

export function defaultSettings() {
  return {
    termStart: '',
    totalWeeks: 20,
    showInactive: false,
    termName: '',
    timeTableId: '',
    fixedDuration: true,
    periodDuration: 45,
    breakDuration: 5,
    sectionTimes: defaultSectionTimes()
  }
}

function clampInt(value, min, max, fallback) {
  const n = Math.round(Number(value))
  if (!Number.isFinite(n)) return fallback
  return Math.min(max, Math.max(min, n))
}

function normalizeSectionTimes(raw) {
  const fallback = defaultSectionTimes()
  if (!Array.isArray(raw) || !raw.length) return fallback
  const list = raw.slice(0, 16).map((item, i) => {
    const def = fallback[i] || { start: '08:00', end: '08:45' }
    const start = item && isValidTime(item.start) ? item.start : def.start
    const end = item && isValidTime(item.end) ? item.end : def.end
    return { start, end }
  })
  // 至少保留 12 节，避免时间轴缺失
  while (list.length < 12) {
    list.push({ ...fallback[list.length] })
  }
  return list
}

export function normalizeSettings(raw) {
  const base = defaultSettings()
  const s = { ...base, ...(raw || {}) }
  return {
    ...s,
    timeTableId: typeof s.timeTableId === 'string' ? s.timeTableId : '',
    fixedDuration: s.fixedDuration !== false,
    periodDuration: clampInt(s.periodDuration, 5, 240, base.periodDuration),
    breakDuration: clampInt(s.breakDuration, 0, 120, base.breakDuration),
    sectionTimes: normalizeSectionTimes(s.sectionTimes)
  }
}

function isValidCourse(c) {
  return (
    c &&
    typeof c === 'object' &&
    typeof c.name === 'string' &&
    c.name.trim() &&
    Number(c.day) >= 1 &&
    Number(c.day) <= 7 &&
    Number(c.start) >= 1 &&
    Number(c.end) >= Number(c.start)
  )
}

function genTimetableId() {
  return `tt-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 7)}`
}

export function genTimeTableId() {
  return `time-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 7)}`
}

function normalizeName(value, fallback, maxLen = 12) {
  const text = typeof value === 'string' ? value.trim().slice(0, maxLen) : ''
  return text || fallback
}

function normalizeTimetable(raw, index = 0) {
  const r = raw && typeof raw === 'object' ? raw : {}
  return {
    id: typeof r.id === 'string' && r.id ? r.id : genTimetableId(),
    name: normalizeName(r.name, `课表 ${index + 1}`),
    courses: Array.isArray(r.courses) ? r.courses.filter(isValidCourse) : [],
    settings: normalizeSettings(r.settings)
  }
}

/** 单个「作息时间表」模板（决定每节课上下课时间） */
export function normalizeTimeTable(raw, index = 0) {
  const r = raw && typeof raw === 'object' ? raw : {}
  const base = defaultSettings()
  return {
    id: typeof r.id === 'string' && r.id ? r.id : genTimeTableId(),
    name: normalizeName(r.name, index === 0 ? '默认' : `时间表 ${index + 1}`),
    fixedDuration: r.fixedDuration !== false,
    periodDuration: clampInt(r.periodDuration, 5, 240, base.periodDuration),
    breakDuration: clampInt(r.breakDuration, 0, 120, base.breakDuration),
    sectionTimes: normalizeSectionTimes(r.sectionTimes)
  }
}

export function defaultTimeTable(name = '默认', overrides = {}) {
  return normalizeTimeTable(
    {
      id: genTimeTableId(),
      name,
      fixedDuration: true,
      periodDuration: 45,
      breakDuration: 5,
      sectionTimes: defaultSectionTimes(),
      ...overrides
    },
    0
  )
}

export function defaultTimetable(name = '默认课表', timeTableId = '') {
  const settings = defaultSettings()
  settings.timeTableId = timeTableId
  return {
    id: genTimetableId(),
    name,
    courses: [],
    settings
  }
}

export function defaultState() {
  const timeTable = defaultTimeTable('默认')
  const first = defaultTimetable('默认课表', timeTable.id)
  return { activeId: first.id, timetables: [first], timeTables: [timeTable] }
}

function timeSignature(t) {
  const s = t.settings || {}
  return JSON.stringify({
    fixedDuration: s.fixedDuration !== false,
    periodDuration: clampInt(s.periodDuration, 5, 240, 45),
    breakDuration: clampInt(s.breakDuration, 0, 120, 5),
    sectionTimes: normalizeSectionTimes(s.sectionTimes)
  })
}

export function loadState() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return defaultState()
    const data = JSON.parse(raw) || {}

    let timetables
    if (Array.isArray(data.timetables) && data.timetables.length) {
      timetables = data.timetables.map((t, i) => normalizeTimetable(t, i))
    } else {
      // 兼容旧版单课表结构：{ courses, settings }
      const legacySettings = data.settings || {}
      const legacyName = normalizeName(legacySettings.timetableName, '默认课表')
      timetables = [
        normalizeTimetable(
          { name: legacyName, courses: data.courses, settings: legacySettings },
          0
        )
      ]
    }

    // 保证课表 id 唯一
    const seen = new Set()
    for (const tt of timetables) {
      while (seen.has(tt.id)) tt.id = genTimetableId()
      seen.add(tt.id)
    }

    // 加载/迁移时间表模板
    let timeTables
    if (Array.isArray(data.timeTables) && data.timeTables.length) {
      timeTables = data.timeTables.map((t, i) => normalizeTimeTable(t, i))
      const timeSeen = new Set()
      for (const t of timeTables) {
        while (timeSeen.has(t.id)) t.id = genTimeTableId()
        timeSeen.add(t.id)
      }
    } else {
      // 旧数据：按每个课表当前的上下课时间生成一个默认时间表
      timeTables = []
      const bySignature = new Map()
      for (const tt of timetables) {
        const sig = timeSignature(tt)
        let tpl = bySignature.get(sig)
        if (!tpl) {
          const s = tt.settings
          tpl = normalizeTimeTable(
            {
              name: timeTables.length === 0 ? '默认' : `时间表 ${timeTables.length + 1}`,
              fixedDuration: s.fixedDuration,
              periodDuration: s.periodDuration,
              breakDuration: s.breakDuration,
              sectionTimes: s.sectionTimes
            },
            timeTables.length
          )
          bySignature.set(sig, tpl)
          timeTables.push(tpl)
        }
        tt.settings.timeTableId = tpl.id
      }
    }

    // 保证每个课表都指向存在的时间表
    const timeIds = new Set(timeTables.map((t) => t.id))
    for (const tt of timetables) {
      if (!tt.settings.timeTableId || !timeIds.has(tt.settings.timeTableId)) {
        tt.settings.timeTableId = timeTables[0].id
      }
    }

    const activeId = timetables.some((t) => t.id === data.activeId)
      ? data.activeId
      : timetables[0].id
    return { activeId, timetables, timeTables }
  } catch (e) {
    return defaultState()
  }
}

export function saveState(state) {
  try {
    localStorage.setItem(
      STORAGE_KEY,
      JSON.stringify({
        activeId: state.activeId,
        timetables: state.timetables,
        timeTables: state.timeTables
      })
    )
  } catch (e) {
    // 存储不可用时忽略，页面仍可正常使用
  }
}