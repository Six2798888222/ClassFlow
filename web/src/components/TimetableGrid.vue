<script setup>
import { computed, ref, watch } from 'vue'
import { isCourseActive, isSameDay, sectionTime, WEEKDAY_NAMES } from '../lib/schedule'

const SLOT_HEIGHT = 76
const SWIPE_THRESHOLD = 52

const props = defineProps({
  dates: { type: Array, required: true },
  courses: { type: Array, default: () => [] },
  week: { type: Number, default: 1 },
  totalWeeks: { type: Number, default: 20 },
  showInactive: { type: Boolean, default: false },
  sectionTimes: { type: Array, default: () => [] }
})
const emit = defineEmits(['select', 'swipe'])

const today = new Date()

const monthLabel = computed(() => (props.dates[0] ? props.dates[0].getMonth() + 1 : ''))

const sectionCount = computed(() => {
  let max = Math.max(12, props.sectionTimes.length)
  for (const c of props.courses) {
    const end = Number(c.end) || 0
    if (end > max) max = end
  }
  return Math.min(Math.max(max, 12), 16)
})
const slots = computed(() => Array.from({ length: sectionCount.value }, (_, i) => i + 1))
const axisTimes = computed(() => slots.value.map((s) => sectionTime(s, props.sectionTimes)))

const byDay = computed(() => {
  const result = { 1: [], 2: [], 3: [], 4: [], 5: [], 6: [], 7: [] }
  for (const c of props.courses) {
    const active = isCourseActive(c, props.week)
    if (!active && !props.showInactive) continue
    if (!result[c.day]) continue
    result[c.day].push({ ...c, active })
  }
  for (let d = 1; d <= 7; d++) result[d] = layoutDay(result[d])
  return result
})

// 同一时间段有多门课时并排显示
function layoutDay(items) {
  if (!items.length) return []
  const sorted = [...items].sort((a, b) => a.start - b.start || b.end - a.end)
  const out = []
  let cluster = []
  let clusterEnd = 0

  const flush = () => {
    if (!cluster.length) return
    const cols = []
    for (const c of cluster) {
      let idx = cols.findIndex((end) => end < c.start)
      if (idx === -1) {
        cols.push(c.end)
        idx = cols.length - 1
      } else {
        cols[idx] = c.end
      }
      c._col = idx
    }
    const n = cols.length
    for (const c of cluster) {
      out.push({ ...c, left: (c._col * 100) / n, width: 100 / n })
    }
    cluster = []
  }

  for (const c of sorted) {
    if (!cluster.length) {
      cluster.push(c)
      clusterEnd = c.end
    } else if (c.start > clusterEnd) {
      flush()
      cluster.push(c)
      clusterEnd = c.end
    } else {
      cluster.push(c)
      clusterEnd = Math.max(clusterEnd, c.end)
    }
  }
  flush()
  return out
}

function wrapStyle(c) {
  const start = Math.max(1, Number(c.start) || 1)
  const end = Math.min(sectionCount.value, Math.max(start, Number(c.end) || start))
  return {
    top: `${(start - 1) * SLOT_HEIGHT}px`,
    height: `${(end - start + 1) * SLOT_HEIGHT}px`,
    left: `${c.left}%`,
    width: `${c.width}%`
  }
}

// 卡片底部小标签：非本周 / 单周 / 双周
function badgeOf(c) {
  if (!c.active) return '非本周'
  const weeks = Array.isArray(c.weeks) ? c.weeks : []
  if (weeks.length < 2) return ''
  const allOdd = weeks.every((w) => w % 2 === 1)
  const allEven = weeks.every((w) => w % 2 === 0)
  if (allOdd) return '单周'
  if (allEven) return '双周'
  return ''
}

// ------------------------------ 左右滑动切换周 ------------------------------

const dragX = ref(0)
const dragging = ref(false)
const animClass = ref('')

let touchStartX = 0
let touchStartY = 0
let touchStartTime = 0
let axisLocked = ''
let suppressClick = false

const dragStyle = computed(() => ({
  transform: dragX.value ? `translate3d(${dragX.value}px, 0, 0)` : 'translate3d(0, 0, 0)',
  transition: dragging.value ? 'none' : 'transform 0.22s ease'
}))

