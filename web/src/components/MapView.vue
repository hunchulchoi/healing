<script setup lang="ts">
import { onMounted, onBeforeUnmount, ref, watch } from 'vue';
import { useShopsStore } from '../stores/shops';
import type { MapProvider } from '../map/MapProvider';

const props = defineProps<{ provider: MapProvider | null }>();
const emit = defineEmits<{ select: [id: number] }>();
const store = useShopsStore();
const el = ref<HTMLElement>();
const failed = ref(false);
const demoShops = [
  { name: '마음정원 웰니스', phone: '0507-0000-0001', position: 'pin-one' },
  { name: '온결 휴식공간', phone: '0507-0000-0002', position: 'pin-two' },
  { name: '숨결 아로마룸', phone: '0507-0000-0003', position: 'pin-three' },
];

async function mountMap() {
  if (!props.provider || !el.value) return;
  props.provider.destroy(); // 재시도 시 부분 마운트 잔존 정리
  failed.value = false;
  try {
    await props.provider.mount(el.value);
    props.provider.onMarkerSelect((id) => store.select(id)); // 마커 클릭 = 목록 포커스
    props.provider.onInfoSelect((id) => emit('select', id)); // 정보 카드 클릭 = 상세 진입
    props.provider.setMarkers(store.visibleShops);
    props.provider.fitBounds(store.visibleShops);
  } catch {
    failed.value = true;
  }
}

onMounted(mountMap);
// provider는 부모에서 비동기 생성 — 자식 onMounted 시점엔 null일 수 있어 변경 감시
watch(() => props.provider, (p) => { if (p) mountMap(); });

watch(() => store.visibleShops, (shops) => {
  if (failed.value) return;
  props.provider?.setMarkers(shops);
  props.provider?.fitBounds(shops); // 동 필터 변경 시 지도 범위를 결과에 맞춤
});
watch(() => store.selectedId, (id) => {
  if (failed.value) return;
  if (id == null) { props.provider?.hidePreview(); return; } // 호버 해제 → 미리보기 닫기
  props.provider?.focus(id);
  // 호버 선택(selectScroll=false)은 정보 카드 미리보기까지 표시
  if (!store.selectScroll) props.provider?.previewInfo(id);
});

onBeforeUnmount(() => props.provider?.destroy());
</script>

<template>
  <div class="map-wrap">
    <div v-if="!provider || failed" class="map-fallback" role="status">
      <div class="demo-map" aria-label="가상 데모 지도">
        <div class="demo-map-topline">
          <span>가상 데모 지도</span>
          <small>실제 위치·업체가 아닙니다</small>
        </div>
        <span class="road road-one" aria-hidden="true" />
        <span class="road road-two" aria-hidden="true" />
        <span class="road road-three" aria-hidden="true" />
        <div v-for="shop in demoShops" :key="shop.name" class="demo-pin" :class="shop.position">
          <span class="pin-dot" aria-hidden="true">●</span>
          <span class="pin-card"><strong>{{ shop.name }}</strong><small>{{ shop.phone }}</small></span>
        </div>
        <p class="demo-map-note">지도를 불러오지 못했습니다 · 가상 데모 지도를 표시합니다.</p>
      </div>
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
  background: #e4ecdf; color: #496451; font-size: 14px; text-align: center;
}
.demo-map { position: absolute; inset: 0; overflow: hidden; background: radial-gradient(circle at 70% 20%, rgba(255,255,255,.7), transparent 30%), linear-gradient(135deg, #e8efe4, #d9e6d6); text-align: left; }
.demo-map::before { position: absolute; inset: 0; content: ''; opacity: .45; background-image: linear-gradient(28deg, transparent 47%, rgba(124, 155, 122, .22) 48% 51%, transparent 52%), linear-gradient(115deg, transparent 44%, rgba(124, 155, 122, .18) 45% 48%, transparent 49%); background-size: 150px 125px, 180px 145px; }
.demo-map-topline { position: absolute; top: 15px; left: 17px; z-index: 1; display: flex; align-items: baseline; gap: 9px; color: #34543d; }.demo-map-topline span { font-size: 12px; font-weight: 700; letter-spacing: .03em; }.demo-map-topline small { color: #79907c; font-size: 10px; }
.road { position: absolute; display: block; height: 9px; border-radius: 99px; background: rgba(255,255,255,.68); box-shadow: 0 1px rgba(111, 147, 109, .16); transform: rotate(-24deg); }.road-one { width: 82%; top: 44%; left: -8%; }.road-two { width: 74%; top: 69%; left: 26%; transform: rotate(21deg); }.road-three { width: 68%; top: 22%; left: 48%; transform: rotate(82deg); }
.demo-pin { position: absolute; z-index: 2; display: flex; align-items: center; gap: 5px; }.pin-one { top: 38%; left: 17%; }.pin-two { top: 57%; right: 13%; }.pin-three { bottom: 12%; left: 39%; }.pin-dot { display: grid; width: 24px; height: 24px; place-items: center; border: 3px solid rgba(255,255,255,.82); border-radius: 50% 50% 50% 0; background: #4f8d61; box-shadow: 0 4px 10px rgba(48, 89, 56, .25); color: transparent; transform: rotate(-45deg); }.pin-card { display: grid; gap: 2px; padding: 6px 8px; border: 1px solid rgba(73, 107, 77, .16); border-radius: 9px; background: rgba(255,255,255,.82); box-shadow: 0 7px 14px rgba(67, 96, 65, .12); color: #31523a; white-space: nowrap; }.pin-card strong { font-size: 10px; }.pin-card small { color: #718574; font-size: 9px; }.demo-map-note { position: absolute; right: 15px; bottom: 13px; z-index: 1; margin: 0; color: #68806b; font-size: 10px; }
.map-retry {
  padding: 10px 18px; min-height: 42px; border: 1px solid rgba(211,239,219,.22); border-radius: 999px; background: #5b9a70; color: #fff; font-size: 13px;
}
</style>
