<script setup lang="ts">
import { onMounted, ref } from 'vue';
import DongFilter from '../components/DongFilter.vue';
import MapView from '../components/MapView.vue';
import ShopList from '../components/ShopList.vue';
import { useShopsStore } from '../stores/shops';
import { KakaoMapProvider } from '../map/KakaoMapProvider';
import type { MapProvider } from '../map/MapProvider';

const store = useShopsStore();
const provider = ref<MapProvider | null>(null);

onMounted(async () => {
  const key = import.meta.env.VITE_KAKAO_MAP_KEY;
  if (key) provider.value = new KakaoMapProvider(key); // 키 없으면 목록 단독(SCR-U-05)
  await Promise.all([store.loadRegions(), store.loadShops()]);
});

function locate() {
  // 기기 위치로 지도 중심만 이동 — 서버 전송·저장 없음 (EX-09)
  navigator.geolocation?.getCurrentPosition((pos) => {
    const kakao = (window as any).kakao;
    if (kakao?.maps && provider.value) {
      // KakaoMapProvider에 setCenter 추가 없이 marker-focus 인터페이스 유지
      (provider.value as any).map?.panTo?.(
        new kakao.maps.LatLng(pos.coords.latitude, pos.coords.longitude));
    }
  });
}
</script>

<template>
  <div class="home">
    <DongFilter />
    <div class="map-area">
      <MapView :provider="provider" />
      <button class="locate" aria-label="현재 위치" @click="locate">⊕</button>
    </div>
    <ShopList />
  </div>
</template>

<style scoped>
.home { display: flex; flex-direction: column; height: 100dvh; }
.map-area { position: relative; }
.locate {
  position: absolute; right: 12px; bottom: 12px; z-index: 2;
  width: 40px; height: 40px; border-radius: 50%; border: 1px solid #ccc;
  background: #fff; font-size: 20px;
}
</style>
