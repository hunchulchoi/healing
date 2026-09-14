import { createApp } from 'vue';
import { createPinia } from 'pinia';
import { createRouter, createWebHistory } from 'vue-router';
import App from './App.vue';
import HomeView from './views/HomeView.vue';
import ShopDetailView from './views/ShopDetailView.vue';

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', component: HomeView },
    { path: '/shops/:id', component: ShopDetailView },
  ],
});

createApp(App).use(createPinia()).use(router).mount('#app');

// PWA 설치 조건 — 최소 SW 등록(캐시·업데이트·관리자 제외는 Issue #14)
if ('serviceWorker' in navigator) {
  navigator.serviceWorker.register('/sw.js').catch(() => {});
}
