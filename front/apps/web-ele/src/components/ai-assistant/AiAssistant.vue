<script lang="ts" setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';

import {
  ArrowDown,
  ArrowUp,
  BookOpenText,
  ChevronDown,
  CircleCheckBig,
  CircleX,
  ClipboardList,
  ExternalLink,
  Maximize,
  Minimize,
  Square,
  Trash2,
  X,
} from '@vben/icons';
import { useVbenModal } from '@vben/common-ui';

import { $t } from '#/locales';

import { useAiChat, type AiChatMessage } from './use-ai-chat';
import MarkdownContent from './MarkdownContent.vue';
import ThinkingPanel from './ThinkingPanel.vue';
import PlanCard from './PlanCard.vue';
import CitationDocPreview from './CitationDocPreview.vue';
import { formatCardArgs } from './tool-labels';

// 溯源卡片「查看原文」弹窗（docId+seq 定位到引用块）
const [DocPreviewModal, docPreviewApi] = useVbenModal({
  connectedComponent: CitationDocPreview,
});

function openDocPreview(docId: number, seq: number) {
  docPreviewApi.setData({ docId, seq }).open();
}

const {
  messages,
  loading,
  send,
  stop,
  clear,
  confirmCard,
  cancelCard,
  confirmPlan,
  cancelPlan,
  confirmDangerStep,
  cancelDangerStep,
} = useAiChat();

const open = ref(false);
const inputText = ref('');
const scrollRef = ref<HTMLElement>();

/**
 * 空白助手消息不渲染：查询工具轮（search_knowledge / activate_skill 等）经
 * history 对账产生的纯 tool_calls 消息（无正文、无卡片），仅用于协议回放，
 * 渲染出来就是只有头像的空泡。流式/思考中/含卡片或计划的气泡始终保留。
 */
function isBlankAssistant(msg: AiChatMessage): boolean {
  return (
    msg.role === 'assistant' &&
    !msg.content &&
    !msg.reasoning &&
    !msg.isError &&
    !msg.streaming &&
    !msg.thinking &&
    (msg.cards?.length ?? 0) === 0 &&
    (msg.planCards?.length ?? 0) === 0 &&
    (msg.citations?.length ?? 0) === 0
  );
}

/** 溯源卡片的展开状态 key（msgId#idx），跨重渲染保持展开态 */
const expandedCitations = ref(new Set<string>());
function toggleCitation(msgId: number, idx: number) {
  const key = `${msgId}#${idx}`;
  if (expandedCitations.value.has(key)) {
    expandedCitations.value.delete(key);
  } else {
    expandedCitations.value.add(key);
  }
  expandedCitations.value = new Set(expandedCitations.value);
}

/** 思考面板展开态切换：写显式状态覆盖默认（思考中展开/结束收起），随消息持久化 */
function toggleThinking(msg: AiChatMessage) {
  msg.thinkExpanded = !(msg.thinkExpanded ?? msg.thinking);
}

