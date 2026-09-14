<script setup lang="ts">
import { useShopsStore } from '../stores/shops';

const store = useShopsStore();
</script>

<template>
  <div class="dong-filter" role="group" aria-label="동 필터">
    <button
      :class="{ active: !store.dongCode }"
      :aria-pressed="!store.dongCode"
      @click="store.setDong(undefined)"
    >전체</button>
    <button
      v-for="d in store.dongs"
      :key="d.code"
      :class="{ active: store.dongCode === d.code }"
      :aria-pressed="store.dongCode === d.code"
      @click="store.setDong(d.code)"
    >{{ d.name }}</button>
  </div>
</template>

<style scoped>
.dong-filter { display: flex; gap: 6px; overflow-x: auto; padding: 8px 12px; }
button {
  flex: none; padding: 10px 14px; min-height: 44px;
  border: 1px solid #ddd; border-radius: 20px;
  background: #fff; font-size: 13px;
}
button.active { background: #3B7C5F; color: #fff; border-color: #3B7C5F; }
</style>