watch(
  () => props.week,
  (next, prev) => {
    animClass.value = next > prev ? 'enter-right' : 'enter-left'
  }
)

function onTouchStart(e) {
  if (e.touches.length !== 1) return
  const t = e.touches[0]
  touchStartX = t.clientX
  touchStartY = t.clientY
  touchStartTime = Date.now()
  axisLocked = ''
  dragging.value = false
  dragX.value = 0
  suppressClick = false
}

function onTouchMove(e) {
  if (e.touches.length !== 1) return
  const t = e.touches[0]
  const dx = t.clientX - touchStartX
  const dy = t.clientY - touchStartY
  if (!axisLocked) {
    if (Math.abs(dx) < 8 && Math.abs(dy) < 8) return
    axisLocked = Math.abs(dx) > Math.abs(dy) ? 'x' : 'y'
    if (axisLocked === 'x') dragging.value = true
  }
  if (axisLocked !== 'x') return

  suppressClick = true
  let offset = dx
  // 第一周继续右滑 / 最后一周继续左滑时增加阻尼
  const atStart = dx > 0 && props.week <= 1
  const atEnd = dx < 0 && props.week >= props.totalWeeks
  if (atStart || atEnd) offset = dx * 0.28
  dragX.value = offset
}

function onTouchEnd() {
  if (!dragging.value) {
    axisLocked = ''
    return
  }
  const dx = dragX.value
  const elapsed = Date.now() - touchStartTime
  dragging.value = false
  dragX.value = 0
  axisLocked = ''

  // 位移超过阈值，或快速轻扫，都算一次切周
  const passed = Math.abs(dx) >= SWIPE_THRESHOLD || (elapsed < 250 && Math.abs(dx) > 28)
  if (passed) {
    emit('swipe', dx < 0 ? 'next' : 'prev')
  }
  setTimeout(() => {
    suppressClick = false
  }, 60)
}

function onCourseClick(c) {
  if (suppressClick) return
  emit('select', c)
}
</script>

