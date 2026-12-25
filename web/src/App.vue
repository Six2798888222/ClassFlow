<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import TimetableGrid from './components/TimetableGrid.vue'
import CourseSheet from './components/CourseSheet.vue'
import SettingsSheet from './components/SettingsSheet.vue'
import TimeSettings from './components/TimeSettings.vue'
import TimeTableList from './components/TimeTableList.vue'
import CourseEditor from './components/CourseEditor.vue'
import {
  currentWeek,
  defaultTermStart,
  formatMonthDay,
  isCourseActive,
  sectionText,
  WEEKDAY_NAMES,
  weekDates
} from './lib/schedule'
import { courseColor, paletteColor } from './lib/colors'
import { openAcademicBrowser, syncWidgetState } from './lib/bridge'
import {
  defaultSettings,
  defaultTimeTable,
  loadState,
  normalizeSettings,
  saveState
} from './lib/storage'
import { createSampleCourses } from './lib/sample'

const state = reactive(loadState())
const activeTimetable = computed(
  () => state.timetables.find((t) => t.id === state.activeId) || state.timetables[0]
)
// 当前课表正在使用的时间表（作息时间模板）
const activeTimeTable = computed(() => {
  const list = state.timeTables || []
  const id = activeTimetable.value?.settings?.timeTableId
  return list.find((t) => t.id === id) || list[0] || null
})
// 课表设置 + 当前时间表上下课时间，供页面与组件统一读取
const settings = computed(() => {
  const base = activeTimetable.value.settings
  const tpl = activeTimeTable.value
  if (!tpl) return base
  return {
    ...base,
    fixedDuration: tpl.fixedDuration,
    periodDuration: tpl.periodDuration,
    breakDuration: tpl.breakDuration,
    sectionTimes: tpl.sectionTimes
  }
})
const courses = computed(() => activeTimetable.value.courses)
const now = ref(new Date())
const viewWeek = ref(1)
const selectedCourse = ref(null)
const showSettings = ref(false)
const showTimeSettings = ref(false)
const showTimeTables = ref(false)
const editingTimeId = ref('')
const newTimeDraft = ref(null)
const showEditor = ref(false)
const showBrowserTip = ref(false)
const toastMsg = ref('')

let toastTimer = null
let clockTimer = null

const totalWeeks = computed(() => {
  const n = Number(settings.value.totalWeeks)
  return Math.min(30, Math.max(1, Number.isFinite(n) ? n : 20))
})
const termStart = computed(() => settings.value.termStart || defaultTermStart(now.value))
const thisWeek = computed(() => currentWeek(termStart.value, totalWeeks.value, now.value))
const dates = computed(() => weekDates(termStart.value, viewWeek.value))
const todayIndex = computed(() => (now.value.getDay() + 6) % 7)
const todayLabel = computed(() => `${formatMonthDay(now.value)} ${WEEKDAY_NAMES[todayIndex.value]}`)
const hasCourses = computed(() => courses.value.length > 0)
const decoratedCourses = computed(() =>
  courses.value.map((c) => ({ ...c, color: paletteColor(c.color) || courseColor(c.name) }))
)
const todayList = computed(() => {
  const day = todayIndex.value + 1
  return decoratedCourses.value
    .filter((c) => c.day === day && isCourseActive(c, thisWeek.value))
    .sort((a, b) => a.start - b.start)
})
const termLabel = computed(() => {
  if (settings.value.termName) return settings.value.termName
  return hasCourses.value ? `共 ${totalWeeks.value} 周` : '登录教务系统，一键导入课表'
})

function showToast(message) {
  toastMsg.value = message
  clearTimeout(toastTimer)
  toastTimer = setTimeout(() => {
    toastMsg.value = ''
  }, 2400)
}

