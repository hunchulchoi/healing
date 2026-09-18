<script setup lang="ts">
import { nextTick, ref, watch } from 'vue';
import { useShopsStore } from '../stores/shops';
import { useDesktop } from '../useDesktop';

const store = useShopsStore();
const isDesktop = useDesktop();
const listEl = ref<HTMLElement>();
const emit = defineEmits<{ select: [id: number] }>();

function selectShop(id: number) {
  store.select(id);
  emit('select', id);
}

// 데스크톱에서는 링크 이동 대신 부모의 오프캔바스가 상세를 연다
function onLinkClick(id: number, e: MouseEvent) {
  if (isDesktop.value) e.preventDefault();
  selectShop(id);
}

// 마커 클릭 등 스크롤이 필요한 선택 시 해당 항목으로 이동 (호버 선택은 제외)
watch(() => store.selectedId, async (id) => {
  if (id == null || !store.selectScroll) return;
  await nextTick();
  listEl.value?.querySelector('.shop-item.selected')
    ?.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
});
</script>

<template>
  <ul ref="listEl" class="shop-list" aria-live="polite" aria-label="샵 목록">
    <li
      v-for="s in store.visibleShops"
      :key="s.id"
      class="shop-item"
      :class="{ selected: s.id === store.selectedId }"
      :aria-current="s.id === store.selectedId ? 'true' : undefined"
      @click="selectShop(s.id)"
      @mouseenter="store.select(s.id, false)"
      @mouseleave="store.select(null)"
    >
      <RouterLink :to="`/shops/${s.id}`" class="shop-link" @click.stop="onLinkClick(s.id, $event)"
        @keydown.space.prevent="selectShop(s.id)">
        <img v-if="s.photo" class="thumb" :src="`/photos/${s.photo}`" :alt="`${s.name} 사진`" loading="lazy" />
        <strong>{{ s.name }}</strong>
        <span class="addr">{{ s.road_address || s.address }}</span>
        <span class="phone"><span aria-hidden="true">📞</span> {{ s.phone }}</span>
      </RouterLink>
    </li>
    <li v-if="store.loading" class="state loading-state" aria-label="불러오는 중">
      <div v-for="i in 4" :key="i" class="skel-item" aria-hidden="true">
        <span class="skel-line w60" /><span class="skel-line w80" />
      </div>
      <p class="skel-note">불러오는 중…</p>
      <p v-if="store.slow" class="slow">네트워크가 느립니다. 잠시만 기다려 주세요.</p>
    </li>
    <li v-else-if="!store.error && store.visibleShops.length === 0" class="state empty">
      <p class="empty-icon" aria-hidden="true">🔍</p>
      <template v-if="store.query.trim()">
        <p>검색 결과가 없습니다.</p>
        <p class="hint">다른 검색어나 동을 선택해 보세요.</p>
      </template>
      <template v-else>
        <p>선택한 지역에 공개된 샵이 없습니다.</p>
        <p class="hint">다른 동을 선택해 보세요.</p>
      </template>
      <button v-if="store.dongCode" class="reset-filter" @click="store.setDong(undefined)">
        전체 지역 보기
      </button>
    </li>
  </ul>
</template>

<style scoped>
.shop-list { list-style: none; margin: 0; padding: 0; }
.shop-item { border-top: 1px solid rgba(52, 93, 62, .12); transition: background .4s cubic-bezier(.16, 1, .3, 1); }.shop-item.selected { background: rgba(139, 190, 145, .18); }
.shop-link { display: grid; grid-template-columns: auto minmax(0, 1fr) auto; gap: 2px 10px; padding: 9px 14px; color: #294532; text-decoration: none; transition: transform .4s cubic-bezier(.16, 1, .3, 1); }
.shop-link:not(:has(.thumb)) { grid-template-columns: minmax(0, 1fr) auto; }
.shop-link:hover { transform: translateX(3px); }.shop-link strong { font-size: 15px; letter-spacing: -.025em; }.shop-link::after { align-self: center; content: '→'; color: #4f8d61; font-size: 17px; }
.thumb { grid-column: 1; grid-row: 1 / 4; width: 44px; height: 44px; object-fit: cover; border-radius: 10px; align-self: center; background: rgba(90, 120, 98, .12); }
.addr, .phone { display: block; font-size: 12px; color: #6b7e70; }.addr { grid-column: 2; }.phone { grid-column: 2; color: #548063; }.state { padding: 28px 24px; text-align: center; color: #6d7d71; }
.shop-link:not(:has(.thumb)) .addr, .shop-link:not(:has(.thumb)) .phone { grid-column: 1; }
.empty-icon { font-size: 28px; margin: 0 0 6px; }
.hint { font-size: 12px; color: #839087; margin: 4px 0 0; }.slow { font-size: 12px; color: #e7c880; margin-top: 6px; }
.skel-item { display: grid; gap: 7px; padding: 8px 4px; }
.skel-line {
  display: block; height: 13px; border-radius: 7px;
  background: linear-gradient(90deg, rgba(90, 120, 98, .12) 25%, rgba(90, 120, 98, .26) 50%, rgba(90, 120, 98, .12) 75%);
  background-size: 200% 100%; animation: shimmer 1.4s infinite;
}
.skel-line.w60 { width: 58%; } .skel-line.w80 { width: 82%; height: 10px; }
.skel-note { margin: 8px 0 0; font-size: 12px; }
@keyframes shimmer { to { background-position: -200% 0; } }
@media (prefers-reduced-motion: reduce) { .skel-line { animation: none; } }
.reset-filter {
  margin-top: 10px; padding: 10px 20px; min-height: 44px; border: 1px solid rgba(211,239,219,.22); border-radius: 999px; background: #5b9a70; color: #fff; font-size: 14px;
}
</style>
