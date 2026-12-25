<script setup>
import { computed, ref } from 'vue'
import { COURSE_PALETTE } from '../lib/colors'
import { WEEKDAY_NAMES } from '../lib/schedule'

const props = defineProps({
  sectionTimes: { type: Array, default: () => [] },
  totalWeeks: { type: Number, default: 20 },
  defaultDay: { type: Number, default: 1 }
})
const emit = defineEmits(['close', 'save'])

const activeTab = ref('course')
const name = ref('')
const nameError = ref('')
const paletteIndex = ref(5)
const credits = ref('')
const expanded = ref('')
const errorMsg = ref('')

let slotSeed = 0
function createSlot(source) {
  const base = source
    ? JSON.parse(JSON.stringify(source))
    : {
        weeksStart: 1,
        weeksEnd: Math.max(1, Number(props.totalWeeks) || 20),
        weekMode: 'all',
        day: Math.min(7, Math.max(1, Number(props.defaultDay) || 1)),
        start: 1,
        end: 2,
        customTime: false,
        customStart: '08:00',
        customEnd: '09:35',
        room: '',
        teacher: '',
        note: ''
      }
  slotSeed += 1
  return { ...base, key: slotSeed }
}

const slots = ref([createSlot()])

const totalWeeks = computed(() => Math.min(30, Math.max(1, Number(props.totalWeeks) || 20)))
const weekOptions = computed(() => Array.from({ length: totalWeeks.value }, (_, i) => i + 1))
const maxSection = computed(() => {
  const n = Array.isArray(props.sectionTimes) ? props.sectionTimes.length : 0
  return Math.min(16, Math.max(12, n || 12))
})
const sectionOptions = computed(() => Array.from({ length: maxSection.value }, (_, i) => i + 1))
const paletteItem = computed(() => COURSE_PALETTE[paletteIndex.value] || COURSE_PALETTE[0])

const weekModes = [
  { key: 'all', label: '全部' },
  { key: 'odd', label: '单周' },
  { key: 'even', label: '双周' }
]

const icons = {
  palette:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3a9 9 0 1 0 0 18c1.1 0 1.8-.8 1.8-1.7 0-.5-.2-.9-.5-1.2-.3-.4-.5-.8-.5-1.3 0-1 .8-1.8 1.8-1.8h2.1A4.3 4.3 0 0 0 21 10.7C21 6.4 17 3 12 3Z"/><circle cx="7.7" cy="11.2" r="1.15" fill="currentColor" stroke="none"/><circle cx="10.4" cy="7.6" r="1.15" fill="currentColor" stroke="none"/><circle cx="15" cy="7.6" r="1.15" fill="currentColor" stroke="none"/></svg>',
  star:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="m12 7.4 1.35 2.74 3.02.44-2.18 2.13.51 3.01L12 14.3l-2.7 1.42.51-3.01-2.18-2.13 3.02-.44L12 7.4Z"/></svg>',
  calendar:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="5.5" width="16" height="14" rx="2.5"/><path d="M8 3.5v4M16 3.5v4M4 10h16"/></svg>',
  clock:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7.2V12l3.3 2"/></svg>',
  edit:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M13.5 5H7a2.5 2.5 0 0 0-2.5 2.5v9A2.5 2.5 0 0 0 7 19h9a2.5 2.5 0 0 0 2.5-2.5V10"/><path d="m10 14 .3-2.2L17 5.1a1.5 1.5 0 0 1 2.1 2.1l-6.7 6.7L10 14Z"/></svg>',
  pin:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 21s7-5.2 7-11a7 7 0 1 0-14 0c0 5.8 7 11 7 11Z"/><circle cx="12" cy="10" r="2.4"/></svg>',
  teacher:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="10" cy="8" r="3.4"/><path d="M4 20c0-3.1 2.7-5.4 6-5.4 1.2 0 2.3.3 3.2.8"/><path d="m15.5 17.5 4.5 2-4.5 2v-4Z"/></svg>',
  note:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="4.5" y="4.5" width="15" height="15" rx="3"/><path d="M8.5 9.5h7M8.5 13h7M8.5 16.2h4.2"/></svg>'
}

