import { onBeforeUnmount, ref, watch } from 'vue';

/**
 * 平滑打字机补间：目标文本单调增长时按帧逐字揭示，积压越大步进越快
 * （约 18 帧内指数追平），体感为主流对话产品的平滑流式而非整块跳变。
 *
 * 返回「已揭示字符数」ref（≤ 目标文本长度）；调用方自行切片渲染。
 * - 流式结束（active 变 false）：立即补齐全量并停止补间
 * - 非流式初始（历史恢复）：直接全量
 * - 目标变短（切换会话等）：同步收敛，不产生倒放
 */
export function useTypewriter(target: () => string, isActive: () => boolean) {
  const shown = ref(target().length);
  let rafId: null | number = null;

  function stop() {
    if (rafId !== null) {
      cancelAnimationFrame(rafId);
      rafId = null;
    }
  }

  function tick() {
    const full = target();
    if (shown.value >= full.length) {
      rafId = null;
      return;
    }
    const backlog = full.length - shown.value;
    const step = Math.max(1, Math.ceil(backlog / 18));
    shown.value = Math.min(full.length, shown.value + step);
    rafId = requestAnimationFrame(tick);
  }

  function start() {
    if (rafId === null && shown.value < target().length) {
      rafId = requestAnimationFrame(tick);
    }
  }

  watch(target, (val) => {
    if (!isActive()) {
      shown.value = val.length;
      stop();
      return;
    }
    if (shown.value > val.length) {
      shown.value = val.length;
    }
    start();
  });

  watch(isActive, (active) => {
    if (active) {
      start();
    } else {
      shown.value = target().length;
      stop();
    }
  });

  onBeforeUnmount(stop);

  return shown;
}