<template>
  <div
    class="tt"
    @touchstart.passive="onTouchStart"
    @touchmove="onTouchMove"
    @touchend="onTouchEnd"
    @touchcancel="onTouchEnd"
  >
    <div class="tt-drag" :style="dragStyle">
      <div :key="week" class="tt-inner" :class="animClass">
        <div class="tt-head">
          <div class="tt-month">
            <strong>{{ monthLabel }}</strong>
            <span>月</span>
          </div>
          <div
            v-for="(d, i) in dates"
            :key="i"
            class="tt-day-head"
            :class="{ today: isSameDay(d, today) }"
          >
            <span class="wd">{{ WEEKDAY_NAMES[i].slice(1) }}</span>
            <small>{{ d.getDate() }}</small>
          </div>
        </div>

        <div class="tt-body">
          <div class="tt-axis">
            <div v-for="s in slots" :key="s" class="tt-axis-cell" :style="{ height: SLOT_HEIGHT + 'px' }">
              <strong>{{ s }}</strong>
              <span>{{ axisTimes[s - 1].start }}</span>
              <span>{{ axisTimes[s - 1].end }}</span>
            </div>
          </div>

          <div v-for="d in 7" :key="d" class="tt-col">
            <div v-for="s in slots" :key="s" class="tt-bg-cell" :style="{ height: SLOT_HEIGHT + 'px' }"></div>

            <div
              v-for="c in byDay[d]"
              :key="c.id"
              class="tt-course-wrap"
              :style="wrapStyle(c)"
              @click="onCourseClick(c)"
            >
              <div
                class="tt-course"
                :class="{ inactive: !c.active }"
                :style="{ background: c.color.gradient }"
              >
                <strong class="tt-name">{{ c.name }}</strong>
                <span v-if="c.room" class="tt-room">@{{ c.room }}</span>
                <span v-if="badgeOf(c)" class="tt-badge">{{ badgeOf(c) }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.tt {
  --tt-line: rgba(255, 255, 255, 0.72);
  position: relative;
  margin-top: 4px;
  padding: 0 4px 16px 0;
  overflow: hidden;
  background: linear-gradient(180deg, #f3f1fb 0%, #e9ecfa 36%, #e7eefb 100%);
  touch-action: pan-y;
  user-select: none;
  -webkit-user-select: none;
}

.tt-drag {
  will-change: transform;
}

.tt-inner.enter-right {
  animation: tt-enter-right 0.26s ease;
}

.tt-inner.enter-left {
  animation: tt-enter-left 0.26s ease;
}

@keyframes tt-enter-right {
  from {
    opacity: 0.35;
    transform: translate3d(26px, 0, 0);
  }
  to {
    opacity: 1;
    transform: translate3d(0, 0, 0);
  }
}

@keyframes tt-enter-left {
  from {
    opacity: 0.35;
    transform: translate3d(-26px, 0, 0);
  }
  to {
    opacity: 1;
    transform: translate3d(0, 0, 0);
  }
}

.tt-head {
  display: flex;
  align-items: stretch;
  padding: 6px 0 8px;
}

.tt-month {
  width: 42px;
  flex: none;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding-left: 6px;
  color: #1f2430;
}

.tt-month strong {
  font-size: 15px;
  font-weight: 700;
  line-height: 1.1;
}

.tt-month span {
  font-size: 10px;
  font-weight: 500;
  color: #5c6478;
  line-height: 1.2;
}

.tt-day-head {
  flex: 1;
  min-width: 0;
  text-align: center;
}

.tt-day-head .wd {
  display: block;
  font-size: 12.5px;
  font-weight: 500;
  line-height: 1.35;
  color: #4b5468;
}

.tt-day-head small {
  display: block;
  margin-top: 2px;
  font-size: 11.5px;
  font-weight: 500;
  line-height: 1.2;
  color: #7b8398;
}

.tt-day-head.today .wd,
.tt-day-head.today small {
  color: var(--primary);
  font-weight: 700;
}

.tt-body {
  display: flex;
  align-items: stretch;
}

.tt-axis {
  width: 42px;
  flex: none;
  padding-left: 8px;
  box-sizing: border-box;
}

.tt-axis-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  padding-top: 5px;
  border-top: 1px solid var(--tt-line);
  box-sizing: border-box;
}

.tt-axis-cell strong {
  font-size: 14px;
  font-weight: 700;
  line-height: 1.1;
  color: #1f2430;
}

.tt-axis-cell span {
  margin-top: 1px;
  font-size: 7.8px;
  line-height: 1.35;
  letter-spacing: -0.2px;
  color: #7b8398;
}

.tt-col {
  flex: 1;
  min-width: 0;
  position: relative;
}

.tt-bg-cell {
  border-top: 1px solid var(--tt-line);
  border-left: 1px solid var(--tt-line);
  box-sizing: border-box;
}

.tt-col:last-child .tt-bg-cell {
  border-right: 1px solid var(--tt-line);
}

.tt-col .tt-bg-cell:last-child {
  border-bottom: 1px solid var(--tt-line);
}

.tt-course-wrap {
  position: absolute;
  z-index: 1;
  padding: 2.5px 3px;
  box-sizing: border-box;
}

.tt-course {
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 6px 5px 5px 6px;
  border-radius: 10px;
  overflow: hidden;
  color: #fff;
  box-shadow: 0 4px 10px rgba(70, 90, 160, 0.14);
}

.tt-name {
  display: -webkit-box;
  -webkit-line-clamp: 5;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 11.5px;
  font-weight: 700;
  line-height: 1.34;
  word-break: normal;
  overflow-wrap: anywhere;
}

.tt-room {
  display: -webkit-box;
  -webkit-line-clamp: 4;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 10px;
  font-weight: 500;
  line-height: 1.32;
  color: rgba(255, 255, 255, 0.94);
  word-break: normal;
  overflow-wrap: anywhere;
}

.tt-badge {
  align-self: center;
  margin-top: auto;
  padding: 1px 6px;
  border-radius: 6px;
  background: rgba(255, 255, 255, 0.26);
  color: #fff;
  font-size: 9px;
  font-weight: 500;
  line-height: 1.5;
  white-space: nowrap;
}

.tt-course.inactive {
  opacity: 0.5;
  box-shadow: none;
}

.tt-course.inactive .tt-name {
  font-weight: 600;
}
</style>