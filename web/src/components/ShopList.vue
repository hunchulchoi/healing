<script setup lang="ts">
import { useShopsStore } from '../stores/shops';

const store = useShopsStore();
</script>

<template>
  <ul class="shop-list">
    <li
      v-for="s in store.shops"
      :key="s.id"
      class="shop-item"
      :class="{ selected: s.id === store.selectedId }"
      @click="store.select(s.id)"
    >
      <RouterLink :to="`/shops/${s.id}`" class="shop-link" @click.stop>
        <strong>{{ s.name }}</strong>
        <span class="addr">{{ s.road_address || s.address }}</span>
        <span class="phone">{{ s.phone }}</span>
      </RouterLink>
    </li>
    <li v-if="!store.loading && store.shops.length === 0" class="empty">
      선택한 지역에 공개된 샵이 없습니다.
    </li>
  </ul>
</template>

<style scoped>
.shop-list { list-style: none; margin: 0; padding: 0; }
.shop-item { border-bottom: 1px solid #eee; }
.shop-item.selected { background: #eef4ff; }
.shop-link { display: block; padding: 12px 16px; color: inherit; text-decoration: none; }
.addr, .phone { display: block; font-size: 13px; color: #666; }
.empty { padding: 24px; text-align: center; color: #888; }
</style>