function toggle(key) {
  expanded.value = expanded.value === key ? '' : key
  errorMsg.value = ''
}

function weeksText(slot) {
  const a = Math.min(slot.weeksStart, slot.weeksEnd)
  const b = Math.max(slot.weeksStart, slot.weeksEnd)
  const suffix =
    slot.weekMode === 'odd' ? '（单周）' : slot.weekMode === 'even' ? '（双周）' : ''
  return a === b ? `第${a}周${suffix}` : `第${a} - ${b}周${suffix}`
}

function slotText(slot) {
  const s = Math.min(slot.start, slot.end)
  const e = Math.max(slot.start, slot.end)
  return `${WEEKDAY_NAMES[slot.day - 1]} 第${s}-${e}节`
}

function setWeeksStart(slot, value) {
  const n = Number(value)
  slot.weeksStart = n
  if (slot.weeksEnd < n) slot.weeksEnd = n
}

function setWeeksEnd(slot, value) {
  const n = Number(value)
  slot.weeksEnd = n
  if (slot.weeksStart > n) slot.weeksStart = n
}

function setStart(slot, value) {
  const n = Number(value)
  slot.start = n
  if (slot.end < n) slot.end = n
}

function setEnd(slot, value) {
  const n = Number(value)
  slot.end = n
  if (slot.start > n) slot.start = n
}

function copySlot(index) {
  const copy = createSlot(slots.value[index])
  slots.value.splice(index + 1, 0, copy)
  expanded.value = ''
  errorMsg.value = ''
}

function removeSlot(index) {
  if (slots.value.length <= 1) {
    errorMsg.value = '至少保留一个时段，可修改当前时段内容'
    return
  }
  slots.value.splice(index, 1)
  expanded.value = ''
  errorMsg.value = ''
}

function buildWeeks(slot) {
  const a = Math.min(slot.weeksStart, slot.weeksEnd)
  const b = Math.max(slot.weeksStart, slot.weeksEnd)
  const list = []
  for (let w = a; w <= b; w += 1) {
    if (slot.weekMode === 'odd' && w % 2 === 0) continue
    if (slot.weekMode === 'even' && w % 2 === 1) continue
    list.push(w)
  }
  return list
}

function handleSave() {
  nameError.value = ''
  errorMsg.value = ''
  if (!name.value.trim()) {
    nameError.value = '请输入课程名称'
    expanded.value = ''
    return
  }
  const built = []
  for (let i = 0; i < slots.value.length; i += 1) {
    const slot = slots.value[i]
    const weeks = buildWeeks(slot)
    if (!weeks.length) {
      errorMsg.value = `时段${i + 1}的周数范围与单双周不匹配，请调整`
      expanded.value = `weeks-${i}`
      return
    }
    const start = Math.min(Number(slot.start) || 1, Number(slot.end) || 1)
    const end = Math.max(Number(slot.start) || 1, Number(slot.end) || 1)
    const course = {
      id: `manual-${Date.now().toString(36)}-${i}-${Math.random().toString(36).slice(2, 6)}`,
      name: name.value.trim(),
      color: paletteItem.value.main,
      credits: String(credits.value || '').trim(),
      teacher: String(slot.teacher || '').trim(),
      room: String(slot.room || '').trim(),
      note: String(slot.note || '').trim(),
      day: Number(slot.day),
      start,
      end,
      weeks
    }
    if (slot.customTime && slot.customStart && slot.customEnd) {
      course.customStart = slot.customStart
      course.customEnd = slot.customEnd
    }
    built.push(course)
  }
  emit('save', built)
}
</script>

