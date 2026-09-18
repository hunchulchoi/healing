<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import DongFilter from '../components/DongFilter.vue';
import InstallHint from '../components/InstallHint.vue';
import MapView from '../components/MapView.vue';
import ShopDetailBody from '../components/ShopDetailBody.vue';
import ShopList from '../components/ShopList.vue';
import { useDesktop } from '../useDesktop';
import { useShopsStore } from '../stores/shops';
import { KakaoMapProvider } from '../map/KakaoMapProvider';
import type { MapProvider } from '../map/MapProvider';

const store = useShopsStore();
const route = useRoute();
const router = useRouter();
const provider = ref<MapProvider | null>(null);
const geoDenied = ref(false);
const collapsed = ref(false);
const isDesktop = useDesktop();
const detailId = ref<number | null>(null); // 데스크톱 오프캔바스 상세
const showIntro = computed(() => route.path !== '/map'); // /map은 집중형 탐색 — 히어로 반복 제거

onMounted(async () => {
  // URL /dong/:code 동 코드 복원 — 개인정보·GPS 좌표는 URL에 저장하지 않음
  // ?dong= 구 링크는 호환용으로만 읽는다
  const code = route.params.code;
  const q = route.query.dong;
  if (typeof code === 'string' && code !== store.dongCode) store.dongCode = code;
  else if (typeof q === 'string' && q !== store.dongCode) store.dongCode = q;
  const key = import.meta.env.VITE_KAKAO_MAP_KEY;
  if (key) provider.value = new KakaoMapProvider(key); // 키 없으면 목록 단독(SCR-U-05)
  await Promise.all([store.loadRegions(), store.loadShops()]);
});

// 필터 변경 → URL 경로 동기화(/dong/:code, 뒤로가기·공유 시 복원)
watch(() => store.dongCode, (code) => {
  const base = route.path === '/' ? '/' : '/map';
  const target = code ? `/dong/${code}` : base;
  if (router.currentRoute.value.path !== target) router.replace(target);
});

