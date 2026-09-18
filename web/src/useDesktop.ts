import { onBeforeUnmount, onMounted, ref } from 'vue';

// 데스크톱(≥1024px) 여부 — 레이아웃 분기·상세 오프캔바스 판단에 공용 사용
export function useDesktop() {
  const isDesktop = ref(false);
  const mq = typeof window !== 'undefined' && typeof window.matchMedia === 'function'
    ? window.matchMedia('(min-width: 1024px)')
    : null;
  const onChange = (e: MediaQueryListEvent) => { isDesktop.value = e.matches; };

  onMounted(() => {
    if (!mq) return;
    isDesktop.value = mq.matches;
    mq.addEventListener('change', onChange);
  });
  onBeforeUnmount(() => mq?.removeEventListener('change', onChange));

  return isDesktop;
}