<template>
  <div class="editor">
    <header class="editor-top">
      <button class="close-btn" aria-label="关闭" @click="$emit('close')">
        <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
          <path d="M6 6l12 12M18 6 6 18" />
        </svg>
      </button>
      <div class="segmented">
        <button :class="{ active: activeTab === 'course' }" @click="activeTab = 'course'">课程</button>
        <button :class="{ active: activeTab === 'plan' }" @click="activeTab = 'plan'">日程</button>
      </div>
      <button class="save-btn" @click="handleSave">保存</button>
    </header>

    <div class="editor-body">
      <template v-if="activeTab === 'course'">
        <section class="card info-card">
          <div class="name-row">
            <input
              v-model="name"
              class="name-input"
              placeholder="输入课程名称"
              maxlength="30"
              @input="nameError = ''"
            />
            <p v-if="nameError" class="field-error">{{ nameError }}</p>
          </div>

          <div class="row" :class="{ open: expanded === 'color' }" @click="toggle('color')">
            <span class="row-left">
              <span class="icon" v-html="icons.palette"></span>
              <span class="row-label">颜色</span>
            </span>
            <span class="row-right">
              <span class="color-wheel"><i :style="{ background: paletteItem.main }"></i></span>
            </span>
          </div>
          <div v-if="expanded === 'color'" class="expand-panel" @click.stop>
            <div class="palette-grid">
              <button
                v-for="(p, i) in COURSE_PALETTE"
                :key="p.main"
                class="swatch"
                :class="{ selected: i === paletteIndex }"
                :style="{ background: p.main }"
                :aria-label="`选择颜色 ${p.main}`"
                @click="paletteIndex = i"
              ></button>
            </div>
          </div>

          <div class="row" :class="{ open: expanded === 'credits' }" @click="toggle('credits')">
            <span class="row-left">
              <span class="icon" v-html="icons.star"></span>
              <span class="row-label">学分</span>
            </span>
            <span class="row-right">
              <span class="value" :class="{ filled: !!credits }">{{ credits || '选填' }}</span>
              <span class="chev"></span>
            </span>
          </div>
          <div v-if="expanded === 'credits'" class="expand-panel" @click.stop>
            <input
              v-model="credits"
              class="field-input"
              type="number"
              inputmode="decimal"
              step="0.5"
              min="0"
              placeholder="填写学分（选填）"
            />
          </div>
        </section>

        <template v-for="(slot, idx) in slots" :key="slot.key">
          <div class="slot-head">
            <span class="slot-title">时段{{ idx + 1 }}</span>
            <div class="slot-actions">
              <button class="copy-btn" @click="copySlot(idx)">复制</button>
              <button class="delete-btn" @click="removeSlot(idx)">删除</button>
            </div>
          </div>

          <section class="card slot-card">
            <!-- 周数 -->
            <div class="row" :class="{ open: expanded === `weeks-${idx}` }" @click="toggle(`weeks-${idx}`)">
              <span class="row-left">
                <span class="icon" v-html="icons.calendar"></span>
                <span class="row-label">周数</span>
              </span>
              <span class="row-right">
                <span class="value dark">{{ weeksText(slot) }}</span>
                <span class="chev"></span>
              </span>
            </div>
            <div v-if="expanded === `weeks-${idx}`" class="expand-panel" @click.stop>
              <div class="range-line">
                <select class="select" :value="Math.min(slot.weeksStart, slot.weeksEnd)" @change="setWeeksStart(slot, $event.target.value)">
                  <option v-for="w in weekOptions" :key="w" :value="w">第{{ w }}周</option>
                </select>
                <span class="range-sep">至</span>
                <select class="select" :value="Math.max(slot.weeksStart, slot.weeksEnd)" @change="setWeeksEnd(slot, $event.target.value)">
                  <option v-for="w in weekOptions" :key="w" :value="w">第{{ w }}周</option>
                </select>
              </div>
              <div class="chips">
                <button
                  v-for="m in weekModes"
                  :key="m.key"
                  class="chip"
                  :class="{ active: slot.weekMode === m.key }"
                  @click="slot.weekMode = m.key"
                >
                  {{ m.label }}
                </button>
              </div>
            </div>

            <!-- 节数 -->
            <div class="row" :class="{ open: expanded === `slot-${idx}` }" @click="toggle(`slot-${idx}`)">
              <span class="row-left">
                <span class="icon" v-html="icons.clock"></span>
                <span class="row-label">节数</span>
              </span>
              <span class="row-right">
                <span class="value dark">{{ slotText(slot) }}</span>
                <span class="chev"></span>
              </span>
            </div>
            <div v-if="expanded === `slot-${idx}`" class="expand-panel" @click.stop>
              <div class="chips day-chips">
                <button
                  v-for="(d, di) in WEEKDAY_NAMES"
                  :key="d"
                  class="chip"
                  :class="{ active: slot.day === di + 1 }"
                  @click="slot.day = di + 1"
                >
                  {{ d }}
                </button>
              </div>
              <div class="range-line">
                <select class="select" :value="Math.min(slot.start, slot.end)" @change="setStart(slot, $event.target.value)">
                  <option v-for="s in sectionOptions" :key="s" :value="s">第{{ s }}节</option>
                </select>
                <span class="range-sep">至</span>
                <select class="select" :value="Math.max(slot.start, slot.end)" @change="setEnd(slot, $event.target.value)">
                  <option v-for="s in sectionOptions" :key="s" :value="s">第{{ s }}节</option>
                </select>
              </div>
            </div>

            <!-- 自定义时间 -->
            <div class="row" :class="{ open: expanded === `custom-${idx}` }" @click="toggle(`custom-${idx}`)">
              <span class="row-left">
                <span class="icon" v-html="icons.edit"></span>
                <span class="row-label">自定义时间</span>
              </span>
              <span class="row-right">
                <span class="value dark">{{ slot.customTime ? '开启' : '关闭' }}</span>
                <span class="chev"></span>
              </span>
            </div>
            <div v-if="expanded === `custom-${idx}`" class="expand-panel" @click.stop>
              <div class="custom-line">
                <label class="switch">
                  <input v-model="slot.customTime" type="checkbox" />
                  <span class="switch-track"></span>
                </label>
                <span class="custom-hint">{{ slot.customTime ? '自定义上下课时间' : '使用时间表中的默认时间' }}</span>
              </div>
              <div v-if="slot.customTime" class="range-line">
                <input v-model="slot.customStart" class="select time-select" type="time" />
                <span class="range-sep">至</span>
                <input v-model="slot.customEnd" class="select time-select" type="time" />
              </div>
            </div>

            <!-- 教室 -->
            <div class="row" :class="{ open: expanded === `room-${idx}` }" @click="toggle(`room-${idx}`)">
              <span class="row-left">
                <span class="icon" v-html="icons.pin"></span>
                <span class="row-label">教室</span>
              </span>
              <span class="row-right">
                <span class="value" :class="{ filled: !!slot.room }">{{ slot.room || '选填' }}</span>
                <span class="chev"></span>
              </span>
            </div>
            <div v-if="expanded === `room-${idx}`" class="expand-panel" @click.stop>
              <input v-model="slot.room" class="field-input" placeholder="填写教室（选填）" maxlength="30" />
            </div>

            <!-- 老师 -->
            <div class="row" :class="{ open: expanded === `teacher-${idx}` }" @click="toggle(`teacher-${idx}`)">
              <span class="row-left">
                <span class="icon" v-html="icons.teacher"></span>
                <span class="row-label">老师</span>
              </span>
              <span class="row-right">
                <span class="value" :class="{ filled: !!slot.teacher }">{{ slot.teacher || '选填' }}</span>
                <span class="chev"></span>
              </span>
            </div>
            <div v-if="expanded === `teacher-${idx}`" class="expand-panel" @click.stop>
              <input v-model="slot.teacher" class="field-input" placeholder="填写老师姓名（选填）" maxlength="20" />
            </div>

            <!-- 备注 -->
            <div class="row" :class="{ open: expanded === `note-${idx}` }" @click="toggle(`note-${idx}`)">
              <span class="row-left">
                <span class="icon" v-html="icons.note"></span>
                <span class="row-label">备注</span>
              </span>
              <span class="row-right">
                <span class="value" :class="{ filled: !!slot.note }">{{ slot.note || '选填' }}</span>
                <span class="chev"></span>
              </span>
            </div>
            <div v-if="expanded === `note-${idx}`" class="expand-panel" @click.stop>
              <input v-model="slot.note" class="field-input" placeholder="填写备注（选填）" maxlength="60" />
            </div>
          </section>
        </template>

        <p v-if="errorMsg" class="form-error">{{ errorMsg }}</p>
        <div class="bottom-space"></div>
      </template>

      <template v-else>
        <section class="card plan-card">
          <p class="plan-title">日程</p>
          <p class="plan-desc">日程功能暂未开放，先添加课程安排吧。</p>
          <button class="ghost-btn" @click="activeTab = 'course'">去添加课程</button>
        </section>
        <div class="bottom-space"></div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.editor {
  position: fixed;
  inset: 0;
  z-index: 70;
  overflow-y: auto;
  background: #f5f5f7;
  color: #1c1c1e;
  -webkit-overflow-scrolling: touch;
  animation: editor-in 0.2s ease;
}

