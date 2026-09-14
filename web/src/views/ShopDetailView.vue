<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import { fetchShop, type ShopDetail } from '../api';

const route = useRoute();
const shop = ref<ShopDetail | null>(null);
const notFound = ref(false);

onMounted(async () => {
  try {
    shop.value = await fetchShop(Number(route.params.id));
  } catch {
    notFound.value = true; // 비공개 샵 — 정보 비노출 (SCR-U-02)
  }
});
</script>

<template>
  <div class="detail">
    <p v-if="notFound" class="notfound">찾을 수 없는 페이지입니다.</p>
    <template v-else-if="shop">
      <h1>{{ shop.name }}</h1>
      <p>{{ shop.road_address || shop.address }}</p>
      <a :href="`tel:${shop.phone}`" class="call">전화하기</a>
      <RouterLink to="/">← 목록으로</RouterLink>
    </template>
  </div>
</template>

<style scoped>
.detail { padding: 16px; }
.call {
  display: block; margin: 16px 0; padding: 14px; text-align: center;
  background: #2563eb; color: #fff; border-radius: 8px; text-decoration: none;
}
.notfound { text-align: center; color: #888; margin-top: 40px; }
</style>
