<script setup lang="ts">
/** 마케팅 랜딩 — public/landing.html. CTA는 /map 으로 앱 진입 */
</script>

<template>
  <iframe
    class="landing-frame"
    src="/landing.html"
    title="힐링맵 — 우리 동네 힐링샵을 지도로"
  />
</template>

<style scoped>
.landing-frame {
  display: block;
  width: 100%;
  height: calc(100dvh - 32px);
  border: 0;
  background: #0a0a0a;
}
</style>