@keyframes editor-in {
  from {
    transform: translateX(24px);
    opacity: 0.5;
  }
  to {
    transform: translateX(0);
    opacity: 1;
  }
}

.editor-top {
  position: sticky;
  top: 0;
  z-index: 5;
  display: grid;
  grid-template-columns: 44px 1fr auto;
  align-items: center;
  gap: 8px;
  padding: 10px 14px 8px;
  background: #f5f5f7;
}

.close-btn {
  width: 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #1c1c1e;
}

.segmented {
  justify-self: center;
  display: flex;
  align-items: center;
  padding: 3px;
  background: #eaeaeD;
  border-radius: 14px;
}

.segmented button {
  min-width: 64px;
  height: 34px;
  padding: 0 18px;
  border-radius: 11px;
  font-size: 15px;
  font-weight: 500;
  color: #8e8e93;
  transition: background 0.15s ease, color 0.15s ease;
}

.segmented button.active {
  background: #fff;
  color: #1c1c1e;
  font-weight: 600;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.save-btn {
  height: 38px;
  padding: 0 17px;
  border-radius: 14px;
  background: #fff;
  color: #e5484d;
  font-size: 15px;
  font-weight: 600;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
}

.save-btn:active {
  background: #f0f0f3;
}

.editor-body {
  padding-bottom: calc(24px + env(safe-area-inset-bottom, 0px));
}

.card {
  margin: 0 12px;
  padding: 0 16px;
  background: #fff;
  border-radius: 20px;
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.02);
}

