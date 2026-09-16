<script setup lang="ts">
import { useShopsStore } from '../stores/shops';

const store = useShopsStore();
const emit = defineEmits<{ select: [id: number] }>();

function selectShop(id: number) {
  store.select(id);
  emit('select', id);
}
</script>

<template>
  <ul class="shop-list" aria-live="polite" aria-label="샵 목록">
    <li
      v-for="s in store.shops"
      :key="s.id"
      class="shop-item"
      :class="{ selected: s.id === store.selectedId }"
      :aria-current="s.id === store.selectedId ? 'true' : undefined"
      @click="selectShop(s.id)"
    >
      <RouterLink :to="`/shops/${s.id}`" class="shop-link" @click.stop="selectShop(s.id)"
        @keydown.space.prevent="selectShop(s.id)">
        <strong>{{ s.name }}</strong>
        <span class="addr">{{ s.road_address || s.address }}</span>
        <span class="phone">{{ s.phone }}</span>
      </RouterLink>
    </li>
    <li v-if="store.loading" class="state">
      불러오는 중…
      <p v-if="store.slow" class="slow">네트워크가 느립니다. 잠시만 기다려 주세요.</p>
    </li>
    <li v-else-if="!store.error && store.shops.length === 0" class="state empty">
      <p class="empty-icon" aria-hidden="true">🔍</p>
      <p>선택한 지역에 공개된 샵이 없습니다.</p>
      <p class="hint">다른 동을 선택해 보세요.</p>
      <button v-if="store.dongCode" class="reset-filter" @click="store.setDong(undefined)">
        전체 지역 보기
      </button>
    </li>
  </ul>
</template>

<style scoped>
.shop-list { list-style: none; margin: 0; padding: 0; }
.shop-item { border-top: 1px solid rgba(229, 245, 232, .08); transition: background .4s cubic-bezier(.16, 1, .3, 1); }
.shop-item.selected { background: rgba(100, 166, 122, .14); }
.shop-link { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: 3px 12px; padding: 15px 18px; color: #edf3ed; text-decoration: none; transition: transform .4s cubic-bezier(.16, 1, .3, 1); }
.shop-link:hover { transform: translateX(3px); }.shop-link strong { font-size: 15px; letter-spacing: -.025em; }.shop-link::after { align-self: center; content: '→'; color: #82bb94; font-size: 17px; }
.addr, .phone { display: block; font-size: 12px; color: #9caa9f; }.addr { grid-column: 1; }.phone { grid-column: 1; color: #7faa8c; }
.state { padding: 28px 24px; text-align: center; color: #a8b5aa; }
.empty-icon { font-size: 28px; margin: 0 0 6px; }
.hint { font-size: 12px; color: #839087; margin: 4px 0 0; }.slow { font-size: 12px; color: #e7c880; margin-top: 6px; }
.reset-filter {
  margin-top: 10px; padding: 10px 20px; min-height: 44px; border: 1px solid rgba(211,239,219,.22); border-radius: 999px; background: #5b9a70; color: #fff; font-size: 14px;
}
</style>
