<script setup lang="ts">
import { onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import DongFilter from '../components/DongFilter.vue';
import InstallHint from '../components/InstallHint.vue';
import MapView from '../components/MapView.vue';
import ShopList from '../components/ShopList.vue';
import { useShopsStore } from '../stores/shops';
import { KakaoMapProvider } from '../map/KakaoMapProvider';
import type { MapProvider } from '../map/MapProvider';

const store = useShopsStore();
const route = useRoute();
const router = useRouter();
const provider = ref<MapProvider | null>(null);
const geoDenied = ref(false);

onMounted(async () => {
  // URL ?dong= 동 코드 복원 — 개인정보·GPS 좌표는 URL에 저장하지 않음
  const q = route.query.dong;
  if (typeof q === 'string' && q !== store.dongCode) store.dongCode = q;
  const key = import.meta.env.VITE_KAKAO_MAP_KEY;
  if (key) provider.value = new KakaoMapProvider(key); // 키 없으면 목록 단독(SCR-U-05)
  await Promise.all([store.loadRegions(), store.loadShops()]);
});

// 필터 변경 → URL 쿼리 동기화(뒤로가기·공유 시 복원)
watch(() => store.dongCode, (code) => {
  router.replace({ query: code ? { dong: code } : {} });
});

function locate() {
  // 기기 위치로 지도 중심만 이동 — 서버 전송·저장 없음 (EX-09)
  if (!navigator.geolocation) {
    geoDenied.value = true; // 미지원 환경도 거부와 동일하게 안내 (SCR-U-04)
    return;
  }
  navigator.geolocation.getCurrentPosition(
    (pos) => {
      const kakao = (window as any).kakao;
      if (kakao?.maps && provider.value) {
        (provider.value as any).map?.panTo?.(
          new kakao.maps.LatLng(pos.coords.latitude, pos.coords.longitude));
      }
    },
    () => { geoDenied.value = true; }); // 권한 거부 → 배너 + 동 선택 유지 (SCR-U-04)
}

function retryAll() {
  store.loadRegions();
  store.loadShops();
}

function openShop(id: number) {
  router.push({ path: `/shops/${id}` });
}
</script>

<template>
  <div class="home">
    <InstallHint />
    <DongFilter />
    <p class="result-count" aria-live="polite">
      {{ store.loading ? '업체를 불러오는 중…' : `공개된 샵 ${store.shops.length}개` }}
    </p>
    <div v-if="geoDenied" class="geo-banner" role="alert">
      위치 권한이 거부되었습니다. 위의 동 버튼으로 지역을 직접 선택하세요.
    </div>
    <div v-if="store.error" class="error-banner" role="alert">
      데이터를 불러오는 중 오류가 발생했습니다.
      <button class="retry" @click="retryAll">다시 시도</button>
    </div>
    <div class="map-area">
      <MapView :provider="provider" @select="openShop" />
      <button class="locate" aria-label="현재 위치" @click="locate">⊕</button>
    </div>
    <ShopList @select="openShop" />
  </div>
</template>

<style scoped>
.home { display: flex; flex-direction: column; height: 100dvh; max-width: 560px; margin: 0 auto; }
.result-count { margin: 0; padding: 0 12px 8px; color: #5f6b65; font-size: 13px; }
.map-area { position: relative; }
.locate {
  position: absolute; right: 12px; bottom: 12px; z-index: 2;
  width: 44px; height: 44px; border-radius: 50%; border: 1px solid #ccc;
  background: #fff; font-size: 20px;
}
.geo-banner {
  padding: 8px 12px; background: #fff7ed; color: #9a3412; font-size: 13px;
  text-align: center;
}
.error-banner {
  display: flex; align-items: center; justify-content: center; gap: 10px;
  padding: 10px; background: #fee2e2; color: #991b1b; font-size: 13px;
}
.retry {
  padding: 8px 16px; min-height: 44px; border: 1px solid #991b1b; border-radius: 4px;
  background: #fff; color: #991b1b; font-size: 13px;
}
</style>