.info-card {
  margin-top: 6px;
  padding-bottom: 2px;
}

.name-row {
  padding: 4px 0 2px;
  border-bottom: 1px solid #f1f1f3;
}

.name-input {
  width: 100%;
  padding: 15px 0 13px;
  border: none;
  outline: none;
  background: transparent;
  font-size: 17px;
  color: #1c1c1e;
}

.name-input::placeholder {
  color: #c4c4ca;
}

.field-error {
  margin: -4px 0 8px;
  font-size: 12.5px;
  color: #e5484d;
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-height: 54px;
  border-bottom: 1px solid #f1f1f3;
  cursor: pointer;
}

.card > .row:last-child {
  border-bottom: none;
}

.row-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.icon {
  width: 22px;
  height: 22px;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #2a2a2e;
}

.icon :deep(svg) {
  width: 22px;
  height: 22px;
  display: block;
}

.row-label {
  font-size: 16px;
  color: #1c1c1e;
}

.row-right {
  display: flex;
  align-items: center;
  gap: 5px;
  flex: none;
  max-width: 64%;
}

.value {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  font-size: 15px;
  color: #a3a3aa;
}

.value.dark {
  color: #74747c;
}

.value.filled {
  color: #3b3b42;
}

.chev {
  width: 7px;
  height: 7px;
  flex: none;
  margin-left: 2px;
  border-right: 1.6px solid #c3c3c9;
  border-bottom: 1.6px solid #c3c3c9;
  transform: rotate(-45deg);
  transition: transform 0.18s ease;
}