// 뒤로가기·직접 경로 이동 시 라우트 파라미터 → 스토어 동기화
watch(() => route.params.code, (code) => {
  const next = typeof code === 'string' ? code : undefined;
  if (next !== store.dongCode) store.setDong(next);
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
  // 데스크톱은 페이지 이동 대신 좌측 오프캔바스로 상세 표시
  if (isDesktop.value) detailId.value = id;
  else router.push({ path: `/shops/${id}` });
}
</script>

<template>
  <main class="home">
    <InstallHint />
    <div class="ambient ambient-one" aria-hidden="true" />
    <div class="ambient ambient-two" aria-hidden="true" />

    <section class="discovery-shell" aria-label="힐링샵 찾기">
      <nav v-if="!showIntro" class="topbar" aria-label="브랜드">
        <a class="brand" href="/" aria-label="힐링맵 홈">
          <img src="/logo-mark.svg" width="28" height="28" alt="" />
          <span>힐링맵</span>
        </a>
      </nav>

      <header v-if="showIntro" class="discovery-intro">
        <a class="brand" href="/" aria-label="힐링맵 홈">
          <img src="/logo-mark.svg" width="38" height="38" alt="" />
          <span>힐링맵</span>
        </a>
        <p class="eyebrow">LOCAL DISCOVERY</p>
        <h1>내 주변 힐링,<br><em>지도에서 바로.</em></h1>
        <p class="intro-copy">동네별 마사지·스파·테라피 샵을 지도와 목록으로 함께 살펴보세요.</p>
      </header>

      <div class="workspace">
      <div class="sticky-zone" :class="{ collapsed }">
        <div class="filter-panel map-filter">
          <div class="search-row">
            <input
              v-model="store.query"
              class="shop-search"
              type="search"
              placeholder="동 이름이나 샵 이름으로 검색"
              aria-label="동·샵 검색"
            />
            <button
              class="zone-toggle"
              :aria-expanded="!collapsed"
              :aria-label="collapsed ? '필터·지도 펼치기' : '필터·지도 접기'"
              aria-controls="collapsible-zone"
              @click="collapsed = !collapsed"
            >
              {{ collapsed ? '▼' : '▲' }}
            </button>
          </div>
          <div id="collapsible-zone" v-show="!collapsed">
            <DongFilter />
          </div>
        </div>

        <section v-show="!collapsed" class="map-panel" aria-label="지도 탐색">
          <div class="map-meta">
            <p class="result-count" aria-live="polite">
              {{ store.loading ? '업체를 불러오는 중…' : `공개된 샵 ${store.visibleShops.length}개` }}
            </p>
            <span>MAP VIEW</span>
          </div>
          <div v-if="geoDenied" class="geo-banner" role="alert">
            위치 권한이 거부되었습니다. 위의 동 버튼으로 지역을 직접 선택하세요.
          </div>
          <div v-if="store.error" class="error-banner" role="alert">
            데이터를 불러오는 중 오류가 발생했습니다.
            <button class="retry" @click="retryAll">다시 시도</button>
          </div>
          <div class="map-area">
            <MapView :provider="provider" @select="openShop" />
            <button class="locate" aria-label="현재 위치" @click="locate">⌾</button>
          </div>
        </section>
      </div>

      <div class="side-col">
        <div class="filter-panel side-filter">
          <div class="search-row">
            <input
              v-model="store.query"
              class="shop-search"
              type="search"
              placeholder="동 이름이나 샵 이름으로 검색"
              aria-label="동·샵 검색"
            />
          </div>
          <DongFilter />
        </div>
        <section class="shop-results" aria-label="공개된 샵 목록">
          <div class="results-heading">
            <p>샵 목록</p>
          </div>
          <ShopList @select="openShop" />
        </section>
      </div>
      </div>
    </section>

    <Transition name="panel">
      <div v-if="detailId !== null" class="panel-layer" @keydown.esc="detailId = null">
        <div class="panel-scrim" @click="detailId = null" />
        <aside class="detail-panel" role="dialog" aria-modal="true" aria-label="샵 상세">
          <button class="panel-close" aria-label="상세 닫기" @click="detailId = null">✕</button>
          <ShopDetailBody :id="detailId" panel @close="detailId = null" />
        </aside>
      </div>
    </Transition>
  </main>
</template>

<style scoped>
.home { position: relative; min-height: 100dvh; overflow: hidden; overflow: clip; padding: 18px 16px 48px; color: #20382b; background: #f5f1e8; }
.home::before { position: fixed; inset: 0; z-index: 0; content: ''; pointer-events: none; opacity: .03; background-image: url("data:image/svg+xml,%3Csvg viewBox='0 0 180 180' xmlns='http://www.w3.org/2000/svg'%3E%3Cfilter id='n'%3E%3CfeTurbulence type='fractalNoise' baseFrequency='.9' numOctaves='4'/%3E%3C/filter%3E%3Crect width='100%25' height='100%25' filter='url(%23n)'/%3E%3C/svg%3E"); }
.ambient { position: absolute; z-index: 0; width: 360px; height: 360px; border-radius: 50%; filter: blur(72px); pointer-events: none; }
.ambient-one { top: -180px; right: -150px; background: rgba(130, 185, 141, .28); }
.ambient-two { top: 420px; left: -240px; background: rgba(215, 175, 112, .16); }
.discovery-shell { position: relative; z-index: 1; max-width: 980px; margin: 0 auto; }
.topbar { padding: 4px 2px 14px; }
.discovery-intro { padding: 2px 4px 28px; animation: enter .7s cubic-bezier(.16, 1, .3, 1) both; }
.brand { display: inline-flex; align-items: center; gap: 9px; color: #20382b; text-decoration: none; font-weight: 650; letter-spacing: -.04em; font-size: 18px; }
.brand img { filter: drop-shadow(0 8px 18px rgba(104, 183, 133, .24)); }
.eyebrow { margin: 34px 0 9px; color: #4f8b61; font-size: 10px; font-weight: 700; letter-spacing: .16em; }
h1 { margin: 0; font-size: clamp(32px, 7vw, 54px); line-height: 1.13; letter-spacing: -.065em; font-weight: 680; word-break: keep-all; }
h1 em { color: #4e9564; font-style: normal; }.intro-copy { max-width: 440px; margin: 15px 0 0; color: #627468; font-size: 14px; line-height: 1.7; word-break: keep-all; }
.filter-panel, .map-panel, .shop-results { border: 1px solid rgba(51, 91, 62, .14); background: rgba(255, 255, 252, .76); box-shadow: inset 0 1px 0 rgba(255, 255, 255, .7), 0 24px 70px -32px rgba(65, 79, 57, .25); }
.sticky-zone {
  position: sticky; top: 0; z-index: 30;
  border-radius: 24px;
  background: rgba(255, 255, 252, .88);
  backdrop-filter: blur(14px); -webkit-backdrop-filter: blur(14px);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .7), 0 24px 70px -32px rgba(65, 79, 57, .25);
}
.filter-panel { padding: 12px 0 8px; border-bottom: 0; border-radius: 24px 24px 0 0; }
.search-row { display: flex; gap: 8px; align-items: center; padding: 2px 14px 8px; }
.zone-toggle {
  flex-shrink: 0; min-height: 44px; padding: 0 14px;
  border: 1px solid rgba(51, 91, 62, .3); border-radius: 12px;
  background: rgba(255, 255, 255, .5); color: #3c5c48; font-size: 12px; font-weight: 600;
  white-space: nowrap;
}
.shop-search {
  flex: 1; min-width: 0; box-sizing: border-box; min-height: 44px; padding: 9px 14px;
  border: 1px solid rgba(51, 91, 62, .3); border-radius: 12px; background: rgba(255, 255, 255, .72);
  color: #20382b; font-size: 14px;
}
.shop-search::placeholder { color: #7e8f83; }
.shop-search:focus { outline: 2px solid rgba(91, 154, 112, .55); outline-offset: 1px; }
.map-panel { overflow: hidden; border-radius: 0 0 24px 24px; }
.map-meta { display: flex; align-items: center; justify-content: space-between; padding: 13px 17px; }
.result-count { margin: 0; color: #294534; font-size: 14px; font-weight: 650; letter-spacing: -.02em; }
.map-meta span { color: #73917b; font-size: 10px; font-weight: 700; letter-spacing: .12em; }.map-area { position: relative; overflow: hidden; border-top: 1px solid rgba(51, 91, 62, .11); }
.locate {
  position: absolute; right: 14px; bottom: 14px; z-index: 2; width: 46px; height: 46px;
  border: 1px solid rgba(255,255,255,.7); border-radius: 50%; background: #4f8d61;
  box-shadow: 0 12px 26px rgba(49, 94, 57, .24), inset 0 1px rgba(255,255,255,.3); color: #fff; font-size: 25px;
  transition: transform .45s cubic-bezier(.16, 1, .3, 1), background .45s cubic-bezier(.16, 1, .3, 1);
}
.locate:hover { transform: scale(1.06); background: #3e764e; }.locate:active { transform: scale(.96); }
.geo-banner {
  padding: 10px 15px; background: #554521; color: #ffe8a6; font-size: 12px; text-align: center;
}
.error-banner {
  display: flex; align-items: center; justify-content: center; gap: 10px; padding: 10px; background: #522e30; color: #ffd3d5; font-size: 12px;
}
.retry {
  padding: 7px 13px; min-height: 36px; border: 1px solid rgba(255,255,255,.24); border-radius: 999px; background: transparent; color: inherit; font-size: 12px;
}
.shop-results { margin-top: 16px; overflow: hidden; border-radius: 24px; animation: enter .8s .08s cubic-bezier(.16, 1, .3, 1) both; align-self: start; }
.results-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 14px 14px 11px; }
.results-heading p { margin: 0; font-size: 17px; font-weight: 650; letter-spacing: -.04em; }
/* 모바일에서는 지도 컬럼의 필터만 사용 — 사이드 필터는 데스크톱 전용 */
.side-filter { display: none; }
.side-col { display: contents; }
.panel-layer { position: fixed; inset: 0; z-index: 60; }
.panel-scrim { position: absolute; inset: 0; background: rgba(24, 38, 29, .34); backdrop-filter: blur(2px); }
.detail-panel {
  position: absolute; top: 0; bottom: 0; left: 0; width: min(460px, 94vw);
  overflow-y: auto; background: #f8f5ec;
  box-shadow: 24px 0 70px -20px rgba(30, 50, 36, .45);
}
.panel-close {
  position: absolute; top: 10px; right: 10px; z-index: 2; width: 40px; height: 40px;
  border: 1px solid rgba(51, 91, 62, .2); border-radius: 50%;
  background: rgba(255, 255, 255, .88); color: #3c5c48; font-size: 15px;
  box-shadow: 0 6px 16px rgba(50, 80, 58, .18); cursor: pointer;
}
.panel-enter-active, .panel-leave-active { transition: opacity .3s ease; }
.panel-enter-active .detail-panel, .panel-leave-active .detail-panel { transition: transform .38s cubic-bezier(.16, 1, .3, 1); }
.panel-enter-from, .panel-leave-to { opacity: 0; }
.panel-enter-from .detail-panel, .panel-leave-to .detail-panel { transform: translateX(-100%); }
@keyframes enter { from { opacity: 0; transform: translateY(16px); } to { opacity: 1; transform: translateY(0); } }
@media (min-width: 760px) { .home { padding-top: 32px; }.discovery-intro { padding-bottom: 34px; }.sticky-zone { border-radius: 28px; }.filter-panel { border-radius: 28px 28px 0 0; }.map-panel { border-radius: 0 0 28px 28px; }.shop-results { border-radius: 28px; } }
/* 데스크톱: 전폭 지도 좌측 + 우측 사이드(검색·동필터·목록) */
@media (min-width: 1024px) {
  .discovery-shell { max-width: none; }
  .workspace { display: grid; grid-template-columns: minmax(0, 1fr) 400px; gap: 18px; align-items: start; }
  .sticky-zone { top: 14px; display: flex; flex-direction: column; height: calc(100dvh - 28px); }
  .sticky-zone.collapsed { height: auto; }
  /* 지도 컬럼의 모바일 필터는 숨기고 사이드 컬럼 필터 사용 */
  .map-filter { display: none; }
  .side-col { position: sticky; top: 14px; display: flex; flex-direction: column; gap: 14px; max-height: calc(100dvh - 28px); }
  .side-filter { display: block; flex-shrink: 0; padding: 12px 0 10px; border-radius: 24px; }
  .shop-results { margin-top: 0; flex: 1; min-height: 0; overflow-y: auto; }
  /* 지도를 남은 높이 전부 채움 */
  .map-panel { flex: 1; display: flex; flex-direction: column; min-height: 0; border-radius: 24px; }
  .map-area { flex: 1; min-height: 0; display: flex; }
  .workspace :deep(.map-wrap) { flex: 1; height: auto; min-height: 0; }
}
</style>
