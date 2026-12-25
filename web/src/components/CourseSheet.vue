<script setup>
import { computed, ref } from 'vue'
import { dayText, formatWeeks, sectionText } from '../lib/schedule'
import { courseColor, paletteColor } from '../lib/colors'

const props = defineProps({
  course: { type: Object, required: true },
  week: { type: Number, default: 1 }
})
const emit = defineEmits(['close', 'delete'])

const confirmingDelete = ref(false)

const color = computed(() => {
  const raw = props.course.color
  if (raw && typeof raw === 'object' && raw.gradient) return raw
  if (typeof raw === 'string') return paletteColor(raw) || courseColor(props.course.name)
  return courseColor(props.course.name)
})

// 「仅第 X 周…」默认针对当前查看周；若该周无此课则取它最早的一周
const occurrenceWeek = computed(() => {
  const weeks = Array.isArray(props.course.weeks)
    ? props.course.weeks.map(Number).filter((n) => Number.isFinite(n))
    : []
  const current = Number(props.week) || 1
  if (weeks.length) {
    return weeks.includes(current) ? current : Math.min(...weeks)
  }
  return current
})

const occurrenceLabel = computed(
  () => `仅第${occurrenceWeek.value}周${dayText(props.course.day)}的这节课`
)
const sameDayLabel = computed(
  () => `全部${dayText(props.course.day)}同老师同地点的这节课`
)

function chooseDelete(mode) {
  emit('delete', { mode, week: occurrenceWeek.value })
}
</script>

<template>
  <div class="mask sheet-mask" @click.self="$emit('close')">
    <div class="sheet">
      <div class="sheet-head">
        <span class="sheet-title">课程详情</span>
        <button class="sheet-close" aria-label="关闭" @click="$emit('close')">×</button>
      </div>

      <div class="hero" :style="{ background: color.gradient }">
        <span class="hero-tag">课程</span>
        <h2>{{ course.name }}</h2>
        <p v-if="course.teacher">{{ course.teacher }}</p>
      </div>

      <div class="detail-list">
        <div class="detail-row">
          <span class="detail-label">时间</span>
          <span class="detail-value">{{ dayText(course.day) }} · {{ sectionText(course) }}</span>
        </div>
        <div class="detail-row">
          <span class="detail-label">地点</span>
          <span class="detail-value">{{ course.room || '暂未填写' }}</span>
        </div>
        <div class="detail-row">
          <span class="detail-label">教师</span>
          <span class="detail-value">{{ course.teacher || '暂未填写' }}</span>
        </div>
        <div class="detail-row">
          <span class="detail-label">周次</span>
          <span class="detail-value">
            {{ formatWeeks(course.weeks) }}
            <template v-if="course.weeks && course.weeks.length">
              （共 {{ course.weeks.length }} 周）
            </template>
          </span>
        </div>
      </div>

      <button class="delete-trigger" @click="confirmingDelete = true">
        <svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
          <path d="M4 7h16M9.5 7V5.2c0-.7.5-1.2 1.2-1.2h2.6c.7 0 1.2.5 1.2 1.2V7M6.5 7l.9 11.2c.1.9.8 1.6 1.7 1.6h5.8c.9 0 1.6-.7 1.7-1.6L18 7" />
          <path d="M10 11v5M14 11v5" />
        </svg>
        <span>删除课程</span>
      </button>
    </div>
  </div>

  <!-- 删除范围选择（仿系统底部动作列表） -->
  <div v-if="confirmingDelete" class="delete-mask" @click.self="confirmingDelete = false">
    <div class="delete-sheet">
      <div class="delete-group">
        <button class="delete-option" @click="chooseDelete('occurrence')">
          {{ occurrenceLabel }}
        </button>
        <button class="delete-option" @click="chooseDelete('sameSlot')">
          {{ sameDayLabel }}
        </button>
        <button class="delete-option" @click="chooseDelete('allCourse')">
          这门课程的全部时间段
        </button>
      </div>
      <button class="delete-cancel" @click="confirmingDelete = false">取消</button>
    </div>
  </div>
</template>

<style scoped>
.hero {
  margin: 6px 0 12px;
  padding: 16px;
  border-radius: 16px;
  color: #fff;
  box-shadow: 0 8px 18px rgba(70, 90, 160, 0.18);
}

.hero-tag {
  display: inline-block;
  margin-bottom: 6px;
  padding: 1px 8px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.26);
  color: #fff;
  font-size: 10px;
  font-weight: 500;
}

.hero h2 {
  margin: 0;
  font-size: 19px;
  font-weight: 700;
  line-height: 1.35;
  color: #fff;
  word-break: break-word;
}

.hero p {
  margin: 4px 0 0;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.86);
}

.detail-list {
  padding-bottom: 4px;
}

.detail-row {
  display: flex;
  align-items: flex-start;
  gap: 14px;
  padding: 12px 2px;
  border-bottom: 1px solid var(--line);
}

.detail-row:last-child {
  border-bottom: none;
}

.detail-label {
  width: 42px;
  flex: none;
  padding-top: 1px;
  font-size: 12px;
  color: var(--text-3);
}

.detail-value {
  font-size: 13.5px;
  font-weight: 500;
  color: var(--text);
  word-break: break-word;
}

.delete-trigger {
  width: 100%;
  height: 46px;
  margin-top: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  border-radius: 14px;
  background: #fff1f1;
  color: #e5484d;
  font-size: 14.5px;
  font-weight: 600;
  transition: background 0.12s ease;
}

.delete-trigger:active {
  background: #ffe4e4;
}

.delete-mask {
  position: fixed;
  inset: 0;
  z-index: 80;
  background: rgba(17, 24, 39, 0.4);
  display: flex;
  align-items: flex-end;
  justify-content: center;
  animation: fade-in 0.16s ease;
}

.delete-sheet {
  width: 100%;
  max-width: 520px;
  padding: 0 8px calc(10px + env(safe-area-inset-bottom, 0px));
  display: flex;
  flex-direction: column;
  gap: 14px;
  animation: sheet-up 0.2s ease;
}

.delete-group {
  overflow: hidden;
  background: #fff;
  border-radius: 16px;
}

.delete-option {
  width: 100%;
  min-height: 58px;
  padding: 16px 14px;
  background: #fff;
  color: #1c1c1e;
  font-size: 16.5px;
  font-weight: 500;
  line-height: 1.35;
  text-align: center;
  border-top: 1px solid #f0f0f2;
  transition: background 0.1s ease;
}

.delete-option:first-child {
  border-top: none;
}

.delete-option:active {
  background: #f3f3f5;
}

.delete-cancel {
  width: 100%;
  min-height: 56px;
  border-radius: 16px;
  background: #fff;
  color: #ff4d5e;
  font-size: 17px;
  font-weight: 600;
  transition: background 0.1s ease;
}

.delete-cancel:active {
  background: #f3f3f5;
}
</style>