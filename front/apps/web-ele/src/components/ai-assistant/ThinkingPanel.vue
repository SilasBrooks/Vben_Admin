<script lang="ts" setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue';

import { Brain, ChevronDown } from '@vben/icons';

import { $t } from '#/locales';

import { useTypewriter } from './use-typewriter';

const props = defineProps<{
  /** 思考阶段进行中（尚无正文分片/history/done/stop/error） */
  active: boolean;
  /** 展开态：undefined = 默认（思考中展开、结束收起） */
  expanded?: boolean;
  /** 思考内容累计文本 */
  reasoning: string;
  /** 思考阶段用时毫秒（结束后定格） */
  thinkMs?: number;
  /** 思考起始时间戳（进行中计时基准） */
  thinkingStart?: number;
}>();

const emit = defineEmits<{ toggle: [] }>();

/** 思考文本打字机：进行中平滑逐字揭示，结束立即补齐全量 */
const shown = useTypewriter(
  () => props.reasoning,
  () => props.active,
);
const visibleText = computed(() => props.reasoning.slice(0, shown.value));

/** 进行中每秒刷新计时；结束定格 thinkMs */
const nowMs = ref(Date.now());
let timer: null | ReturnType<typeof setInterval> = null;
watch(
  () => props.active,
  (v) => {
    if (v) {
      nowMs.value = Date.now();
      timer = setInterval(() => {
        nowMs.value = Date.now();
      }, 1000);
    } else if (timer) {
      clearInterval(timer);
      timer = null;
    }
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  if (timer) clearInterval(timer);
});

const elapsedMs = computed(() =>
  props.active
    ? props.thinkingStart
      ? Math.max(0, nowMs.value - props.thinkingStart)
      : 0
    : (props.thinkMs ?? 0),
);

/** 默认展开规则：思考中展开、结束收起；用户点过后以显式状态为准 */
const isOpen = computed(() => props.expanded ?? props.active);

const label = computed(() =>
  props.active
    ? `${$t('ai.chat.thinking')} · ${formatMs(elapsedMs.value)}`
    : $t('ai.chat.thoughtDone', [formatMs(elapsedMs.value)]),
);

function formatMs(ms: number): string {
  const sec = Math.max(0, Math.round(ms / 1000));
  if (sec < 60) return `${sec}s`;
  return `${Math.floor(sec / 60)}m ${sec % 60}s`;
}
</script>

<template>
  <div class="think-panel">
    <button class="think-panel__head" type="button" @click="emit('toggle')">
      <Brain :size="13" class="think-panel__icon" />
      <span class="think-panel__label" :class="{ 'is-shimmer': active }">
        {{ label }}
      </span>
      <ChevronDown
        :size="14"
        class="think-panel__chevron"
        :class="{ 'is-open': isOpen }"
      />
    </button>
    <!-- 思考文本按纯文本转义展示（插值渲染），不套 Markdown，防注入 -->
    <div v-show="isOpen" class="think-panel__body">{{ visibleText }}</div>
  </div>
</template>

<style scoped>
.think-panel {
  border-radius: 10px;
  background: var(--el-fill-color-light, #f5f7fa);
  overflow: hidden;
}
.think-panel__head {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  padding: 7px 10px;
  border: none;
  background: transparent;
  cursor: pointer;
  font-size: 12.5px;
  line-height: 1.4;
  color: var(--el-text-color-secondary, #909399);
  transition: color 0.15s;
}
.think-panel__head:hover {
  color: var(--el-text-color-regular, #606266);
}
.think-panel__icon {
  flex-shrink: 0;
  color: #8b5cf6;
}
.think-panel__label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/* 思考中：渐变流光文字（主流对话产品同款体感） */
.think-panel__label.is-shimmer {
  background: linear-gradient(90deg, #8b5cf6 25%, #c4b5fd 50%, #8b5cf6 75%);
  background-size: 200% 100%;
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
  animation: think-shimmer 1.6s linear infinite;
}
@keyframes think-shimmer {
  to {
    background-position: -200% 0;
  }
}
.think-panel__chevron {
  flex-shrink: 0;
  margin-left: auto;
  transition: transform 0.2s;
}
.think-panel__chevron.is-open {
  transform: rotate(180deg);
}
.think-panel__body {
  margin: 0 10px 8px;
  padding: 6px 10px;
  border-left: 2px solid var(--el-border-color, #dcdfe6);
  font-size: 13px;
  line-height: 1.7;
  color: var(--el-text-color-secondary, #909399);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 220px;
  overflow-y: auto;
}
.think-panel__body::-webkit-scrollbar {
  width: 4px;
}
.think-panel__body::-webkit-scrollbar-thumb {
  background: var(--el-border-color, #c0c4cc);
  border-radius: 2px;
}
</style>
