// 최소 서비스 워커 — PWA 설치 조건 충족용. 캐시 전략·관리자 제외는 Issue #14에서 확장.
self.addEventListener('install', (e) => self.skipWaiting());
self.addEventListener('activate', (e) => e.waitUntil(self.clients.claim()));