// 把当前课表同步给原生桌面小组件（今日课程 / 本周课程）
function syncWidgets() {
  if (!activeTimetable.value) return
  syncWidgetState({
    active: {
      name: activeTimetable.value.name,
      courses: activeTimetable.value.courses,
      settings: {
        termStart: settings.value.termStart,
        totalWeeks: totalWeeks.value,
        periodDuration: settings.value.periodDuration,
        breakDuration: settings.value.breakDuration,
        sectionTimes: settings.value.sectionTimes
      }
    }
  })
}

function openImport() {
  if (openAcademicBrowser()) return
  showBrowserTip.value = true
}

function loadSample() {
  const tt = activeTimetable.value
  tt.courses = createSampleCourses()
  if (!tt.settings.termStart) tt.settings.termStart = defaultTermStart(now.value)
  tt.settings.termName = ''
  saveState(state)
  viewWeek.value = thisWeek.value
  showBrowserTip.value = false
  showToast('已加载示例课表')
}

// 手动添加课程：把编辑器里填写的课程追加到当前课表
function addManualCourses(list) {
  if (!Array.isArray(list) || !list.length) return
  const tt = activeTimetable.value
  tt.courses.push(...list)
  if (!tt.settings.termStart) tt.settings.termStart = defaultTermStart(now.value)
  saveState(state)
  showEditor.value = false
  showToast(`已添加 ${list.length} 门课程`)
}

// 删除课程：支持删除单周一次、当天同老师同地点的全部安排、整门课程全部时间段
function handleDeleteCourse({ mode, week } = {}) {
  const target = selectedCourse.value
  if (!target) return
  const tt = activeTimetable.value
  const norm = (v) => String(v ?? '').trim()
  const sameName = (c) => norm(c.name) === norm(target.name)
  const sameTeacher = (c) => norm(c.teacher) === norm(target.teacher)
  const sameRoom = (c) => norm(c.room) === norm(target.room)
  const sameSlot = (c) =>
    sameName(c) &&
    Number(c.day) === Number(target.day) &&
    Number(c.start) === Number(target.start) &&
    Number(c.end) === Number(target.end) &&
    sameTeacher(c) &&
    sameRoom(c)

  if (mode === 'occurrence') {
    const w = Number(week) || Number(viewWeek.value) || 1
    const next = []
    for (const c of tt.courses) {
      if (!sameSlot(c)) {
        next.push(c)
        continue
      }
      let weeks
      if (Array.isArray(c.weeks) && c.weeks.length) {
        weeks = c.weeks.filter((x) => Number(x) !== w)
      } else {
        weeks = []
        for (let i = 1; i <= totalWeeks.value; i += 1) {
          if (i !== w) weeks.push(i)
        }
      }
      if (weeks.length) next.push({ ...c, weeks })
    }
    tt.courses = next
  } else if (mode === 'sameSlot') {
    tt.courses = tt.courses.filter((c) => !sameSlot(c))
  } else if (mode === 'allCourse') {
    tt.courses = tt.courses.filter((c) => !sameName(c))
  } else {
    return
  }

  saveState(state)
  selectedCourse.value = null
  if (mode === 'occurrence') showToast('已删除该节课')
  else if (mode === 'sameSlot') showToast('已删除该天的同老师同地点课程')
  else showToast('已删除这门课程的全部时间段')
}

function prevWeek() {
  if (viewWeek.value > 1) viewWeek.value -= 1
}

function nextWeek() {
  if (viewWeek.value < totalWeeks.value) viewWeek.value += 1
}

function goThisWeek() {
  viewWeek.value = thisWeek.value
}

// 周课表左右滑动切换周次
function onSwipe(direction) {
  if (direction === 'next') nextWeek()
  else if (direction === 'prev') prevWeek()
}

function updateSettings(patch) {
  const s = activeTimetable.value.settings
  Object.assign(s, patch)
  if ('totalWeeks' in patch) {
    const n = Number(patch.totalWeeks)
    s.totalWeeks = Math.min(30, Math.max(1, Number.isFinite(n) ? n : 20))
    if (viewWeek.value > s.totalWeeks) viewWeek.value = s.totalWeeks
  }
  if ('termStart' in patch) {
    if (!patch.termStart) s.termStart = defaultTermStart(now.value)
    viewWeek.value = thisWeek.value
  }
  saveState(state)
}