// 计时驱动：loading 期间每秒刷新一次，驱动「已处理 Ns」更新
const now = ref(Date.now());
let timer: ReturnType<typeof setInterval> | null = null;
watch(
  loading,
  (v) => {
    if (v) {
      now.value = Date.now();
      timer = setInterval(() => {
        now.value = Date.now();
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
  if (resizeObserver) {
    resizeObserver.disconnect();
    resizeObserver = null;
  }
});

function formatElapsed(start?: number): string {
  if (!start) return '';
  const sec = Math.max(0, Math.floor((now.value - start) / 1000));
  if (sec < 60) return `${sec}s`;
  const m = Math.floor(sec / 60);
  const s = sec % 60;
  return `${m}m ${s}s`;
}

const suggestions = computed(() => [
  $t('ai.chat.suggestionDepartments'),
  $t('ai.chat.suggestionCreateRole'),
  $t('ai.chat.suggestionUsers'),
]);

function toggle() {
  open.value = !open.value;
  if (open.value) {
    void nextTick(scrollToBottom);
  }
}

// ===== 对话层定位：默认按悬浮球锚点排布（球固定右下角），可被用户拖走 =====
const PANEL_W = 440;
const PANEL_GAP = 12;
const FAB_SIZE = 56;
const FAB_MARGIN = 24;
/** 面板默认最大高度（也是可缩小的下限：默认尺寸即最小） */
function defaultPanelHeight(): number {
  return Math.min(640, Math.round(window.innerHeight * 0.82));
}
type PanelSide = 'left' | 'right' | 'top' | 'bottom';
const panelPos = ref({ x: 0, y: 0 });
const panelSide = ref<PanelSide>('left');
/** 面板尺寸：w 最小 440（拖边只能放大），h 为 null 时高度自适应上限 */
const panelSize = ref<{ h: null | number; w: number }>({ h: null, w: PANEL_W });
const panelRef = ref<HTMLElement>();
const fabRef = ref<HTMLElement>();
/** 用户手动拖动过面板后位置记忆：重新打开不再自动重排，仅做视口收拢 */
let positionSet = false;

function layoutPanel() {
  const vw = window.innerWidth;
  const vh = window.innerHeight;
  const w = panelSize.value.w;
  // 面板实际高度随内容变化，未设定时按最大值（默认高度）保守估算
  const ph = panelSize.value.h ?? defaultPanelHeight();
  // 以悬浮球中心为定位锚点
  const fr = fabRef.value?.getBoundingClientRect();
  const fx =
    (fr?.left ?? vw - FAB_MARGIN - FAB_SIZE) + (fr?.width ?? FAB_SIZE) / 2;
  const fy =
    (fr?.top ?? vh - FAB_MARGIN - FAB_SIZE) + (fr?.height ?? FAB_SIZE) / 2;
  let x = fx - PANEL_GAP - w;
  let y = fy + FAB_SIZE / 2 - ph / 2;
  let side: PanelSide = 'left';
  // 左侧放不下 → 右侧
  if (x < 0) {
    x = fx + FAB_SIZE + PANEL_GAP;
    side = 'right';
  }
  // 左右都放不下 → 上方够则上，否则下
  if ((side === 'left' && x < 0) || (side === 'right' && x + w > vw)) {
    x = Math.min(Math.max(fx + FAB_SIZE / 2 - w / 2, 8), vw - w - 8);
    if (fy - PANEL_GAP - ph >= 8) {
      y = fy - PANEL_GAP - ph;
      side = 'top';
    } else {
      y = fy + FAB_SIZE + PANEL_GAP;
      side = 'bottom';
    }
  }
  y = Math.min(Math.max(y, 8), vh - ph - 8);
  panelPos.value = { x, y };
  panelSide.value = side;
}

/** 把面板位置收拢回视口内（窗口缩放/退出全屏/重开时兜底） */
function clampPanelPos() {
  const h = panelRef.value?.getBoundingClientRect().height ?? defaultPanelHeight();
  panelPos.value.x = Math.min(
    Math.max(panelPos.value.x, 8),
    window.innerWidth - panelSize.value.w - 8,
  );
  panelPos.value.y = Math.min(
    Math.max(panelPos.value.y, 8),
    window.innerHeight - h - 8,
  );
}

// ===== 全屏：铺满内容层（#__vben_main_content，天然排除侧边栏/头部/标签页） =====
// 与 @vben-core/shared/constants ELEMENT_ID_MAIN_CONTENT 保持一致（稳定 DOM 契约）
const MAIN_CONTENT_ID = '__vben_main_content';
const fullscreen = ref(false);
const fsRect = ref<null | { height: number; left: number; top: number; width: number }>(
  null,
);
let resizeObserver: null | ResizeObserver = null;

function syncFullscreenRect() {
  const el = document.getElementById(MAIN_CONTENT_ID);
  if (!el) return;
  const r = el.getBoundingClientRect();
  fsRect.value = { height: r.height, left: r.left, top: r.top, width: r.width };
}

function toggleFullscreen() {
  if (!fullscreen.value) {
    syncFullscreenRect();
    fullscreen.value = true;
    // 跟随窗口/侧边栏折叠等内容层尺寸变化（窗口缩放时 RO 亦会触发）
    resizeObserver = new ResizeObserver(() => syncFullscreenRect());
    const el = document.getElementById(MAIN_CONTENT_ID);
    if (el) resizeObserver.observe(el);
  } else {
    fullscreen.value = false;
    resizeObserver?.disconnect();
    resizeObserver = null;
    clampPanelPos();
  }
}

/** 面板样式：全屏铺内容层；否则悬浮定位 + 自定义尺寸（h 未设时高度自适应） */
const panelStyle = computed(() => {
  if (fullscreen.value && fsRect.value) {
    return {
      height: `${fsRect.value.height}px`,
      left: `${fsRect.value.left}px`,
      maxHeight: 'none',
      top: `${fsRect.value.top}px`,
      transformOrigin: 'center center',
      width: `${fsRect.value.width}px`,
    };
  }
  const style: Record<string, string> = {
    left: `${panelPos.value.x}px`,
    top: `${panelPos.value.y}px`,
    transformOrigin:
      panelSide.value === 'right'
        ? 'left center'
        : panelSide.value === 'left'
          ? 'right center'
          : panelSide.value === 'top'
            ? 'center bottom'
            : 'center top',
    width: `${panelSize.value.w}px`,
  };
  if (panelSize.value.h !== null) {
    style.height = `${panelSize.value.h}px`;
    style.maxHeight = 'none';
  }
  return style;
});

// ===== 拖边缩放：左/右/顶缘调尺寸（被拖缘跟随鼠标、对侧固定），下缘调高 =====
function startResize(
  e: MouseEvent,
  edge: 'bottom' | 'left' | 'right' | 'top',
) {
  if (fullscreen.value) return;
  e.preventDefault();
  const startX = e.clientX;
  const startY = e.clientY;
  const startW = panelSize.value.w;
  const startH =
    panelRef.value?.getBoundingClientRect().height ?? defaultPanelHeight();
  const startLeft = panelPos.value.x;
  const startTop = panelPos.value.y;
  const minH = defaultPanelHeight();
  const onMove = (ev: MouseEvent) => {
    const dx = ev.clientX - startX;
    const dy = ev.clientY - startY;
    if (edge === 'right') {
      const w = Math.min(
        Math.max(startW + dx, PANEL_W),
        window.innerWidth - panelPos.value.x - 8,
      );
      panelSize.value.w = w;
    } else if (edge === 'left') {
      // 左缘跟随鼠标，右缘保持不动；不越过左边界
      const w = Math.min(
        Math.max(startW - dx, PANEL_W),
        startLeft + startW - 8,
      );
      panelSize.value.w = w;
      panelPos.value.x = startLeft + (startW - w);
    } else if (edge === 'top') {
      // 顶缘跟随鼠标，底缘保持不动；不越过上边界
      const h = Math.min(Math.max(startH - dy, minH), startTop + startH - 8);
      panelSize.value.h = h;
      panelPos.value.y = startTop + (startH - h);
    } else {
      panelSize.value.h = Math.min(
        Math.max(startH + dy, minH),
        window.innerHeight - panelPos.value.y - 8,
      );
    }
  };
  const onUp = () => {
    window.removeEventListener('mousemove', onMove);
    window.removeEventListener('mouseup', onUp);
  };
  window.addEventListener('mousemove', onMove);
  window.addEventListener('mouseup', onUp);
}

/** 按住面板头部空白处拖动位置；松开定位并记忆，此后重开不再自动重排 */
function startPanelDrag(e: MouseEvent) {
  if (fullscreen.value) return;
  // 头部上的按钮（清空/全屏/关闭）不触发拖动
  if ((e.target as HTMLElement).closest('button')) return;
  e.preventDefault();
  const startX = e.clientX;
  const startY = e.clientY;
  const startPos = { ...panelPos.value };
  const panelH = () =>
    panelRef.value?.getBoundingClientRect().height ?? defaultPanelHeight();
  const onMove = (ev: MouseEvent) => {
    panelPos.value = {
      x: Math.min(
        Math.max(startPos.x + (ev.clientX - startX), 8),
        window.innerWidth - panelSize.value.w - 8,
      ),
      y: Math.min(
        Math.max(startPos.y + (ev.clientY - startY), 8),
        window.innerHeight - panelH() - 8,
      ),
    };
  };
  const onUp = () => {
    positionSet = true;
    window.removeEventListener('mousemove', onMove);
    window.removeEventListener('mouseup', onUp);
  };
  window.addEventListener('mousemove', onMove);
  window.addEventListener('mouseup', onUp);
}

watch(open, (v) => {
  if (v) {
    // 拖动过则保留用户位置，否则按悬浮球锚点自动排布
    if (positionSet) {
      clampPanelPos();
    } else {
      layoutPanel();
    }
  } else if (fullscreen.value) {
    // 关闭面板时退出全屏态，下次打开恢复常规悬浮尺寸
    toggleFullscreen();
  }
});

// 窗口缩放时面板保持在视口内
function onWindowResize() {
  if (open.value && !fullscreen.value) {
    if (positionSet) {
      clampPanelPos();
    } else {
      layoutPanel();
    }
  }
}
window.addEventListener('resize', onWindowResize);
onBeforeUnmount(() => {
  window.removeEventListener('resize', onWindowResize);
});

function handleSend() {
  const text = inputText.value.trim();
  if (!text || loading.value) return;
  inputText.value = '';
  // 发起后立即滚底展示新消息与思考中气泡（不等上游响应与整条流结束）
  void send(text).catch(() => {});
  void nextTick(() => scrollToBottom(true));
}

function handleSuggestion(text: string) {
  if (loading.value) return;
  inputText.value = '';
  void send(text).catch(() => {});
  void nextTick(() => scrollToBottom(true));
}

function handleKeydown(event: KeyboardEvent) {
  if (event.key === 'Enter' && !event.shiftKey) {
    event.preventDefault();
    handleSend();
  }
}

/** 用户视口是否在消息区底部附近（跟随阈值内） */
function isNearBottom(): boolean {
  const el = scrollRef.value;
  if (!el) return false;
  return el.scrollHeight - el.scrollTop - el.clientHeight < FOLLOW_THRESHOLD;
}

/** 视口是否贴底（驱动「回到底部」按钮显隐，随滚动事件实时维护） */
const atBottom = ref(true);

function onBodyScroll() {
  atBottom.value = isNearBottom();
}

function scrollToBottom(force = false) {
  const el = scrollRef.value;
  // 非强制滚动仅在底部附近跟随：用户上翻阅读时不被拉回，滚回底部自动恢复
  if (el && (force || isNearBottom())) {
    el.scrollTop = el.scrollHeight;
    atBottom.value = true;
  }
}

// 跟随阈值：距底部 60px 内视为「正在看最新」
const FOLLOW_THRESHOLD = 60;

// 消息/流式内容变化时按跟随判定滚动
watch(messages, () => void nextTick(scrollToBottom), { deep: true });
</script>

<template>
  <!-- 悬浮入口按钮：点击弹出/隐藏对话层（固定右下角，不可拖动） -->
  <div
    ref="fabRef"
    class="ai-fab"
    :class="{ active: open }"
    role="button"
    tabindex="0"
    :aria-label="open ? $t('ai.chat.closeAria') : $t('ai.chat.openAria')"
    @click="toggle"
    @keydown.enter="toggle"
  >
    <img
      src="/logo.png"
      :alt="$t('ai.chat.title')"
      class="ai-fab__img"
      draggable="false"
    />
    <span v-if="loading" class="ai-fab__dot" />
  </div>

  <!-- 聊天面板：定位跟随悬浮球（默认左侧，空间不足换右/上/下）；支持拖边缩放与全屏 -->
  <Transition name="ai-slide">
    <section
      v-if="open"
      ref="panelRef"
      class="ai-panel"
      :class="{ 'is-fullscreen': fullscreen }"
      :style="panelStyle"
    >
      <!-- 拖边缩放把手（贴内缘，面板 overflow:hidden 内生效） -->
      <div
        v-if="!fullscreen"
        class="ai-resizer ai-resizer--left"
        @mousedown.prevent="startResize($event, 'left')"
      ></div>
      <div
        v-if="!fullscreen"
        class="ai-resizer ai-resizer--right"
        @mousedown.prevent="startResize($event, 'right')"
      ></div>
      <div
        v-if="!fullscreen"
        class="ai-resizer ai-resizer--top"
        @mousedown.prevent="startResize($event, 'top')"
      ></div>
      <div
        v-if="!fullscreen"
        class="ai-resizer ai-resizer--bottom"
        @mousedown.prevent="startResize($event, 'bottom')"
      ></div>

      <!-- 标题栏 -->
      <!-- 头部：按住空白处可拖动面板位置，松开定位 -->
      <header class="ai-panel__header" @mousedown="startPanelDrag">
        <div class="ai-panel__title">
          <img src="/logo.png" alt="" class="ai-panel__logo" />
          <span>{{ $t('ai.chat.title') }}</span>
        </div>
        <div class="ai-panel__actions">
          <button
            class="ai-icon-btn"
            :title="$t('ai.chat.clearSession')"
            :disabled="loading"
            @click="clear"
          >
            <Trash2 :size="18" />
          </button>
          <button
            class="ai-icon-btn"
            :title="fullscreen ? $t('ai.chat.exitFullscreen') : $t('ai.chat.fullscreen')"
            @click="toggleFullscreen"
          >
            <Minimize v-if="fullscreen" :size="18" />
            <Maximize v-else :size="18" />
          </button>
          <button class="ai-icon-btn" :title="$t('ai.chat.close')" @click="toggle">
            <X :size="18" />
          </button>
        </div>
      </header>

      <!-- 消息区：外层相对定位，承载「回到底部」悬浮按钮 -->
      <div class="ai-panel__main">
        <div ref="scrollRef" class="ai-panel__body" @scroll="onBodyScroll">
        <!-- 空状态 -->
        <div v-if="messages.length === 0" class="ai-empty">
          <div class="ai-empty__avatar">
            <img src="/logo.png" alt="" />
          </div>
          <p class="ai-empty__welcome">{{ $t('ai.chat.welcome') }}</p>
          <div class="ai-empty__chips">
            <button
              v-for="s in suggestions"
              :key="s"
              class="ai-chip"
              :disabled="loading"
              @click="handleSuggestion(s)"
            >
              {{ s }}
            </button>
          </div>
        </div>

        <!-- 消息列表 -->
        <template v-for="msg in messages" :key="msg.id">
          <!-- tool 消息不渲染气泡 -->
          <div v-if="msg.role === 'user'" class="ai-row ai-row--user">
            <div class="ai-bubble ai-bubble--user">{{ msg.content }}</div>
          </div>

          <div
            v-else-if="msg.role === 'assistant' && !isBlankAssistant(msg)"
            class="ai-row ai-row--bot"
          >
            <img src="/logo.png" alt="" class="ai-avatar" />
            <div class="ai-msg" :class="{ 'is-error': msg.isError }">
              <!-- 等待首片段的加载指示（尚无思考文本时，非思考模型同样适用） -->
              <div v-if="msg.thinking && !msg.reasoning" class="ai-thinking">
                <span class="ai-thinking__dots">
                  <i /><i /><i />
                </span>
                <span class="ai-thinking__label">{{ $t('ai.chat.thinking') }}</span>
                <span class="ai-thinking__elapsed" v-if="formatElapsed(msg.thinkingStart)">
                  · {{ formatElapsed(msg.thinkingStart) }}
                </span>
              </div>

              <!-- 思考过程面板：思考中流式展开，正文开始自动收起，可回看 -->
              <ThinkingPanel
                v-if="msg.reasoning"
                :active="!!msg.thinking"
                :reasoning="msg.reasoning"
                :think-ms="msg.thinkMs"
                :thinking-start="msg.thinkingStart"
                :expanded="msg.thinkExpanded"
                @toggle="toggleThinking(msg)"
              />

              <MarkdownContent
                v-if="msg.content"
                :content="msg.content"
                :streaming="msg.streaming"
              />

              <!-- 知识库引用溯源卡片（citations 事件，按 docId+seq 去重后挂载） -->
              <div v-if="msg.citations?.length" class="ai-cite-list">
                <div
                  v-for="(cite, ci) in msg.citations"
                  :key="`${msg.id}-cite-${ci}`"
                  class="ai-cite"
                  @click="toggleCitation(msg.id, ci)"
                >
                  <div class="ai-cite__head">
                    <BookOpenText :size="13" class="ai-cite__icon" />
                    <span class="ai-cite__doc">{{ cite.docName }}</span>
                    <span class="ai-cite__meta">#{{ cite.seq }} · {{ cite.score.toFixed(4) }}</span>
                    <ChevronDown
                      :size="12"
                      class="ai-cite__arrow"
                      :class="{ 'is-open': expandedCitations.has(`${msg.id}#${ci}`) }"
                    />
                  </div>
                  <div v-if="expandedCitations.has(`${msg.id}#${ci}`)" class="ai-cite__content">
                    {{ cite.content }}
                    <!-- 存量消息无 docId（0）时隐藏入口，不提供跳转 -->
                    <button
                      v-if="cite.docId > 0"
                      class="ai-cite__jump"
                      type="button"
                      @click.stop="openDocPreview(cite.docId, cite.seq)"
                    >
                      {{ $t('ai.citation.viewSource') }}
                      <ExternalLink :size="11" />
                    </button>
                  </div>
                </div>
              </div>

              <!-- 计划卡（多步任务） -->
              <PlanCard
                v-for="plan in msg.planCards"
                :key="plan.toolCallId"
                :plan="plan"
                @confirm="confirmPlan(plan)"
                @cancel="cancelPlan(plan)"
                @danger-confirm="confirmDangerStep(plan)"
                @danger-cancel="cancelDangerStep(plan)"
              />

              <!-- 确认卡片 -->
              <div v-for="card in msg.cards" :key="card.toolCallId" class="ai-card">
                <div class="ai-card__title">
                  <span class="ai-card__title-icon">
                    <ClipboardList :size="14" />
                  </span>
                  <span>{{ card.title }}</span>
                </div>
                <table class="ai-card__table">
                  <tbody>
                    <tr
                      v-for="[label, value] in formatCardArgs(card.toolName, card.args)"
                      :key="label"
                    >
                      <td class="ai-card__label">{{ label }}</td>
                      <td class="ai-card__value">{{ value }}</td>
                    </tr>
                  </tbody>
                </table>

                <!-- 状态展示 -->
                <div v-if="card.status === 'pending'" class="ai-card__actions">
                  <button class="ai-card__btn ai-card__btn--primary" @click="confirmCard(card)">
                    {{ $t('ai.card.confirmExecute') }}
                  </button>
                  <button class="ai-card__btn" @click="cancelCard(card)">
                    {{ $t('ai.card.cancel') }}
                  </button>
                </div>

                <div v-else-if="card.status === 'executing'" class="ai-card__status">
                  <span class="ai-spinner" /> {{ $t('ai.card.executing') }}
                </div>

                <div v-else-if="card.status === 'done'" class="ai-card__status ai-card__status--ok">
                  <CircleCheckBig :size="14" /> {{ card.summary }}
                </div>

                <div v-else-if="card.status === 'cancelled'" class="ai-card__status">
                  {{ $t('ai.card.cancelled') }}
                </div>

                <div
                  v-else-if="card.status === 'error'"
                  class="ai-card__status ai-card__status--err"
                >
                  <CircleX :size="14" /> {{ card.errorMsg }}
                </div>
              </div>

              <!-- 流式光标 -->
              <span v-if="msg.streaming && !msg.thinking" class="ai-cursor" />
            </div>
          </div>
        </template>
        </div>

        <!-- 回到底部：视口离底时出现，点击强制滚底并恢复跟随 -->
        <button
          v-if="!atBottom && messages.length > 0"
          class="ai-jump"
          type="button"
          :title="$t('ai.chat.scrollToBottom')"
          @click="scrollToBottom(true)"
        >
          <ArrowDown :size="16" />
        </button>
      </div>

      <!-- 输入区 -->
      <footer class="ai-panel__footer">
        <textarea
          v-model="inputText"
          class="ai-input"
          :placeholder="$t('ai.chat.placeholder')"
          rows="1"
          :disabled="loading"
          @keydown="handleKeydown"
        />
        <div class="ai-panel__send">
          <button
            v-if="loading"
            class="ai-send ai-send--stop"
            :title="$t('ai.chat.stop')"
            @click="stop"
          >
            <Square :size="18" />
          </button>
          <button
            v-else
            class="ai-send"
            :title="$t('ai.chat.send')"
            :disabled="!inputText.trim()"
            @click="handleSend"
          >
            <ArrowUp :size="18" />
          </button>
        </div>
      </footer>
    </section>
  </Transition>

  <!-- 溯源卡片「查看原文」预览弹窗（挂对话层外，独立于面板生命周期） -->
  <DocPreviewModal />
</template>

<style scoped>
.ai-fab {
  position: fixed;
  right: 24px;
  bottom: 24px;
  width: 56px;
  height: 56px;
  border-radius: 50%;
  cursor: pointer;
  z-index: 9999;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #6366f1 0%, #8b5cf6 100%);
  box-shadow: 0 4px 16px rgb(99 102 241 / 40%);
  user-select: none;
  transition:
    transform 0.25s ease,
    box-shadow 0.2s;
}
.ai-fab:hover {
  box-shadow: 0 6px 20px rgb(99 102 241 / 50%);
}
.ai-fab.active {
  transform: scale(0.9);
}
.ai-fab__img {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  object-fit: cover;
}
.ai-fab__dot {
  position: absolute;
  top: 2px;
  right: 2px;
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: #f56c6c;
  animation: ai-breathe 1.5s ease-in-out infinite;
}
@keyframes ai-breathe {
  0%,
  100% {
    opacity: 1;
    transform: scale(1);
  }
  50% {
    opacity: 0.6;
    transform: scale(0.8);
  }
}

.ai-panel {
  position: fixed;
  width: 440px;
  max-height: min(640px, 82vh);
  display: flex;
  flex-direction: column;
  z-index: 9999;
  border-radius: 16px;
  overflow: hidden;
  background: var(--el-bg-color, #fff);
  border: 1px solid var(--el-border-color-light, #e4e7ed);
  box-shadow: 0 12px 40px rgb(0 0 0 / 18%);
}
/* 全屏铺内容层：去圆角与边框阴影 */
.ai-panel.is-fullscreen {
  border-radius: 0;
  border: none;
  box-shadow: none;
}

/* 拖边缩放把手：贴面板内缘的透明热区 */
.ai-resizer {
  position: absolute;
  z-index: 30;
}
.ai-resizer--left {
  top: 0;
  bottom: 0;
  left: 0;
  width: 5px;
  cursor: ew-resize;
}
.ai-resizer--right {
  top: 0;
  bottom: 0;
  right: 0;
  width: 5px;
  cursor: ew-resize;
}
.ai-resizer--top {
  left: 0;
  right: 0;
  top: 0;
  height: 5px;
  cursor: ns-resize;
}
.ai-resizer--bottom {
  left: 0;
  right: 0;
  bottom: 0;
  height: 5px;
  cursor: ns-resize;
}

/* 标题栏 */
.ai-panel__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 16px;
  background: linear-gradient(135deg, #6366f1 0%, #8b5cf6 100%);
  color: #fff;
  flex-shrink: 0;
}
/* 非全屏时头部空白处可按住拖动面板 */
.ai-panel:not(.is-fullscreen) .ai-panel__header {
  cursor: move;
}
.ai-panel__title {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 15px;
  font-weight: 600;
}
.ai-panel__logo {
  width: 26px;
  height: 26px;
  border-radius: 50%;
}
.ai-panel__actions {
  display: flex;
  gap: 4px;
}
.ai-icon-btn {
  width: 32px;
  height: 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: transparent;
  color: rgb(255 255 255 / 85%);
  border: none;
  border-radius: 8px;
  cursor: pointer;
  transition:
    background 0.2s,
    color 0.2s;
}
.ai-icon-btn:hover {
  background: rgb(255 255 255 / 18%);
  color: #fff;
}
.ai-icon-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

/* 消息区 */
.ai-panel__body {
  flex: 1;
  overflow-y: auto;
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  background: var(--el-bg-color, #fff);
}
.ai-panel__body::-webkit-scrollbar {
  width: 5px;
}
.ai-panel__body::-webkit-scrollbar-thumb {
  background: var(--el-border-color, #c0c4cc);
  border-radius: 3px;
}

/* 空状态 */
.ai-empty {
  text-align: center;
  padding: 16px 8px 8px;
}
.ai-empty__avatar {
  width: 56px;
  height: 56px;
  margin: 0 auto 14px;
  border-radius: 50%;
  overflow: hidden;
  background: linear-gradient(135deg, #6366f1 0%, #8b5cf6 100%);
  padding: 4px;
}
.ai-empty__avatar img {
  width: 100%;
  height: 100%;
  border-radius: 50%;
  object-fit: cover;
}
.ai-empty__welcome {
  color: var(--el-text-color-regular, #606266);
  font-size: 14px;
  line-height: 1.6;
  margin-bottom: 18px;
}
.ai-empty__chips {
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: stretch;
}
.ai-chip {
  background: var(--el-bg-color, #fff);
  border: 1px solid var(--el-border-color-light, #e4e7ed);
  border-radius: 10px;
  padding: 10px 14px;
  font-size: 13px;
  cursor: pointer;
  color: var(--el-text-color-primary, #303133);
  text-align: left;
  transition:
    border-color 0.2s,
    background 0.2s,
    transform 0.15s;
}
.ai-chip:hover {
  border-color: #6366f1;
  background: #f5f3ff;
  transform: translateY(-1px);
}
.ai-chip:disabled {
  opacity: 0.5;
  cursor: not-allowed;
  transform: none;
}

/* 消息行 */
.ai-row {
  display: flex;
  gap: 8px;
}
.ai-row--user {
  justify-content: flex-end;
}
.ai-row--bot {
  justify-content: flex-start;
  align-items: flex-start;
}
.ai-avatar {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  flex-shrink: 0;
  object-fit: cover;
}

/* 用户气泡（助手消息无底色：正文直接排在面板底色上，对齐主流对话产品阅读型排版） */
.ai-bubble {
  max-width: 320px;
  padding: 10px 14px;
  border-radius: 14px;
  font-size: 14px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
}
.ai-bubble--user {
  background: linear-gradient(135deg, #6366f1 0%, #8b5cf6 100%);
  color: #fff;
  border-bottom-right-radius: 4px;
  box-shadow: 0 2px 8px rgb(99 102 241 / 25%);
}

/* 助手消息内容区：头像 + 内容平铺，承载思考面板/正文/卡片 */
.ai-msg {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  line-height: 1.65;
  color: var(--el-text-color-primary, #303133);
}
.ai-msg.is-error {
  color: var(--el-color-danger, #f56c6c);
}

/* 消息区容器：相对定位承载「回到底部」悬浮按钮 */
.ai-panel__main {
  position: relative;
  flex: 1;
  display: flex;
  min-height: 0;
}
.ai-jump {
  position: absolute;
  bottom: 12px;
  left: 50%;
  transform: translateX(-50%);
  width: 32px;
  height: 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 1px solid var(--el-border-color-light, #e4e7ed);
  border-radius: 50%;
  background: var(--el-bg-color, #fff);
  color: var(--el-text-color-regular, #606266);
  cursor: pointer;
  box-shadow: 0 4px 12px rgb(0 0 0 / 12%);
  z-index: 10;
  transition:
    transform 0.15s,
    color 0.15s;
}
.ai-jump:hover {
  transform: translateX(-50%) translateY(-2px);
  color: #6366f1;
}

/* 思考中指示器 */
.ai-thinking {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--el-text-color-secondary, #909399);
  font-size: 13px;
}
.ai-thinking__dots {
  display: inline-flex;
  gap: 3px;
}
.ai-thinking__dots i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #8b5cf6;
  display: inline-block;
  animation: ai-dot-bounce 1.3s infinite ease-in-out;
}
.ai-thinking__dots i:nth-child(2) {
  animation-delay: 0.18s;
}
.ai-thinking__dots i:nth-child(3) {
  animation-delay: 0.36s;
}
@keyframes ai-dot-bounce {
  0%,
  80%,
  100% {
    transform: scale(0.6);
    opacity: 0.4;
  }
  40% {
    transform: scale(1);
    opacity: 1;
  }
}
.ai-thinking__label {
  font-weight: 500;
}
.ai-thinking__elapsed {
  color: var(--el-text-color-placeholder, #c0c4cc);
  font-size: 12px;
}

/* 流式光标 */
.ai-cursor {
  display: inline-block;
  width: 6px;
  height: 16px;
  background: #8b5cf6;
  margin-left: 2px;
  animation: ai-blink 1s step-end infinite;
  vertical-align: text-bottom;
  border-radius: 1px;
}
@keyframes ai-blink {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0;
  }
}

/* 工具确认卡片：白底与消息区一致，边框区分层级 */
.ai-card {
  margin-top: 10px;
  border: 1px solid var(--el-border-color-light, #e4e7ed);
  border-radius: 10px;
  overflow: hidden;
  background: var(--el-bg-color, #fff);
}

/* 知识库引用溯源卡片：收起显示文档名/序号/得分，点击展开摘要（纯文本展示防注入） */
.ai-cite-list {
  margin-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.ai-cite {
  border: 1px solid var(--el-border-color-light, #e4e7ed);
  border-radius: 8px;
  background: var(--el-fill-color-light, #f7f8fa);
  cursor: pointer;
}
.ai-cite__head {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 10px;
  font-size: 12px;
  min-width: 0;
}
.ai-cite__icon {
  flex-shrink: 0;
  color: var(--el-text-color-secondary, #909399);
}
.ai-cite__doc {
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ai-cite__meta {
  margin-left: auto;
  color: var(--el-text-color-secondary, #909399);
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
}
.ai-cite__arrow {
  display: inline-flex;
  color: var(--el-text-color-secondary, #909399);
  transition: transform 0.15s;
  flex-shrink: 0;
}
.ai-cite__arrow.is-open {
  transform: rotate(180deg);
}
.ai-cite__content {
  padding: 0 10px 8px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-regular, #606266);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 200px;
  overflow-y: auto;
}
.ai-cite__jump {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: 6px;
  padding: 1px 8px;
  border: 1px solid hsl(var(--primary) / 40%);
  border-radius: 999px;
  font-size: 11px;
  color: hsl(var(--primary));
  background: transparent;
  cursor: pointer;
  transition: background-color 0.15s;
}
.ai-cite__jump:hover {
  background: hsl(var(--primary) / 10%);
}

.ai-card__title {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 12px;
  font-size: 13px;
  font-weight: 600;
  background: var(--el-bg-color, #fff);
  border-bottom: 1px solid var(--el-border-color-lighter, #ebeef5);
}
.ai-card__title-icon {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  color: var(--el-text-color-secondary, #909399);
}
.ai-card__table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}
.ai-card__label {
  padding: 5px 12px;
  color: var(--el-text-color-secondary, #909399);
  white-space: nowrap;
  width: 80px;
  font-weight: 500;
}
.ai-card__value {
  padding: 5px 12px;
  color: var(--el-text-color-primary, #303133);
  word-break: break-all;
}
.ai-card__actions {
  display: flex;
  gap: 8px;
  padding: 10px 12px;
}
.ai-card__btn {
  flex: 1;
  border: 1px solid var(--el-border-color, #dcdfe6);
  background: #fff;
  border-radius: 8px;
  padding: 7px 0;
  font-size: 13px;
  cursor: pointer;
  color: var(--el-text-color-regular, #606266);
  transition:
    background 0.2s,
    border-color 0.2s;
}
.ai-card__btn:hover {
  background: var(--el-fill-color, #f5f7fa);
}
.ai-card__btn--primary {
  background: linear-gradient(135deg, #6366f1 0%, #8b5cf6 100%);
  color: #fff;
  border-color: transparent;
}
.ai-card__btn--primary:hover {
  opacity: 0.9;
  background: linear-gradient(135deg, #6366f1 0%, #8b5cf6 100%);
}
.ai-card__status {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 12px;
  font-size: 13px;
  color: var(--el-text-color-secondary, #909399);
}
.ai-card__status--ok {
  color: var(--el-color-success, #67c23a);
}
.ai-card__status--err {
  color: var(--el-color-danger, #f56c6c);
}
.ai-spinner {
  width: 13px;
  height: 13px;
  border: 2px solid var(--el-border-color, #dcdfe6);
  border-top-color: #8b5cf6;
  border-radius: 50%;
  display: inline-block;
  animation: ai-spin 0.7s linear infinite;
}
@keyframes ai-spin {
  to {
    transform: rotate(360deg);
  }
}

/* 输入区 */
.ai-panel__footer {
  display: flex;
  gap: 8px;
  padding: 12px;
  border-top: 1px solid var(--el-border-color-light, #e4e7ed);
  flex-shrink: 0;
  align-items: flex-end;
  background: var(--el-bg-color, #fff);
}
.ai-input {
  flex: 1;
  border: 1px solid var(--el-border-color, #dcdfe6);
  border-radius: 12px;
  padding: 10px 14px;
  font-size: 14px;
  resize: none;
  outline: none;
  font-family: inherit;
  background: var(--el-fill-color-light, #f7f8fa);
  color: var(--el-text-color-primary, #303133);
  transition:
    border-color 0.2s,
    background 0.2s;
  max-height: 100px;
}
.ai-input:focus {
  border-color: #6366f1;
  background: #fff;
}
.ai-input:disabled {
  opacity: 0.6;
}
.ai-panel__send {
  flex-shrink: 0;
}
.ai-send {
  width: 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: none;
  border-radius: 12px;
  cursor: pointer;
  background: linear-gradient(135deg, #6366f1 0%, #8b5cf6 100%);
  color: #fff;
  transition:
    opacity 0.2s,
    transform 0.15s;
}
.ai-send:hover:not(:disabled) {
  opacity: 0.9;
  transform: translateY(-1px);
}
.ai-send:disabled {
  opacity: 0.4;
  cursor: not-allowed;
  background: var(--el-border-color, #dcdfe6);
}
.ai-send--stop {
  background: var(--el-color-danger, #f56c6c);
}

/* 动画：缩放+渐显，方向感由 transformOrigin 按面板出现侧提供 */
.ai-slide-enter-active,
.ai-slide-leave-active {
  transition:
    transform 0.2s ease,
    opacity 0.2s ease;
}
.ai-slide-enter-from,
.ai-slide-leave-to {
  transform: scale(0.92);
  opacity: 0;
}
</style>
