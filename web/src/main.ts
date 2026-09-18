import { createApp } from 'vue';
import './style.css';
import './dark.css';
import { applyTheme } from './theme';
import { createPinia } from 'pinia';
import { createRouter, createWebHistory } from 'vue-router';
import { scrollBehavior } from './scrollBehavior';
import App from './App.vue';
import LandingView from './views/LandingView.vue';
import HomeView from './views/HomeView.vue';
import ShopDetailView from './views/ShopDetailView.vue';

const router = createRouter({
  history: createWebHistory(),
  scrollBehavior,
  routes: [
    { path: '/', component: HomeView },
    { path: '/map', component: HomeView },
    { path: '/intro', component: LandingView },
    { path: '/dong/:code', component: HomeView },
    { path: '/shops/:id', component: ShopDetailView },
  ],
});

applyTheme('light'); // 다크 테마 임시 비노출 — 복원 시 initTheme() + ThemeToggle 마운트
createApp(App).use(createPinia()).use(router).mount('#app');

// PWA — 정적 자산만 캐시하는 SW 등록 + 새 버전 감지(새 배포 갱신 안내)
if ('serviceWorker' in navigator) {
  navigator.serviceWorker.register('/sw.js').then((reg) => {
    const notify = () => window.dispatchEvent(new Event('sw-update'));
    if (reg.waiting) notify(); // 이미 대기 중인 새 SW
    reg.addEventListener('updatefound', () => {
      const sw = reg.installing;
      sw?.addEventListener('statechange', () => {
        if (sw.state === 'installed' && navigator.serviceWorker.controller) notify();
      });
    });
    // SPA는 전체 탐색이 드물어 주기적·재진입 시 갱신 확인
    document.addEventListener('visibilitychange', () => {
      if (document.visibilityState === 'visible') reg.update().catch(() => {});
    });
    setInterval(() => reg.update().catch(() => {}), 60 * 60 * 1000);
  }).catch(() => {});
}