// 打开「设置时间表」列表页（可保存多个时间表并选择使用哪一个）
function openTimeTableList() {
  showTimeTables.value = true
}

const editingTimeTemplate = computed(() => {
  if (editingTimeId.value === 'new') return newTimeDraft.value
  return (state.timeTables || []).find((t) => t.id === editingTimeId.value) || null
})

function makeTimeTableName() {
  const names = new Set((state.timeTables || []).map((t) => t.name))
  if (!names.has('新时间表')) return '新时间表'
  let i = 2
  while (names.has(`新时间表 ${i}`)) i += 1
  return `新时间表 ${i}`
}

function startNewTimeTable() {
  const cur = activeTimeTable.value
  const draft = defaultTimeTable(makeTimeTableName(), {
    fixedDuration: cur ? cur.fixedDuration !== false : true,
    periodDuration: cur ? cur.periodDuration : 45,
    breakDuration: cur ? cur.breakDuration : 5,
    sectionTimes: cur && Array.isArray(cur.sectionTimes)
      ? cur.sectionTimes.map((s) => ({ ...s }))
      : undefined
  })
  newTimeDraft.value = draft
  editingTimeId.value = 'new'
  showTimeSettings.value = true
}

function editTimeTable(id) {
  if (!(state.timeTables || []).some((t) => t.id === id)) return
  editingTimeId.value = id
  showTimeSettings.value = true
}

function saveTimeSettings(patch) {
  const { name, ...rest } = patch
  const nextName = String(name || '').trim().slice(0, 12)
  if (editingTimeId.value === 'new') {
    const tpl = defaultTimeTable(nextName || makeTimeTableName(), rest)
    state.timeTables.push(tpl)
    // 新建后直接应用到当前课表，立即生效
    activeTimetable.value.settings.timeTableId = tpl.id
    saveState(state)
    showTimeSettings.value = false
    editingTimeId.value = ''
    newTimeDraft.value = null
    showToast(`已新建时间表「${tpl.name}」`)
    return
  }
  const tpl = (state.timeTables || []).find((t) => t.id === editingTimeId.value)
  if (tpl) {
    if (nextName) tpl.name = nextName
    Object.assign(tpl, rest)
    saveState(state)
    showToast('时间表已保存')
  }
  showTimeSettings.value = false
  editingTimeId.value = ''
}

function selectTimeTable(id) {
  const tpl = (state.timeTables || []).find((t) => t.id === id)
  if (!tpl) return
  if (activeTimetable.value.settings.timeTableId === id) return
  activeTimetable.value.settings.timeTableId = id
  saveState(state)
  showToast(`已切换到「${tpl.name}」`)
}

function makeTimetableName() {
  const names = new Set(state.timetables.map((t) => t.name))
  if (!names.has('新课程表')) return '新课程表'
  let i = 2
  while (names.has(`新课程表 ${i}`)) i += 1
  return `新课程表 ${i}`
}

function createTimetable() {
  const cur = activeTimetable.value
  const base = defaultSettings()
  const tt = {
    id: `tt-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 7)}`,
    name: makeTimetableName(),
    courses: [],
    settings: normalizeSettings({
      ...base,
      termStart: defaultTermStart(now.value),
      totalWeeks: cur.settings.totalWeeks,
      showInactive: cur.settings.showInactive,
      timeTableId: activeTimeTable.value ? activeTimeTable.value.id : ''
    })
  }
  state.timetables.push(tt)
  state.activeId = tt.id
  selectedCourse.value = null
  viewWeek.value = thisWeek.value
  saveState(state)
  showToast(`已新建「${tt.name}」`)
}

