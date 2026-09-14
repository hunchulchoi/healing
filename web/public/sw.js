// 서비스 워커 — 정적 자산만 제한 캐시.
// 규칙: /api(샵·관리자), /photos(변동 정보), /admin, 지도 타일은 캐시하지 않는다.
// 새 버전 배포 시 CACHE_NAME 변경 → activate에서 healingmap-* 구버전만 삭제.
const CACHE_NAME = 'healingmap-static-v2';
const CACHE_PREFIX = 'healingmap-';
const STATIC_CACHEABLE = [/^\/assets\//, /^\/icon-.*\.png$/, /^\/manifest\.webmanifest$/];

self.addEventListener('install', (e) => e.waitUntil(self.skipWaiting()));

self.addEventListener('activate', (e) => {
  e.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(
        keys.filter((k) => k.startsWith(CACHE_PREFIX) && k !== CACHE_NAME)
            .map((k) => caches.delete(k))))
      .then(() => self.clients.claim()));
});

function isCacheable(url) {
  const p = url.pathname;
  if (p.startsWith('/api/') || p.startsWith('/photos/') || p.startsWith('/admin')) return false;
  if (url.origin !== self.location.origin) return false; // 지도 타일·외부 리소스 캐시 금지
  return STATIC_CACHEABLE.some((re) => re.test(p));
}

self.addEventListener('fetch', (e) => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'GET') return;

  if (isCacheable(url)) {
    // 정적 해시 자산: cache-first. 비정상 응답은 캐시하지 않음
    e.respondWith(
      caches.match(e.request).then((hit) => hit || fetch(e.request).then((res) => {
        if (res.ok) {
          const copy = res.clone();
          const put = caches.open(CACHE_NAME).then((c) => c.put(e.request, copy));
          e.waitUntil(put);
        }
        return res;
      })));
    return;
  }

  if (e.request.mode === 'navigate') {
    // /admin·/api 직접 내비게이션은 캐시 대상 아님 — 관리자 응답 캐시 금지
    if (url.pathname.startsWith('/admin') || url.pathname.startsWith('/api/')) return;
    // SPA 내비게이션: network-first, 오프라인 시 캐시된 index.html
    e.respondWith(
      fetch(e.request)
        .then((res) => {
          if (res.ok) {
            const copy = res.clone();
            const put = caches.open(CACHE_NAME).then((c) => c.put('/', copy));
            e.waitUntil(put);
          }
          return res;
        })
        .catch(() => caches.match('/')));
    return;
  }
  // /api, /photos, 외부: 항상 네트워크 (캐시 없음 — 숨김 샵·변동 정보 재노출 방지)
});
