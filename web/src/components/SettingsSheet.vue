<script setup>
import { computed, onBeforeUnmount, ref } from 'vue'

const props = defineProps({
  settings: { type: Object, required: true },
  termStart: { type: String, default: '' },
  totalWeeks: { type: Number, default: 20 },
  thisWeek: { type: Number, default: 1 },
  timeName: { type: String, default: '' },
  timetables: { type: Array, default: () => [] },
  activeId: { type: String, default: '' }
})
const emit = defineEmits([
  'update',
  'clear',
  'close',
  'edit-time',
  'switch-timetable',
  'create-timetable',
  'rename-timetable',
  'delete-timetable'
])

const timeSummary = computed(() => {
  const list = props.settings.sectionTimes || []
  if (!list.length) return '点击设置每节课上下课时间'
  const first = list[0].start
  const last = list[list.length - 1].end
  const prefix = props.timeName ? `${props.timeName} · ` : ''
  return `${prefix}${first} - ${last} · 每节${props.settings.periodDuration}分钟 · 课间${props.settings.breakDuration}分钟`
})

const currentTimetable = computed(
  () => props.timetables.find((t) => t.id === props.activeId) || props.timetables[0] || null
)
const currentName = computed(() => (currentTimetable.value && currentTimetable.value.name) || '')

const confirmingClear = ref(false)
const confirmingDelete = ref(false)
const renaming = ref(false)
const renameValue = ref('')
let confirmTimer = null
let deleteTimer = null

function resetConfirmDelete() {
  clearTimeout(deleteTimer)
  confirmingDelete.value = false
}

function onTimetableChange(event) {
  resetConfirmDelete()
  renaming.value = false
  const id = event.target.value
  if (id && id !== props.activeId) emit('switch-timetable', id)
}

function onDeleteClick() {
  if (props.timetables.length <= 1) return
  if (!confirmingDelete.value) {
    confirmingDelete.value = true
    clearTimeout(deleteTimer)
    deleteTimer = setTimeout(() => {
      confirmingDelete.value = false
    }, 3000)
    return
  }
  resetConfirmDelete()
  emit('delete-timetable', props.activeId)
}

function startRename() {
  renameValue.value = currentName.value
  renaming.value = true
}

function confirmRename() {
  const name = renameValue.value.trim().slice(0, 12)
  if (!name) return
  emit('rename-timetable', name)
  renaming.value = false
}

function onClearClick() {
  if (!confirmingClear.value) {
    confirmingClear.value = true
    clearTimeout(confirmTimer)
    confirmTimer = setTimeout(() => {
      confirmingClear.value = false
    }, 3000)
    return
  }
  clearTimeout(confirmTimer)
  confirmingClear.value = false
  emit('clear')
}

function onDateChange(event) {
  emit('update', { termStart: event.target.value })
}

function changeWeeks(delta) {
  const next = Math.min(30, Math.max(1, props.totalWeeks + delta))
  if (next !== props.totalWeeks) emit('update', { totalWeeks: next })
}

onBeforeUnmount(() => {
  clearTimeout(confirmTimer)
  clearTimeout(deleteTimer)
})
</script>