function switchTimetable(id) {
  const target = state.timetables.find((t) => t.id === id)
  if (!target || id === state.activeId) return
  state.activeId = id
  selectedCourse.value = null
  viewWeek.value = thisWeek.value
  saveState(state)
  showToast(`已切换到「${target.name}」`)
}

function renameTimetable(name) {
  const next = String(name || '').trim().slice(0, 12)
  if (!next || next === activeTimetable.value.name) return
  activeTimetable.value.name = next
  saveState(state)
  showToast('课程表已重命名')
}

function deleteTimetable(id) {
  if (state.timetables.length <= 1) return
  const index = state.timetables.findIndex((t) => t.id === id)
  if (index === -1) return
  const [removed] = state.timetables.splice(index, 1)
  if (state.activeId === removed.id) {
    state.activeId = state.timetables[0].id
    selectedCourse.value = null
    viewWeek.value = thisWeek.value
  }
  saveState(state)
  showToast(`已删除「${removed.name}」`)
}

function clearCourses() {
  const tt = activeTimetable.value
  tt.courses = []
  tt.settings.termName = ''
  saveState(state)
  showSettings.value = false
  showToast('当前课表已清空')
}

function normalizeImportedCourse(raw, index) {
  if (!raw || typeof raw !== 'object') return null
  const name = String(raw.name || '').trim()
  const day = Number(raw.day)
  const start = Number(raw.start)
  const end = Number(raw.end ?? raw.start)
  if (!name || !(day >= 1 && day <= 7) || !(start >= 1) || !(end >= start)) return null
  let weeks = null
  if (Array.isArray(raw.weeks) && raw.weeks.length) {
    weeks = [...new Set(raw.weeks.map(Number).filter((w) => w >= 1 && w <= 30))].sort(
      (a, b) => a - b
    )
    if (!weeks.length) weeks = null
  }
  return {
    id: raw.id || `imported-${Date.now()}-${index}`,
    name,
    teacher: String(raw.teacher || '').trim(),
    room: String(raw.room || '').trim(),
    day,
    start,
    end,
    weeks
  }
}

/**
 * 由 Android 原生侧在用户确认导入后调用，payload 为解析脚本返回的结果对象。
 */
function handleImportedPayload(payload) {
  let data = payload
  if (typeof data === 'string') {
    try {
      data = JSON.parse(data)
    } catch (e) {
      data = null
    }
  }
  if (!data) {
    showToast('导入数据格式有误')
    return
  }
  if (data.ok === false) {
    showToast(data.message || '解析失败，请重试')
    return
  }
  const list = Array.isArray(data.courses) ? data.courses : []
  const normalized = list.map(normalizeImportedCourse).filter(Boolean)
  if (!normalized.length) {
    showToast('未解析到有效课程')
    return
  }
  activeTimetable.value.courses = normalized
  if (data.term && data.term.name) activeTimetable.value.settings.termName = data.term.name
  if (!activeTimetable.value.settings.termStart) {
    activeTimetable.value.settings.termStart = defaultTermStart(now.value)
  }
  viewWeek.value = thisWeek.value
  saveState(state)
  showToast(`已导入 ${normalized.length} 门课程`)
}

watch(thisWeek, (val, old) => {
  if (viewWeek.value === old) viewWeek.value = val
})

watch(state, () => syncWidgets(), { deep: true })

onMounted(() => {
  if (!activeTimetable.value.settings.termStart) {
    activeTimetable.value.settings.termStart = defaultTermStart(now.value)
  }
  viewWeek.value = thisWeek.value
  window.__receiveImportedCourses = handleImportedPayload
  syncWidgets()
  clockTimer = setInterval(() => {
    now.value = new Date()
  }, 60000)
})

onBeforeUnmount(() => {
  if (window.__receiveImportedCourses === handleImportedPayload) {
    delete window.__receiveImportedCourses
  }
  clearInterval(clockTimer)
  clearTimeout(toastTimer)
})
</script>

