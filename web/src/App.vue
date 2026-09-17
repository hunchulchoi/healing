<script setup lang="ts">
import { onMounted, onBeforeUnmount, ref } from 'vue';
import DemoBanner from './components/DemoBanner.vue';
import ThemeToggle from './components/ThemeToggle.vue';

const updateReady = ref(false);
const offline = ref(typeof navigator !== 'undefined' && !navigator.onLine);

function onUpdate() { updateReady.value = true; }
function onOffline() { offline.value = true; }
function onOnline() { offline.value = false; }
function reload() { location.reload(); }

onMounted(() => {
  window.addEventListener('sw-update', onUpdate);
  window.addEventListener('offline', onOffline);
  window.addEventListener('online', onOnline);
});
onBeforeUnmount(() => {
  window.removeEventListener('sw-update', onUpdate);
  window.removeEventListener('offline', onOffline);
  window.removeEventListener('online', onOnline);
});
</script>

<template>
  <DemoBanner />
  <ThemeToggle />
  <div v-if="updateReady" class="update-toast" role="status">
    새 버전이 있습니다.
    <button @click="reload">새로고침</button>
  </div>
  <div v-if="offline" class="offline-banner" role="alert">
    오프라인 상태입니다. 표시되는 정보가 최신이 아닐 수 있습니다.
  </div>
  <RouterView />
</template>

<style scoped>
.update-toast {
  display: flex; align-items: center; justify-content: center; gap: 10px;
  padding: 8px 12px; background: #1f2937; color: #fff; font-size: 13px;
}
.update-toast button {
  padding: 8px 16px; min-height: 44px; border: 1px solid #fff; border-radius: 4px;
  background: transparent; color: #fff; font-size: 13px;
}
.offline-banner {
  padding: 8px 12px; background: #fef2f2; color: #991b1b;
  font-size: 13px; text-align: center;
}
</style>