<template>
  <div class="mask sheet-mask" @click.self="$emit('close')">
    <div class="sheet">
      <div class="sheet-head">
        <span class="sheet-title">课表设置</span>
        <button class="sheet-close" aria-label="关闭" @click="$emit('close')">×</button>
      </div>

      <div class="setting-row tt-current-row">
        <div class="setting-text">
          <div class="setting-name">当前课程表</div>
          <div class="setting-desc">每张课程表独立保存课程与上课时间</div>
        </div>
        <select
          class="tt-select"
          :value="activeId"
          aria-label="选择当前课程表"
          @change="onTimetableChange"
        >
          <option v-for="t in timetables" :key="t.id" :value="t.id">
            {{ t.name }}（{{ t.courses.length }}门）
          </option>
        </select>
      </div>

      <div v-if="renaming" class="tt-rename">
        <input
          v-model="renameValue"
          class="tt-rename-input"
          maxlength="12"
          placeholder="请输入课程表名称"
          @keyup.enter="confirmRename"
        />
        <button class="tt-chip primary" @click="confirmRename">确定</button>
        <button class="tt-chip" @click="renaming = false">取消</button>
      </div>

      <div class="tt-actions">
        <button class="tt-chip" @click="$emit('create-timetable')">＋ 新建课表</button>
        <button class="tt-chip" @click="startRename">重命名</button>
        <button v-if="timetables.length > 1" class="tt-chip danger" @click="onDeleteClick">
          {{ confirmingDelete ? '再次点击确认删除' : '删除当前课表' }}
        </button>
      </div>

      <div class="setting-row">
        <div class="setting-text">
          <div class="setting-name">学期开始日期</div>
          <div class="setting-desc">开学第一周的周一，用于计算当前周次</div>
        </div>
        <input class="date-input" type="date" :value="settings.termStart || termStart" @change="onDateChange" />
      </div>

      <div class="setting-row">
        <div class="setting-text">
          <div class="setting-name">学期总周数</div>
          <div class="setting-desc">当前是第 {{ thisWeek }} 周</div>
        </div>
        <div class="stepper">
          <button aria-label="减少一周" @click="changeWeeks(-1)">−</button>
          <span>{{ totalWeeks }}</span>
          <button aria-label="增加一周" @click="changeWeeks(1)">+</button>
        </div>
      </div>

      <button class="setting-row entry-row" @click="$emit('edit-time')">
        <div class="setting-text">
          <div class="setting-name">上课时间</div>
          <div class="setting-desc">{{ timeSummary }}</div>
        </div>
        <span class="entry-chevron" aria-hidden="true">›</span>
      </button>

      <div class="setting-row">
        <div class="setting-text">
          <div class="setting-name">显示非本周课程</div>
          <div class="setting-desc">以半透明方式显示其他周次的课程</div>
        </div>
        <button
          class="switch"
          :class="{ on: settings.showInactive }"
          role="switch"
          :aria-checked="settings.showInactive"
          @click="$emit('update', { showInactive: !settings.showInactive })"
        >
          <span></span>
        </button>
      </div>

      <div v-if="settings.termName" class="setting-row">
        <div class="setting-text">
          <div class="setting-name">当前学期</div>
          <div class="setting-desc">{{ settings.termName }}</div>
        </div>
      </div>

      <div class="sheet-actions">
        <button class="danger-btn" @click="onClearClick">
          {{ confirmingClear ? '再次点击确认清空当前课表' : '清空当前课表课程' }}
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.setting-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 15px 0;
  border-bottom: 1px solid var(--line);
}

.tt-current-row {
  border-bottom: none;
  padding-bottom: 10px;
}

.tt-select {
  flex: none;
  max-width: 150px;
  height: 36px;
  padding: 0 28px 0 10px;
  border: 1px solid #e2e7f2;
  border-radius: 10px;
  background-color: #f8f9fd;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'%3E%3Cpath d='M6 9l6 6 6-6' fill='none' stroke='%236b7488' stroke-width='2.2' stroke-linecap='round' stroke-linejoin='round'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 8px center;
  background-size: 12px;
  color: var(--text);
  font-size: 13px;
  font-weight: 500;
  outline: none;
  text-overflow: ellipsis;
  -webkit-appearance: none;
  appearance: none;
}

.tt-rename {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 0 0 12px;
  border-bottom: 1px solid var(--line);
}

.tt-rename-input {
  flex: 1;
  min-width: 0;
  height: 34px;
  padding: 0 10px;
  border: 1px solid #e2e7f2;
  border-radius: 10px;
  background: #f8f9fd;
  color: var(--text);
  font-size: 13px;
  outline: none;
}

.tt-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 0 0 14px;
  border-bottom: 1px solid var(--line);
}

.tt-chip {
  height: 30px;
  padding: 0 11px;
  border-radius: 999px;
  background: #f4f6fb;
  color: var(--text-2);
  font-size: 12.5px;
  font-weight: 500;
}

.tt-chip:active {
  opacity: 0.7;
}

.tt-chip.primary {
  background: var(--primary);
  color: #fff;
}

.tt-chip.danger {
  background: #fff1f1;
  color: var(--danger);
}

.entry-row {
  width: 100%;
  text-align: left;
}

.entry-chevron {
  flex: none;
  font-size: 22px;
  line-height: 1;
  color: #c3cad9;
}

.setting-text {
  min-width: 0;
}

.setting-name {
  font-size: 14px;
  font-weight: 500;
  color: var(--text);
}

.setting-desc {
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--text-3);
  word-break: break-word;
}

.date-input {
  flex: none;
  height: 36px;
  padding: 0 10px;
  border: 1px solid #e2e7f2;
  border-radius: 10px;
  background: #f8f9fd;
  color: var(--text);
  font-size: 13px;
  outline: none;
}

.stepper {
  flex: none;
  display: flex;
  align-items: center;
  gap: 2px;
  padding: 3px;
  border-radius: 999px;
  background: #f4f6fb;
}

.stepper button {
  width: 30px;
  height: 30px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: #fff;
  color: var(--primary);
  font-size: 16px;
  line-height: 1;
  box-shadow: 0 1px 3px rgba(31, 41, 84, 0.12);
}

.stepper span {
  min-width: 34px;
  text-align: center;
  font-size: 14px;
  font-weight: 600;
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

.sheet-actions {
  padding-top: 20px;
}
</style>