<template>
  <div class="app">
    <header class="topbar">
      <div class="topbar-row">
        <div class="title-wrap">
          <h1>课程表</h1>
          <p class="term">{{ termLabel }}</p>
        </div>
        <div class="top-actions">
          <button class="add-btn" aria-label="添加课程" @click="showEditor = true">
            <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
              <path d="M12 5v14M5 12h14" />
            </svg>
          </button>
          <button class="ghost-btn" @click="showSettings = true">设置</button>
          <button class="primary-btn" @click="openImport">导入课表</button>
        </div>
      </div>

      <div class="week-bar">
        <button class="week-arrow" :disabled="viewWeek <= 1" aria-label="上一周" @click="prevWeek">
          ‹
        </button>
        <button class="week-center" @click="goThisWeek">
          <strong>第 {{ viewWeek }} 周</strong>
          <span v-if="viewWeek !== thisWeek" class="back-tag">回到本周 · 第{{ thisWeek }}周</span>
          <span v-else class="this-tag">本周</span>
        </button>
        <button
          class="week-arrow"
          :disabled="viewWeek >= totalWeeks"
          aria-label="下一周"
          @click="nextWeek"
        >
          ›
        </button>
      </div>
    </header>

    <main class="content">
      <template v-if="hasCourses">
        <section class="today-card">
          <div class="today-head">
            <div class="today-title"><span class="pulse"></span>今天 · {{ todayLabel }}</div>
            <div class="today-count">{{ todayList.length ? `${todayList.length} 门课` : '无课' }}</div>
          </div>
          <div v-if="todayList.length" class="today-list">
            <button
              v-for="c in todayList"
              :key="c.id"
              class="today-item"
              @click="selectedCourse = c"
            >
              <span class="today-bar" :style="{ background: c.color.main }"></span>
              <span class="today-info">
                <span class="today-name">{{ c.name }}</span>
                <span class="today-meta">{{ sectionText(c) }} · {{ c.room || '地点待定' }}</span>
              </span>
            </button>
          </div>
          <p v-else class="today-empty">今天没有课程安排，好好休息一下。</p>
        </section>

        <TimetableGrid
          :dates="dates"
          :courses="decoratedCourses"
          :week="viewWeek"
          :total-weeks="totalWeeks"
          :show-inactive="settings.showInactive"
          :section-times="settings.sectionTimes"
          @select="selectedCourse = $event"
          @swipe="onSwipe"
        />
      </template>

      <section v-else class="empty-state">
        <div class="empty-illustration">
          <svg viewBox="0 0 120 120" fill="none" xmlns="http://www.w3.org/2000/svg">
            <rect x="16" y="26" width="88" height="72" rx="14" fill="#FFFFFF" />
            <rect x="16" y="26" width="88" height="72" rx="14" stroke="#DCE4FA" stroke-width="2" />
            <path d="M16 46H104" stroke="#DCE4FA" stroke-width="2" />
            <rect x="30" y="16" width="6" height="18" rx="3" fill="#4F6EF7" />
            <rect x="84" y="16" width="6" height="18" rx="3" fill="#4F6EF7" />
            <rect x="30" y="58" width="20" height="10" rx="4" fill="#EEF2FF" />
            <rect x="56" y="58" width="20" height="10" rx="4" fill="#E4ECFF" />
            <rect x="82" y="58" width="10" height="10" rx="4" fill="#EEF2FF" />
            <rect x="30" y="74" width="10" height="10" rx="4" fill="#E4ECFF" />
            <rect x="46" y="74" width="20" height="10" rx="4" fill="#FFE9E3" />
            <rect x="72" y="74" width="20" height="10" rx="4" fill="#EEF2FF" />
          </svg>
        </div>
        <h2>还没有课表</h2>
        <p class="empty-desc">
          点击「导入课表」，在内置浏览器中登录正方教务系统并打开课表页面，点击「解析课表」即可自动导入到首页。
        </p>
        <button class="primary-btn big" @click="openImport">导入课表</button>
        <button class="text-btn" @click="loadSample">先用示例课表看看效果</button>

        <ol class="steps">
          <li><i>1</i><span>输入教务系统网址并登录</span></li>
          <li><i>2</i><span>进入「信息查询 → 我的课表」</span></li>
          <li><i>3</i><span>点击「解析课表」确认导入</span></li>
        </ol>
      </section>
    </main>

    <CourseSheet
      v-if="selectedCourse"
      :course="selectedCourse"
      :week="viewWeek"
      @close="selectedCourse = null"
      @delete="handleDeleteCourse"
    />

    <SettingsSheet
      v-if="showSettings"
      :settings="settings"
      :term-start="termStart"
      :total-weeks="totalWeeks"
      :this-week="thisWeek"
      :time-name="activeTimeTable ? activeTimeTable.name : ''"
      :timetables="state.timetables"
      :active-id="state.activeId"
      @update="updateSettings"
      @clear="clearCourses"
      @edit-time="openTimeTableList"
      @switch-timetable="switchTimetable"
      @create-timetable="createTimetable"
      @rename-timetable="renameTimetable"
      @delete-timetable="deleteTimetable"
      @close="showSettings = false"
    />

    <TimeTableList
      v-if="showTimeTables"
      :templates="state.timeTables"
      :active-id="activeTimeTable ? activeTimeTable.id : ''"
      :timetables="state.timetables"
      @select="selectTimeTable"
      @new="startNewTimeTable"
      @edit="editTimeTable"
      @close="showTimeTables = false"
    />

    <TimeSettings
      v-if="showTimeSettings && editingTimeTemplate"
      :key="editingTimeId"
      :settings="editingTimeTemplate"
      :name="editingTimeTemplate.name"
      :is-new="editingTimeId === 'new'"
      @save="saveTimeSettings"
      @close="showTimeSettings = false"
    />

    <CourseEditor
      v-if="showEditor"
      :section-times="settings.sectionTimes"
      :total-weeks="totalWeeks"
      :default-day="todayIndex + 1"
      @save="addManualCourses"
      @close="showEditor = false"
    />

    <div v-if="showBrowserTip" class="mask" @click.self="showBrowserTip = false">
      <div class="tip-dialog">
        <h3>请在 Android 应用内导入</h3>
        <p>
          内置浏览器与正方教务解析依赖 Android 原生能力，当前网页预览模式下不可用。请安装应用后点击「导入课表」完成登录与解析，或先加载示例课表预览效果。
        </p>
        <div class="tip-actions">
          <button class="ghost-btn" @click="showBrowserTip = false">知道了</button>
          <button class="primary-btn" @click="loadSample">加载示例课表</button>
        </div>
      </div>
    </div>

    <transition name="toast">
      <div v-if="toastMsg" class="toast">{{ toastMsg }}</div>
    </transition>
  </div>
