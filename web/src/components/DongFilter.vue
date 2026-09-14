<script setup lang="ts">
import { useShopsStore } from '../stores/shops';

const store = useShopsStore();
</script>

<template>
  <div class="dong-filter" role="group" aria-label="동 필터">
    <button
      :class="{ active: !store.dongCode }"
      @click="store.setDong(undefined)"
    >전체</button>
    <button
      v-for="d in store.dongs"
      :key="d.code"
      :class="{ active: store.dongCode === d.code }"
      @click="store.setDong(d.code)"
    >{{ d.name }}</button>
  </div>
</template>

<style scoped>
.dong-filter { display: flex; gap: 6px; overflow-x: auto; padding: 8px 12px; }
button {
  flex: none; padding: 6px 12px; border: 1px solid #ddd; border-radius: 16px;
  background: #fff; font-size: 13px;
}
button.active { background: #2563eb; color: #fff; border-color: #2563eb; }
</style>
