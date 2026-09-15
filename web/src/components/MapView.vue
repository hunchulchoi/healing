<script setup lang="ts">
import { onMounted, onBeforeUnmount, ref, watch } from 'vue';
import { useShopsStore } from '../stores/shops';
import type { MapProvider } from '../map/MapProvider';

const props = defineProps<{ provider: MapProvider | null }>();
const emit = defineEmits<{ select: [id: number] }>();
const store = useShopsStore();
const el = ref<HTMLElement>();
const failed = ref(false);

async function mountMap() {
  if (!props.provider || !el.value) return;
  props.provider.destroy(); // 재시도 시 부분 마운트 잔존 정리
  failed.value = false;
  try {
    await props.provider.mount(el.value);
    props.provider.onMarkerSelect((id) => {
      store.select(id);
      emit('select', id);
    });
    props.provider.setMarkers(store.shops);
  } catch {
    failed.value = true;
  }
}

onMounted(mountMap);
// provider는 부모에서 비동기 생성 — 자식 onMounted 시점엔 null일 수 있어 변경 감시
watch(() => props.provider, (p) => { if (p) mountMap(); });

watch(() => store.shops, (shops) => {
  if (!failed.value) props.provider?.setMarkers(shops);
});
watch(() => store.selectedId, (id) => {
  if (id != null && !failed.value) props.provider?.focus(id);
});

onBeforeUnmount(() => props.provider?.destroy());
</script>

<template>
  <div class="map-wrap">
    <div v-if="!provider || failed" class="map-fallback" role="status">
      <p class="map-error-icon" aria-hidden="true">⚠</p>
      <p>지도를 불러오지 못했습니다. 목록에서 샵을 선택하세요.</p>
      <button v-if="failed" class="map-retry" @click="mountMap">지도 다시 시도</button>
    </div>
    <div ref="el" class="map" aria-label="샵 지도" />
  </div>
</template>

<style scoped>
.map-wrap { position: relative; height: 40vh; min-height: 240px; }
.map { position: absolute; inset: 0; }
.map-fallback {
  position: absolute; inset: 0; z-index: 1;
  display: flex; flex-direction: column; gap: 10px;
  align-items: center; justify-content: center;
  background: #f5f5f5; color: #767676; font-size: 14px;
}
.map-error-icon { font-size: 28px; margin: 0; }
.map-retry {
  padding: 10px 20px; min-height: 44px; border: 1px solid #3B7C5F; border-radius: 6px;
  background: #fff; color: #3B7C5F; font-size: 14px;
}
</style>