</template>

<style scoped>
.app {
  min-height: 100vh;
  padding-bottom: calc(20px + env(safe-area-inset-bottom, 0px));
}

.topbar {
  position: sticky;
  top: 0;
  z-index: 20;
  padding: 16px 14px 10px;
  background: linear-gradient(180deg, #edf1ff 0%, #f4f6fb 72%);
}

.topbar-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.title-wrap {
  min-width: 0;
}

.title-wrap h1 {
  margin: 0;
  font-size: 24px;
  font-weight: 700;
  letter-spacing: 0.5px;
  color: #1b2130;
}

.term {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--text-2);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 200px;
}

.top-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: none;
}

.add-btn {
  width: 36px;
  height: 36px;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: #fff;
  border: 1px solid #e3e8f3;
  color: var(--text-2);
  transition: transform 0.12s ease, background 0.12s ease;
}

.add-btn:active {
  background: #f2f4fa;
}

.add-btn:active {
  transform: scale(0.94);
}

.week-bar {
  display: flex;
  align-items: center;
  margin-top: 12px;
  padding: 4px;
  background: #fff;
  border-radius: 14px;
  box-shadow: var(--shadow);
}

.week-arrow {
  width: 38px;
  height: 36px;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 10px;
  color: var(--primary);
  font-size: 22px;
  line-height: 1;
}

