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
.dong-filter { display: flex; gap: 7px; overflow-x: auto; padding: 8px 14px 4px; scrollbar-width: none; }
.dong-filter::-webkit-scrollbar { display: none; }
button {
  flex: none; min-height: 38px; padding: 8px 14px; border: 1px solid rgba(224, 243, 230, .14); border-radius: 999px;
  background: rgba(255, 255, 255, .035); color: #c0cec3; font-size: 13px; transition: all .45s cubic-bezier(.16, 1, .3, 1);
}
button:hover { border-color: rgba(155, 211, 173, .42); color: #f1f7f1; }
button.active { background: #5b9a70; color: #fff; border-color: #7eb794; box-shadow: 0 8px 18px rgba(49, 108, 69, .25); }
</style>
