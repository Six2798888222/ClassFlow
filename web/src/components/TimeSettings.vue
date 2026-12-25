<script setup>
import { reactive } from 'vue'
import { defaultSectionTimes, minutesToTime, normalizeTimeValue, timeToMinutes } from '../lib/schedule'

const MIN_SECTIONS = 12
const MAX_SECTIONS = 16
const MAX_DAY_MINUTES = 23 * 60 + 59

const props = defineProps({
  settings: { type: Object, required: true },
  name: { type: String, default: '' },
  isNew: { type: Boolean, default: false }
})
const emit = defineEmits(['save', 'close'])

function clamp(value, min, max, fallback) {
  const n = Math.round(Number(value))
  if (!Number.isFinite(n)) return fallback
  return Math.min(max, Math.max(min, n))
}

function initSections(list) {
  if (!Array.isArray(list) || !list.length) return defaultSectionTimes()
  const fallback = defaultSectionTimes()
  const result = list.slice(0, MAX_SECTIONS).map((item, i) => {
    const def = fallback[i] || { start: '08:00', end: '08:45' }
    return {
      start: normalizeTimeValue(item && item.start) || def.start,
      end: normalizeTimeValue(item && item.end) || def.end
    }
  })
  while (result.length < MIN_SECTIONS) result.push({ ...fallback[result.length] })
  return result
}

const draft = reactive({
  name: props.name || (props.isNew ? '新时间表' : '默认'),
  fixedDuration: props.settings.fixedDuration !== false,
  periodDuration: clamp(props.settings.periodDuration, 5, 240, 45),
  breakDuration: clamp(props.settings.breakDuration, 0, 120, 5),
  sections: initSections(props.settings.sectionTimes)
})

function fmt(minutes) {
  return minutesToTime(minutes)
}

/**
 * 从第 index 节开始，按「每节课时长 + 课间时间」把后续节次依次顺延。
 */
function cascadeFrom(index) {
  const duration = draft.periodDuration
  const gap = draft.breakDuration
  const first = timeToMinutes(draft.sections[index].start)
  if (first === null) return
  let startMin = first
  let prevEnd = first
  for (let i = index; i < draft.sections.length; i++) {
    if (i > index) startMin = prevEnd + gap
    const start = Math.min(startMin, MAX_DAY_MINUTES)
    const end = Math.min(start + duration, MAX_DAY_MINUTES)
    draft.sections[i].start = fmt(start)
    draft.sections[i].end = fmt(end)
    prevEnd = end
  }
}

function recomputeEnds() {
  for (const sec of draft.sections) {
    const start = timeToMinutes(sec.start)
    if (start === null) continue
    sec.end = fmt(Math.min(start + draft.periodDuration, MAX_DAY_MINUTES))
  }
}

function onStartChange(index, event) {
  const value = normalizeTimeValue(event.target.value)
  if (!value) {
    event.target.value = draft.sections[index].start
    return
  }
  draft.sections[index].start = value
  if (draft.fixedDuration) {
    cascadeFrom(index)
  } else {
    const start = timeToMinutes(value)
    const end = timeToMinutes(draft.sections[index].end)
    if (end === null || end <= start) {
      draft.sections[index].end = fmt(Math.min(start + draft.periodDuration, MAX_DAY_MINUTES))
    }
  }
  event.target.value = draft.sections[index].start
}

function onEndChange(index, event) {
  const value = normalizeTimeValue(event.target.value)
  const start = timeToMinutes(draft.sections[index].start)
  const end = value ? timeToMinutes(value) : null
  if (end === null || (start !== null && end <= start)) {
    event.target.value = draft.sections[index].end
    return
  }
  draft.sections[index].end = value
  event.target.value = value
}

function onDurationChange(event) {
  const value = clamp(event.target.value, 5, 240, draft.periodDuration)
  draft.periodDuration = value
  event.target.value = value
  if (draft.fixedDuration) cascadeFrom(0)
}

function onBreakChange(event) {
  const value = clamp(event.target.value, 0, 120, draft.breakDuration)
  draft.breakDuration = value
  event.target.value = value
  if (draft.fixedDuration) cascadeFrom(0)
}

function toggleFixed() {
  draft.fixedDuration = !draft.fixedDuration
  if (draft.fixedDuration) recomputeEnds()
}

function addSection() {
  if (draft.sections.length >= MAX_SECTIONS) return
  const last = draft.sections[draft.sections.length - 1]
  const lastEnd = last ? timeToMinutes(last.end) : null
  const base = lastEnd === null ? 8 * 60 : lastEnd
  const start = Math.min(base + draft.breakDuration, MAX_DAY_MINUTES)
  const end = Math.min(start + draft.periodDuration, MAX_DAY_MINUTES)
  draft.sections.push({ start: fmt(start), end: fmt(end) })
}