.week-arrow:disabled {
  color: #c8cfdd;
}

.week-arrow:active:not(:disabled) {
  background: #f1f4ff;
}

.week-center {
  flex: 1;
  height: 36px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  border-radius: 10px;
}

.week-center strong {
  font-size: 15px;
  font-weight: 600;
  color: var(--text);
}

.this-tag {
  padding: 1px 6px;
  border-radius: 999px;
  background: #eef2ff;
  color: var(--primary);
  font-size: 10px;
  font-weight: 600;
}

.back-tag {
  padding: 1px 7px;
  border-radius: 999px;
  background: var(--primary);
  color: #fff;
  font-size: 10px;
  font-weight: 500;
}

.content {
  padding-top: 2px;
}

.today-card {
  margin: 2px 14px 12px;
  padding: 12px 14px;
  background: #fff;
  border-radius: var(--radius);
  box-shadow: var(--shadow);
}

.today-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.today-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
}

.pulse {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #2bb673;
  box-shadow: 0 0 0 3px rgba(43, 182, 115, 0.18);
}

.today-count {
  padding: 2px 8px;
  border-radius: 999px;
  background: #f4f6fb;
  color: var(--text-2);
  font-size: 11px;
}

.today-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.today-item {
  display: flex;
  align-items: stretch;
  gap: 7px;
  min-width: 0;
  padding: 7px 10px 7px 7px;
  background: #f8f9fd;
  border-radius: 10px;
  text-align: left;
  box-sizing: border-box;
}

.today-bar {
  width: 3px;
  flex: none;
  border-radius: 3px;
}

.today-info {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
}

.today-name {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  font-weight: 600;
  color: var(--text);
}

.today-meta {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 10px;
  color: var(--text-2);
}

.today-empty {
  margin: 0;
  font-size: 12px;
  color: var(--text-2);
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 26px 26px 10px;
  text-align: center;
}

.empty-illustration {
  width: 116px;
  height: 116px;
  filter: drop-shadow(0 10px 18px rgba(79, 110, 247, 0.14));
}

.empty-illustration svg {
  width: 100%;
  height: 100%;
}

.empty-state h2 {
  margin: 14px 0 6px;
  font-size: 18px;
  font-weight: 700;
}

.empty-desc {
  margin: 0 0 18px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-2);
}

.steps {
  width: 100%;
  margin: 26px 0 0;
  padding: 14px 16px;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 11px;
  background: #fff;
  border-radius: var(--radius);
  box-shadow: var(--shadow);
  text-align: left;
}

.steps li {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 12.5px;
  color: #5a6377;
}

.steps i {
  width: 20px;
  height: 20px;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: #eef2ff;
  color: var(--primary);
  font-style: normal;
  font-size: 11px;
  font-weight: 600;
}

.tip-dialog {
  width: 100%;
  max-width: 330px;
  padding: 20px;
  background: #fff;
  border-radius: 18px;
}

.tip-dialog h3 {
  margin: 0 0 8px;
  font-size: 16px;
  font-weight: 700;
}

.tip-dialog p {
  margin: 0 0 16px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-2);
}

.tip-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.toast {
  position: fixed;
  left: 50%;
  bottom: calc(34px + env(safe-area-inset-bottom, 0px));
  z-index: 100;
  transform: translate(-50%, 0);
  padding: 9px 16px;
  border-radius: 999px;
  background: rgba(23, 29, 44, 0.92);
  color: #fff;
  font-size: 13px;
  white-space: nowrap;
  box-shadow: 0 6px 18px rgba(15, 23, 42, 0.22);
}

.toast-enter-active,
.toast-leave-active {
  transition: opacity 0.2s ease, transform 0.2s ease;
}

.toast-enter-from,
.toast-leave-to {
  opacity: 0;
  transform: translate(-50%, 8px);
}
</style>