.row.open .chev {
  transform: rotate(45deg);
}

.color-wheel {
  width: 27px;
  height: 27px;
  flex: none;
  border-radius: 50%;
  display: grid;
  place-items: center;
  background: conic-gradient(#ff5f6d, #ffc371, #47e6b1, #4f9dff, #a66bff, #ff5fa2, #ff5f6d);
}

.color-wheel i {
  display: block;
  width: 17px;
  height: 17px;
  border-radius: 50%;
  border: 2px solid #fff;
  box-sizing: content-box;
}

.expand-panel {
  padding: 4px 0 12px;
  border-bottom: 1px solid #f1f1f3;
  cursor: default;
}

.expand-panel + .row {
  border-top: none;
}

.card > .expand-panel:last-child {
  border-bottom: none;
}

.palette-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  padding: 6px 2px 2px;
}

.swatch {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  border: 2px solid transparent;
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.35);
  transition: transform 0.12s ease;
}

.swatch.selected {
  border-color: #1c1c1e;
  transform: scale(1.06);
}

.field-input {
  width: 100%;
  height: 40px;
  padding: 0 12px;
  border: none;
  outline: none;
  border-radius: 11px;
  background: #f5f5f7;
  font-size: 15px;
  color: #1c1c1e;
}

.field-input::placeholder {
  color: #b4b4ba;
}

.slot-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 18px 20px 9px;
}

.slot-title {
  font-size: 14px;
  color: #8e8e93;
}

.slot-actions {
  display: flex;
  align-items: center;
  gap: 20px;
  font-size: 14.5px;
}

.copy-btn {
  color: #e5484d;
  font-weight: 500;
}

.delete-btn {
  color: #1c1c1e;
  font-weight: 500;
}

.slot-card {
  padding-bottom: 2px;
}

.range-line {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
}

.range-sep {
  flex: none;
  font-size: 13.5px;
  color: #8e8e93;
}

.select {
  flex: 1;
  min-width: 0;
  height: 38px;
  padding: 0 10px;
  border: 1px solid #e7e7eb;
  border-radius: 10px;
  background: #fafafb;
  font-size: 14px;
  color: #1c1c1e;
  outline: none;
}

.time-select {
  flex: 1;
  font-family: inherit;
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}

.chip {
  height: 32px;
  padding: 0 13px;
  border-radius: 9px;
  background: #f2f2f5;
  font-size: 13.5px;
  color: #55555c;
}

.chip.active {
  background: #e5484d;
  color: #fff;
  font-weight: 600;
}

.day-chips {
  margin-top: 2px;
  margin-bottom: 8px;
}

.custom-line {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 2px 0 4px;
}

.switch {
  position: relative;
  display: inline-flex;
  width: 44px;
  height: 26px;
  flex: none;
}

.switch input {
  position: absolute;
  inset: 0;
  opacity: 0;
  margin: 0;
}

.switch-track {
  width: 100%;
  height: 100%;
  border-radius: 999px;
  background: #dcdce2;
  transition: background 0.16s ease;
}

.switch-track::after {
  content: '';
  position: absolute;
  top: 3px;
  left: 3px;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.18);
  transition: transform 0.16s ease;
}

.switch input:checked + .switch-track {
  background: #e5484d;
}

.switch input:checked + .switch-track::after {
  transform: translateX(18px);
}

.custom-hint {
  font-size: 13px;
  color: #8e8e93;
}

.form-error {
  margin: 12px 20px 0;
  font-size: 13px;
  color: #e5484d;
}

.bottom-space {
  height: 40px;
}

.plan-card {
  margin-top: 12px;
  padding: 28px 18px;
  text-align: center;
}

.plan-title {
  margin: 0;
  font-size: 17px;
  font-weight: 600;
  color: #1c1c1e;
}

.plan-desc {
  margin: 8px 0 16px;
  font-size: 13.5px;
  color: #8e8e93;
}
</style>