function removeLast() {
  if (draft.sections.length > MIN_SECTIONS) draft.sections.pop()
}

function save() {
  const name = String(draft.name || '').trim().slice(0, 12) || (props.isNew ? '新时间表' : '默认')
  emit('save', {
    name,
    fixedDuration: draft.fixedDuration,
    periodDuration: draft.periodDuration,
    breakDuration: draft.breakDuration,
    sectionTimes: draft.sections.map((s) => ({ start: s.start, end: s.end }))
  })
}
</script>

<template>
  <div class="tp-page">
    <header class="tp-head">
      <button class="tp-back" aria-label="返回" @click="$emit('close')">
        <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true">
          <path
            d="M15 5l-7 7 7 7"
            fill="none"
            stroke="currentColor"
            stroke-width="2.2"
            stroke-linecap="round"
            stroke-linejoin="round"
          />
        </svg>
      </button>
      <h2 class="tp-title">{{ isNew ? '新建时间表' : '编辑时间表' }}</h2>
      <button class="tp-save" @click="save">保存</button>
    </header>

    <div class="tp-body">
      <div class="tp-card">
        <div class="tp-row tp-name-row">
          <span class="tp-row-title">时间表名称</span>
          <input
            v-model="draft.name"
            class="tp-name-input"
            maxlength="12"
            placeholder="如：大二上 / 冬季"
          />
        </div>
      </div>

      <div class="tp-card">
        <div class="tp-row">
          <div class="tp-row-main">
            <div class="tp-row-title">固定上课时长</div>
            <div class="tp-row-desc">修改上课时间会跟随联动</div>
          </div>
          <button
            class="switch"
            :class="{ on: draft.fixedDuration }"
            role="switch"
            :aria-checked="draft.fixedDuration"
            aria-label="固定上课时长"
            @click="toggleFixed"
          >
            <span></span>
          </button>
        </div>

        <div class="tp-row">
          <div class="tp-row-main">
            <div class="tp-row-title">每节课时长（分钟）</div>
            <div class="tp-row-desc">自动计算每节课的下课时间</div>
          </div>
          <label class="tp-num">
            <input
              type="number"
              inputmode="numeric"
              min="5"
              max="240"
              :value="draft.periodDuration"
              @change="onDurationChange"
            />
            <span>分钟</span>
          </label>
        </div>

        <div class="tp-row">
          <div class="tp-row-main">
            <div class="tp-row-title">课间时间（分钟）</div>
            <div class="tp-row-desc">用于计算下节课上课时间</div>
          </div>
          <label class="tp-num">
            <input
              type="number"
              inputmode="numeric"
              min="0"
              max="120"
              :value="draft.breakDuration"
              @change="onBreakChange"
            />
            <span>分钟</span>
          </label>
        </div>
      </div>

      <div class="tp-hint-row">
        <span class="tp-tip">请注意是 24 小时制！</span>
        <div class="tp-hint-actions">
          <button
            v-if="draft.sections.length > MIN_SECTIONS"
            class="tp-mini-btn"
            @click="removeLast"
          >
            － 移除
          </button>
          <button
            class="tp-add-btn"
            :disabled="draft.sections.length >= MAX_SECTIONS"
            @click="addSection"
          >
            ＋ 添加
          </button>
        </div>
      </div>

      <div class="tp-card tp-list">
        <div v-for="(sec, i) in draft.sections" :key="i" class="tp-period">
          <span class="tp-period-name">第{{ i + 1 }}节课</span>
          <div class="tp-times">
            <input
              class="tp-time"
              type="time"
              :value="sec.start"
              :aria-label="`第${i + 1}节课上课时间`"
              @change="onStartChange(i, $event)"
            />
            <span class="tp-dash">-</span>
            <input
              v-if="!draft.fixedDuration"
              class="tp-time"
              type="time"
              :value="sec.end"
              :aria-label="`第${i + 1}节课下课时间`"
              @change="onEndChange(i, $event)"
            />
            <span
              v-else
              class="tp-time readonly"
              :aria-label="`第${i + 1}节课下课时间`"
            >
              {{ sec.end }}
            </span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.tp-page {
  position: fixed;
  inset: 0;
  z-index: 72;
  display: flex;
  flex-direction: column;
  background: #f4f6fb;
  animation: tp-slide-in 0.22s ease;
}

