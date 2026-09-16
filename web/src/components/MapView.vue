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
.map-wrap { position: relative; height: clamp(250px, 44vh, 420px); min-height: 240px; background: #dfeadf; }
.map { position: absolute; inset: 0; }
.map-fallback {
  position: absolute; inset: 0; z-index: 1;
  display: flex; flex-direction: column; gap: 10px;
  align-items: center; justify-content: center;
  background: radial-gradient(circle at 30% 20%, rgba(129, 181, 139, .35), transparent 32%), linear-gradient(145deg, #e6eee2, #d4e3d4); color: #496451; font-size: 14px; text-align: center;
}
.map-error-icon { display: grid; width: 44px; height: 44px; margin: 0; place-items: center; border: 1px solid rgba(65, 113, 75, .2); border-radius: 50%; background: rgba(255,255,255,.45); color: #4f8d61; font-size: 20px; }
.map-retry {
  padding: 10px 18px; min-height: 42px; border: 1px solid rgba(211,239,219,.22); border-radius: 999px; background: #5b9a70; color: #fff; font-size: 13px;
}
</style>
