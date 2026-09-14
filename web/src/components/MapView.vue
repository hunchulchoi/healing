<script setup lang="ts">
import { onMounted, onBeforeUnmount, ref, watch } from 'vue';
import { useShopsStore } from '../stores/shops';
import type { MapProvider } from '../map/MapProvider';

const props = defineProps<{ provider: MapProvider | null }>();
const store = useShopsStore();
const el = ref<HTMLElement>();
const failed = ref(false);

onMounted(async () => {
  if (!props.provider || !el.value) return;
  try {
    await props.provider.mount(el.value);
    props.provider.onMarkerSelect((id) => store.select(id));
    props.provider.setMarkers(store.shops);
  } catch {
    failed.value = true;
  }
});

watch(() => store.shops, (shops) => props.provider?.setMarkers(shops));
watch(() => store.selectedId, (id) => { if (id != null) props.provider?.focus(id); });

onBeforeUnmount(() => props.provider?.destroy());
</script>

<template>
  <div class="map-wrap">
    <div v-if="!provider || failed" class="map-fallback">
      지도를 불러오지 못했습니다. 목록에서 샵을 선택하세요.
    </div>
    <div ref="el" class="map" aria-label="샵 지도" />
  </div>
</template>

<style scoped>
.map-wrap { position: relative; height: 40vh; min-height: 240px; }
.map { position: absolute; inset: 0; }
.map-fallback {
  position: absolute; inset: 0; z-index: 1;
  display: flex; align-items: center; justify-content: center;
  background: #f5f5f5; color: #888; font-size: 14px;
}
</style>
