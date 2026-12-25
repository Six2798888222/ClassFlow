<script setup>
const props = defineProps({
  templates: { type: Array, default: () => [] },
  activeId: { type: String, default: '' },
  timetables: { type: Array, default: () => [] }
})
const emit = defineEmits(['close', 'new', 'edit', 'select'])

function usageCount(id) {
  return (props.timetables || []).filter((t) => t && t.settings && t.settings.timeTableId === id)
    .length
}

function usageText(tpl) {
  if (tpl.id === props.activeId) return '当前课表在用'
  return `${usageCount(tpl.id)}个课表在用`
}

function periodCount(tpl) {
  return Array.isArray(tpl.sectionTimes) ? tpl.sectionTimes.length : 0
}
</script>

<template>
  <div class="ttl-page">
    <header class="ttl-head">
      <button class="ttl-back" aria-label="返回" @click="$emit('close')">
        <svg viewBox="0 0 24 24" width="26" height="26" aria-hidden="true">
          <path
            d="M15 4.5 7.5 12 15 19.5"
            fill="none"
            stroke="currentColor"
            stroke-width="2.3"
            stroke-linecap="round"
            stroke-linejoin="round"
          />
        </svg>
      </button>
      <h2 class="ttl-title">设置时间表</h2>
      <button class="ttl-new" @click="$emit('new')">新建</button>
    </header>

    <div class="ttl-body">
      <button
        v-for="tpl in templates"
        :key="tpl.id"
        class="ttl-card"
        :class="{ active: tpl.id === activeId }"
        @click="$emit('select', tpl.id)"
      >
        <span class="ttl-info">
          <span class="ttl-title-row">
            <span class="ttl-name">{{ tpl.name }}</span>
            <span
              class="ttl-edit"
              role="button"
              aria-label="编辑时间表"
              @click.stop="$emit('edit', tpl.id)"
            >
              <svg viewBox="0 0 24 24" width="21" height="21" aria-hidden="true">
                <path
                  d="M4 20h4l10.2-10.2a2.1 2.1 0 0 0-3-3L5 17v3Z"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                />
                <path
                  d="m13.6 7.8 2.6 2.6"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2"
                  stroke-linecap="round"
                />
              </svg>
            </span>
          </span>
          <span class="ttl-sub">{{ periodCount(tpl) }}节课</span>
          <span class="ttl-sub">{{ usageText(tpl) }}</span>
        </span>

        <span class="ttl-check" :class="{ on: tpl.id === activeId }" aria-hidden="true">
          <svg v-if="tpl.id === activeId" viewBox="0 0 24 24" width="19" height="19">
            <path
              d="m5.5 12.4 4.2 4.2 8.8-9"
              fill="none"
              stroke="#fff"
              stroke-width="2.6"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
        </span>
      </button>
    </div>
  </div>
</template>

<style scoped>
.ttl-page {
  position: fixed;
  inset: 0;
  z-index: 70;
  overflow-y: auto;
  background: #f5f5f7;
  color: #1c1c1e;
  -webkit-overflow-scrolling: touch;
  animation: ttl-in 0.22s ease;
}

@keyframes ttl-in {
  from {
    transform: translateX(26px);
    opacity: 0.5;
  }
  to {
    transform: translateX(0);
    opacity: 1;
  }
}

.ttl-head {
  position: sticky;
  top: 0;
  z-index: 2;
  display: grid;
  grid-template-columns: 44px 1fr auto;
  align-items: center;
  gap: 8px;
  height: 58px;
  padding: 8px 16px 4px;
  background: #f5f5f7;
}

.ttl-back {
  width: 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #1c1c1e;
}

.ttl-back:active {
  opacity: 0.55;
}

.ttl-title {
  margin: 0;
  text-align: center;
  font-size: 19px;
  font-weight: 600;
  color: #1c1c1e;
}

.ttl-new {
  height: 38px;
  padding: 0 16px;
  border-radius: 13px;
  background: #fff;
  color: #f23f5b;
  font-size: 15.5px;
  font-weight: 600;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
}

.ttl-new:active {
  background: #f0f0f3;
}

.ttl-body {
  padding: 6px 16px calc(32px + env(safe-area-inset-bottom, 0px));
}

.ttl-card {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-bottom: 16px;
  padding: 22px 22px 22px 24px;
  border-radius: 24px;
  background: #fff;
  text-align: left;
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.025);
  transition: background 0.12s ease, transform 0.12s ease;
}

.ttl-card:active {
  background: #fafafb;
  transform: scale(0.995);
}

.ttl-info {
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.ttl-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.ttl-name {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  font-size: 19px;
  font-weight: 600;
  color: #1c1c1e;
  line-height: 1.35;
}

.ttl-edit {
  flex: none;
  width: 30px;
  height: 30px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #1c1c1e;
  border-radius: 50%;
}

.ttl-edit:active {
  background: #f0f0f3;
}

.ttl-sub {
  margin-top: 7px;
  font-size: 15px;
  line-height: 1.4;
  color: #8e8e93;
}

.ttl-sub + .ttl-sub {
  margin-top: 3px;
}

.ttl-check {
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  border: 2.5px solid #c7c9d1;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: background 0.15s ease, border-color 0.15s ease;
}

.ttl-check.on {
  background: #f23f5b;
  border-color: #f23f5b;
}
</style>