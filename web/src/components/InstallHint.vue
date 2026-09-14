<script setup lang="ts">
import { onMounted, onBeforeUnmount, ref } from 'vue';

// SCR-U-07: iOS는 수동 안내, Android는 beforeinstallprompt 활용
const visible = ref(false);
const isIos = ref(false);
let deferredPrompt: any = null;

function onPrompt(e: Event) {
  e.preventDefault();
  deferredPrompt = e;
  visible.value = true;
}

async function install() {
  if (!deferredPrompt) return;
  deferredPrompt.prompt();
  const choice = await deferredPrompt.userChoice?.catch(() => null);
  deferredPrompt = null;
  // 취소(dismissed) 시 배너 유지 — 다음 세션에 재노출
  if (choice?.outcome === 'accepted') visible.value = false;
}

const store = {
  get: () => (typeof localStorage !== 'undefined' ? localStorage.getItem('installHintDismissed') : null),
  set: () => { if (typeof localStorage !== 'undefined') localStorage.setItem('installHintDismissed', '1'); },
};

function dismiss() {
  store.set();
  visible.value = false;
}

onMounted(() => {
  if (store.get() === '1') return;
  const nav = navigator as any;
  const ua = nav.userAgent || '';
  // iPadOS 13+는 Macintosh UA + maxTouchPoints — 터치 가능 Mac도 iOS로 처리
  // 인앱 브라우저(카카오톡·네이버·라인)는 설치 불가 — 안내 생략
  const inApp = /KAKAOTALK|NAVER|Line|Instagram|FBAN|FBAV/i.test(ua);
  if (inApp) return;
  const ios = /iPhone|iPad|iPod/.test(ua)
    || (/Macintosh/.test(ua) && nav.maxTouchPoints > 1);
  const standalone = nav.standalone === true
    || (typeof matchMedia !== 'undefined' && matchMedia('(display-mode: standalone)').matches);
  if (standalone) return;
  if (ios) {
    isIos.value = true;
    visible.value = true;
  } else {
    window.addEventListener('beforeinstallprompt', onPrompt);
  }
});

onBeforeUnmount(() => window.removeEventListener('beforeinstallprompt', onPrompt));
</script>

<template>
  <div v-if="visible" class="install-hint" role="note">
    <span v-if="isIos">홈 화면에 추가: 하단 공유 버튼 → "홈 화면에 추가"</span>
    <button v-else class="install-btn" @click="install">홈 화면에 추가</button>
    <button class="dismiss" aria-label="닫기" @click="dismiss">×</button>
  </div>
</template>

<style scoped>
.install-hint {
  display: flex; align-items: center; justify-content: center; gap: 8px;
  padding: 8px 12px; background: #eaf4ee; color: #2F6349; font-size: 13px;
}
.install-btn {
  padding: 8px 16px; min-height: 44px; border: none; border-radius: 6px;
  background: #3B7C5F; color: #fff; font-size: 14px;
}
.dismiss {
  border: none; background: none; font-size: 18px; color: #2F6349;
  min-width: 44px; min-height: 44px; cursor: pointer;
}
</style>