@keyframes tp-slide-in {
  from {
    transform: translateX(28px);
    opacity: 0.5;
  }
  to {
    transform: translateX(0);
    opacity: 1;
  }
}

.tp-head {
  position: sticky;
  top: 0;
  z-index: 2;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 52px;
  padding: 0 8px;
  background: #f4f6fb;
}

.tp-back {
  width: 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #1f2430;
}

.tp-back:active {
  opacity: 0.6;
}

.tp-title {
  margin: 0;
  font-size: 17px;
  font-weight: 600;
  color: #1f2430;
}

.tp-save {
  min-width: 52px;
  height: 36px;
  padding: 0 8px;
  font-size: 15px;
  font-weight: 600;
  color: var(--primary);
  text-align: right;
}

.tp-save:active {
  opacity: 0.65;
}

.tp-body {
  flex: 1;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
  padding: 6px 14px calc(28px + env(safe-area-inset-bottom, 0px));
}

.tp-card {
  margin-bottom: 12px;
  padding: 0 16px;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 4px 16px rgba(31, 41, 84, 0.04);
}

.tp-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 58px;
  padding: 12px 0;
  border-bottom: 1px solid #f0f2f7;
}

.tp-row:last-child {
  border-bottom: none;
}

.tp-row-main {
  min-width: 0;
}

.tp-row-title {
  font-size: 15px;
  font-weight: 500;
  color: #1f2430;
  line-height: 1.4;
}

.tp-row-desc {
  margin-top: 3px;
  font-size: 12px;
  color: #9aa3b5;
  line-height: 1.4;
}

.tp-name-row {
  min-height: 54px;
}

.tp-name-input {
  flex: 1;
  min-width: 0;
  height: 36px;
  border: none;
  outline: none;
  background: transparent;
  text-align: right;
  font-size: 15px;
  color: #1f2430;
}

.tp-name-input::placeholder {
  color: #b4bccb;
}

.switch {
  position: relative;
  flex: none;
  width: 46px;
  height: 26px;
  border-radius: 999px;
  background: #dfe4ef;
  transition: background 0.18s ease;
}

.switch span {
  position: absolute;
  top: 3px;
  left: 3px;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.18);
  transition: transform 0.18s ease;
}

.switch.on {
  background: var(--primary);
}

.switch.on span {
  transform: translateX(20px);
}

.tp-num {
  flex: none;
  display: flex;
  align-items: center;
  gap: 4px;
  height: 36px;
  padding: 0 10px;
  border-radius: 10px;
  background: #f3f5fb;
  color: #6b7488;
  font-size: 13px;
}

.tp-num input {
  width: 40px;
  border: none;
  outline: none;
  background: transparent;
  text-align: right;
  font-size: 15px;
  font-weight: 600;
  color: #1f2430;
  -moz-appearance: textfield;
  appearance: textfield;
}

.tp-num input::-webkit-outer-spin-button,
.tp-num input::-webkit-inner-spin-button {
  -webkit-appearance: none;
  margin: 0;
}

.tp-hint-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 4px 4px 10px;
}

.tp-tip {
  font-size: 12px;
  color: #9aa3b5;
}

.tp-hint-actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

.tp-mini-btn {
  height: 28px;
  padding: 0 8px;
  border-radius: 8px;
  color: #8a93a6;
  font-size: 12.5px;
  font-weight: 500;
}

.tp-add-btn {
  height: 28px;
  padding: 0 6px;
  color: var(--primary);
  font-size: 13px;
  font-weight: 500;
}

.tp-add-btn:disabled {
  color: #b7c0d4;
}

.tp-list {
  padding-top: 2px;
  padding-bottom: 2px;
}

.tp-period {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-height: 56px;
  padding: 10px 0;
  border-bottom: 1px solid #f0f2f7;
}

.tp-period:last-child {
  border-bottom: none;
}

.tp-period-name {
  flex: none;
  font-size: 15px;
  font-weight: 500;
  color: #1f2430;
}

.tp-times {
  display: flex;
  align-items: center;
  gap: 7px;
}

.tp-dash {
  color: #9aa3b5;
  font-size: 13px;
}

.tp-time {
  width: 80px;
  height: 36px;
  padding: 0 4px;
  border: none;
  border-radius: 10px;
  outline: none;
  background: #eef2ff;
  text-align: center;
  font-family: inherit;
  font-size: 14.5px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  color: #1f2430;
}

.tp-time::-webkit-calendar-picker-indicator {
  opacity: 0.4;
  width: 13px;
  height: 13px;
  margin-left: -2px;
}

.tp-time.readonly {
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f2f3f7;
  color: #9aa3b5;
  font-weight: 500;
}
</style>