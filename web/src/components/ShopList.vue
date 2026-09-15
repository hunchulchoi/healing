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
.shop-item { border-bottom: 1px solid #eee; }
.shop-item.selected { background: #eef4ff; }
.shop-link { display: block; padding: 12px 16px; color: inherit; text-decoration: none; }
.addr, .phone { display: block; font-size: 13px; color: #767676; }
.state { padding: 24px; text-align: center; color: #767676; }
.empty-icon { font-size: 28px; margin: 0 0 6px; }
.hint { font-size: 12px; color: #767676; margin: 4px 0 0; }
.slow { font-size: 12px; color: #92400e; margin-top: 6px; }
.reset-filter {
  margin-top: 10px; padding: 10px 20px; min-height: 44px;
  border: 1px solid #3B7C5F; border-radius: 6px; background: #fff; color: #3B7C5F; font-size: 14px;
}
</style>
