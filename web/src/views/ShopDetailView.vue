<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { fetchShop, type ShopDetail } from '../api';
import { useShopsStore } from '../stores/shops';
import { KakaoMapProvider } from '../map/KakaoMapProvider';
import type { MapProvider } from '../map/MapProvider';

const route = useRoute();
const store = useShopsStore();
const shop = ref<ShopDetail | null>(null);
const notFound = ref(false);
const mapEl = ref<HTMLElement>();
let miniMap: MapProvider | null = null;

const DAY_LABELS = ['일', '월', '화', '수', '목', '금', '토'];

// 테스트 번호(0507-0000-****)는 오발신 방지 — tel 링크 대신 텍스트 표시
const isTestPhone = (p: string) => /^0507-0000-/.test(p);
const callable = computed(() => !!shop.value?.phone && !isTestPhone(shop.value.phone));

const sortedHours = computed(() =>
  shop.value?.hours ? [...shop.value.hours].sort((a, b) => a.dayOfWeek - b.dayOfWeek) : []);

// 영업시간(HH:mm) 포맷팅: HH:mm:ss 형식으로 내려올 경우 초 단위 제거
const formatTime = (t: string | null | undefined) => (t ? t.slice(0, 5) : '');

async function loadShop(rawId: string | string[]) {
  const id = Number(Array.isArray(rawId) ? rawId[0] : rawId);
  if (!id || isNaN(id)) {
    notFound.value = true;
    return;
  }
  try {
    notFound.value = false;
    shop.value = await fetchShop(id);
  } catch {
    notFound.value = true; // 비공개 샵 — 정보 비노출 (SCR-U-02 / SCR-U-08)
    return;
  }
  // 미니 지도 — 키 없거나 SDK 실패 시 좌표 텍스트 fallback 유지
  const key = import.meta.env.VITE_KAKAO_MAP_KEY;
  if (key && shop.value.lat != null && shop.value.lng != null) {
    await nextTick();
    if (!mapEl.value) return;
    miniMap?.destroy();
    miniMap = new KakaoMapProvider(key);
    try {
      await miniMap.mount(mapEl.value);
      miniMap.setMarkers([shop.value]);
      miniMap.focus(shop.value.id);
    } catch {
      miniMap = null;
    }
  }
}

onMounted(() => loadShop(route.params.id));
watch(() => route.params.id, (newId) => {
  if (newId) loadShop(newId);
});
onBeforeUnmount(() => miniMap?.destroy());
</script>

<template>
  <div class="detail">
    <div v-if="notFound" class="notfound">
      <p class="notfound-icon">🚫</p>
      <h2>찾을 수 없는 페이지입니다.</h2>
      <p class="notfound-sub">숨겨졌거나 삭제된 샵입니다.</p>
      <RouterLink to="/" class="back-btn">← 목록으로</RouterLink>
    </div>
    <template v-else-if="shop">
      <div class="photos">
        <template v-if="shop.photos.length">
          <img
            v-for="p in shop.photos"
            :key="p.storage_key"
            class="photo"
            :src="`/photos/${p.storage_key}`"
            :alt="p.alt_text || shop.name"
            loading="lazy"
          />
        </template>
        <p v-else class="no-photo">등록된 사진이 없습니다.</p>
      </div>

      <h1>{{ shop.name }}</h1>
      <p class="dong">{{ shop.dong_name }}</p>
      <p class="addr">{{ shop.road_address || shop.address }}</p>

      <a v-if="callable" :href="`tel:${shop.phone}`" class="call">전화하기 {{ shop.phone }}</a>
      <p v-else class="phone-text">{{ shop.phone }}</p>
      <div v-if="callable" class="call-spacer" />

      <section v-if="sortedHours.length" class="hours">
        <h2>영업시간</h2>
        <ul>
          <li v-for="h in sortedHours" :key="h.dayOfWeek">
            <span class="day">{{ DAY_LABELS[h.dayOfWeek] }}</span>
            <span v-if="h.isClosed">휴무<template v-if="h.note"> ({{ h.note }})</template></span>
            <span v-else>{{ formatTime(h.openTime) }} ~ {{ formatTime(h.closeTime) }}</span>
          </li>
        </ul>
      </section>

      <section v-if="shop.intro" class="intro">
        <h2>소개</h2>
        <p>{{ shop.intro }}</p>
      </section>

      <div v-if="shop.lat !== null && shop.lng !== null" class="mini-map-wrap">
        <div ref="mapEl" class="mini-map" aria-label="샵 위치 지도" />
        <p class="coord">위치: {{ shop.lat.toFixed(4) }}, {{ shop.lng.toFixed(4) }}</p>
      </div>

      <div class="actions">
        <RouterLink
          :to="{ path: '/', query: store.dongCode ? { dong: store.dongCode } : {} }"
          class="back"
        >← 목록으로</RouterLink>
      </div>
    </template>
  </div>
</template>

<style scoped>
.detail { padding: 16px; max-width: 560px; margin: 0 auto; }
.photos { display: flex; gap: 8px; overflow-x: auto; }
.photo { width: 200px; height: 140px; object-fit: cover; border-radius: 8px; flex: none; background: #eee; }
.no-photo { color: #999; font-size: 13px; }
h1 { font-size: 22px; margin: 12px 0 4px; }
.dong, .addr { color: #666; font-size: 14px; margin: 2px 0; }
.call {
  position: fixed; left: 16px; right: 16px; bottom: 16px; z-index: 10;
  display: block; margin: 0 auto; max-width: 528px; padding: 14px; text-align: center;
  background: #3B7C5F; color: #fff; border-radius: 8px; text-decoration: none; font-weight: 600;
  box-shadow: 0 4px 12px rgba(0,0,0,.2);
  transition: background-color 0.2s;
}
.call:active {
  background: #2F6349;
}
.call-spacer { height: 64px; }
.mini-map-wrap { margin: 16px 0; }
.mini-map { height: 180px; border-radius: 8px; background: #f0f0f0; }
.phone-text { font-weight: 600; padding: 14px 0; }
.hours ul { list-style: none; padding: 0; }
.hours li { display: flex; gap: 12px; padding: 4px 0; font-size: 14px; }
.day { width: 20px; font-weight: 600; }
h2 { font-size: 16px; margin: 20px 0 8px; }
.intro p { white-space: pre-wrap; overflow-wrap: anywhere; }
.coord { font-size: 12px; color: #999; }
.actions { margin-top: 20px; }
.back { display: inline-block; color: #3B7C5F; text-decoration: none; }
.notfound { text-align: center; color: #888; margin-top: 40px; }
.notfound-icon { font-size: 40px; margin-bottom: 8px; }
.notfound h2 { font-size: 18px; margin: 8px 0 4px; color: #1f2937; }
.notfound-sub { font-size: 13px; color: #6b7280; margin-bottom: 20px; }
.back-btn {
  display: inline-block; padding: 8px 16px; border: 1px solid #3B7C5F;
  border-radius: 6px; color: #3B7C5F; text-decoration: none; font-size: 14px;
}
</style>
