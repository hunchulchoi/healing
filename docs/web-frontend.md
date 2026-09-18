# 웹 프런트엔드 구현 (Issue #10)

기준: `docs/screen-design.md` SCR-U-01~02, `docs/requirements.md` REQ-U-01·02·03·06·11·13

## 스택

- `web/` — Vue 3 + TypeScript + Vite + Pinia + Vue Router + Vitest
- 지도: `MapProvider` 인터페이스 → `KakaoMapProvider` (VITE_KAKAO_MAP_KEY, JS 키·도메인 제한)

## 구조

- `stores/shops.ts` — regions/shops/dongCode/selectedId/loading/error. `setDong` 재조회 + 선택 해제, `select` 공유 상태
- `components/MapView.vue` — provider 마운트, shops 변경→setMarkers, selectedId→focus, SDK 실패 시 목록 fallback(SCR-U-05). `photo` 있는 샵은 CustomOverlay 원형 사진 마커(44px). 마커 클릭=store.select(목록 scrollIntoView 포커스)+info-card 버블 표시, 카드 클릭(onInfoSelect)=상세 진입
- `components/ShopList.vue` — 항목 클릭→select(마커 포커스), 링크→상세, 빈 결과 문구. `photo` 키 있으면 52px 썸네일(`/photos/{key}`)
- `components/DongFilter.vue` — 전체/동 버튼, 선택 시 지도·목록 동시 갱신
- `views/HomeView.vue` — 홈. 위치 버튼 ⊕: 기기 위치로 지도 중심 이동만(서버 전송 없음, EX-09). 키 없으면 provider=null → 목록만
- `views/ShopDetailView.vue` — 사진 갤러리·상호·동·주소·요일별 영업시간(휴무·메모, HH:mm:ss→HH:mm 절단)·소개(pre-wrap/overflow-wrap)·미니 지도·고정 전화 버튼. 비공개/미존재 → "찾을 수 없는 페이지"(SCR-U-08). 라우트 파라미터 변경 시 재로딩.
  - 테스트 번호(`0507-0000-****`)는 tel 링크 미생성 → 텍스트만(오발신 방지)
  - 전화 버튼 fixed bottom(SCR-U-02 고정 CTA), 미니 지도는 `VITE_KAKAO_MAP_KEY` 있을 때만, 실패 시 좌표 텍스트 fallback
  - 영업중 배지 미표시 — 야간·휴무 규칙 미확정(작업항목 명시), 저장 시간 그대로 표시
  - 신고 버튼은 Issue #12(오류·신고 진입) 범위로 이연

## 사진 서빙

- `GET /photos/**` — `PhotoServeController`. `app.photo-dir` 로컬 스토리지 서빙(운영은 S3+CDN 교체)
- 보안: root 이탈·심볼릭 링크 차단(NOFOLLOW_LINKS), `storage_key`가 PUBLISHED 샵+공개 동에 연결된 경우만 제공(비공개 샵 사진 URL 직접 접근 차단)
- Vite dev proxy에 `/photos` 추가

## 동기화 규칙 (완료 기준 대응)

- 마커↔목록: 단일 `selectedId` — 양방향 동기화
- 필터 변경 → 지도 마커+목록 동시 갱신 (동일 `/api/shops?dong=` 응답)
- 동 필터 URL은 `/dong/:code` 경로(`?dong=` 구 링크는 읽기만 지원). 검색어는 클라이언트 필터(이름·동·주소) — 목록·마커·건수·지도 범위에 동일 적용
- 상세 상단·하단 모두 `← 목록으로` 제공(동 필터 유지), 미니 지도 아래 `https://map.kakao.com/link/map/{이름},{lat},{lng}` 외부 링크
- 전화 CTA는 번호 존재 시 항상 `tel:` 링크(데모 0507-0000 포함 — 오발신 억제 제거, 검수용)
- 동 버튼·초기 로드 시 `MapProvider.fitBounds`로 지도 범위를 결과 좌표에 맞춤. 단일 업소는 level 4 + panTo, 0개/무좌표면 현재 뷰 유지
- 목록에서 벗어난 선택 자동 해제
- GPS 권한 없이 동 필터·지도 탐색 동작
- 테마: `theme.ts` auto/light/dark + `ThemeToggle` 구현 보존 — 현재는 `applyTheme('light')` 핀 + 토글 미마운트로 다크 일시 비노출(복원: `initTheme()` + `<ThemeToggle />` 재배치)
- 목록 로딩은 스켈레톤 shimmer 행(4개) — reduced-motion 시 정지, 3초+ 지연 시 느림 안내 유지
- 단일 페이지 레이아웃: `.home`이 `height:100dvh` flex column + `overflow:hidden` — 페이지 자체 스크롤 없음. `.topnav`(로고+검색창+`.zone-toggle`+동 칩, flex-wrap) 아래 `.workspace`가 남은 뷰포트를 채움. 히어로 카피(LOCAL DISCOVERY/내 주변 힐링)는 제거, `/`와 `/map` 모두 동일 nav. 모바일: `.map-col`이 남은 높이 전부 차지(좌우 패딩·보더·radius 없이 전폭), 목록은 3행 높이(`max-height:266px`, `margin:0 8px 8px`)로 제한하고 나머지는 내부 스크롤. `.zone-toggle`로 동 칩 접기(v-show, 지도·목록 유지, 데스크톱에선 토글 숨김)
- 데스크톱(≥1024px): `.workspace` grid `minmax(0,1fr) 400px` — 좌측 지도 전체 높이(grid stretch → `.map-col` auto, flex chain으로 `.map-wrap`까지 채움), 우측 `.shop-results` 독립 스크롤. 목록 hover 시 `select(id, scroll=false)` → 지도 panTo + 정보 카드 미리보기(`previewInfo`), mouseleave는 `select(null)` → `hidePreview`. 마커 클릭으로 열린 카드는 pinned — 같은 샵의 미리보기만 차단하고 다른 샵 hover 시엔 미리보기로 전환(`infoId` 추적, `hideInfo`에서 `infoPinned`·`infoId` 리셋). 마커 자체 hover도 미리보기 표시. 사진 마커는 녹색 보더+흰 링, 포커스된 마커는 `.active`(확대+앰버 링)로 강조
- 상세는 모든 뷰포트에서 페이지 이동 대신 좌측 오프캔바스(`.detail-panel`, scrim+slide-in, ✕/ESC/배경 클릭/`close` 이벤트로 닫기). `openShop`이 오프캔바스 열고 `ShopList` 행 링크는 `<RouterLink>`가 아닌 plain `<a>` — RouterLink의 자체 navigate 리스너가 preventDefault보다 먼저 실행돼 라우트가 바뀌고 패널이 언마운트되는 버그가 있었음. plain 클릭은 `preventDefault` 후 select emit, 수식키 클릭은 네이티브 새 탭으로 `/shops/:id` 오픈. `/shops/:id` 라우트는 직접 진입·공유용으로 유지. 상세 본문은 `ShopDetailBody.vue`로 추출(`panel` prop 시 뒤로가기 링크 → close 버튼, `.call` fixed → static)하고 `ShopDetailView`는 얇은 래퍼

## 테스트

`vitest` 14개: 스토어(필터·선택·선택해제·로드), 컴포넌트(목록클릭→포커스, 마커클릭→목록강조, 마커 갱신), 상세(필수필드·테스트번호 tel 차단·404·사진없음·긴소개·시간포맷·라우트 변경).

빌드: `vite build` 통과.

## 오류·상태 처리 (Issue #12)

- 지도 실패: `MapView` fallback(아이콘+안내+재시도) — 목록 정상 동작(SCR-U-05). provider 비동기 주입은 `watch`로 마운트
- 빈 결과: 아이콘+안내+"다른 동 선택" 힌트+"전체 지역 보기"(SCR-U-03). `store.error` 있으면 빈결과 미노출(오류 우선)
- 느린 네트워크: 3초 경과 시 "네트워크가 느립니다" 안내
- 네트워크 오류: 상단 배너+재시도(지역·샵 모두 재호출). `loadRegions`도 error 반영
- 요청 경합: `_reqSeq`로 늦게 도착한 이전 동 응답 무시
- 위치 거부: 배너 "위치 권한이 거부되었습니다. 동 버튼으로 직접 선택"(SCR-U-04) — 미지원 환경 동일
- 필터 복원: `?dong=` 쿼리 양방향 동기화 — 뒤로가기·새로고침·공유 복원. 상세「목록으로」도 쿼리 보존. URL에 GPS·개인정보 미포함
- 가상 데모: `DemoBanner` 전역(App.vue) + title/og 메타 "(가상 데모)" 명시, `robots noindex`
- `og:image` 미설정 — 절대 URL 필요, 도메인 미확정 → Issue #19(배포)에서 처리

## PWA (Issue #13)

- `public/manifest.webmanifest`: name "마사지샵 지도"(지역명 없음)·short "샵지도"·start_url `/`·scope `/`·display standalone·theme `#3B7C5F`
- 아이콘: `icon-192.png`, `icon-512.png`, `icon-maskable-512.png` (public/, 프로그램 생성 placeholder — 실제 로고는 발주자 확정 후 교체)
- `index.html`: manifest·apple-touch-icon·apple-mobile-web-app-capable·theme-color
- `sw.js` 최소 서비스 워커 등록(main.ts) — Android 설치 조건. 캐시 전략·관리자 제외는 Issue #14
- `InstallHint.vue`: iOS(수동 안내: 공유→홈 화면에 추가)·iPadOS(Macintosh+maxTouchPoints)·Android(beforeinstallprompt→prompt, 취소 시 배너 유지)·standalone 감지·dismiss localStorage
- 관리자 제외: 관리자 웹은 별도 엔트리/호스트로 분리 예정 — manifest 링크는 사용자 번들에만 (Issue #14·16에서 확정)
- HTTPS는 배포(#19) 범위 — 로컬 dev는 localhost 허용, 실기기 검수는 HTTPS 배포 후

## 서비스 워커 캐시 (Issue #14)

- `public/sw.js` v2: `healingmap-static-v{N}` 버전 캐시, activate 시 `healingmap-*` 구버전만 삭제
- 캐시 허용: `/assets/**`(해시 정적), `icon-*.png`, `manifest.webmanifest` — cache-first + `res.ok` 게이트 + `waitUntil`
- 내비게이션: network-first → 오프라인 시 캐시 `/` (res.ok만 저장). `/admin`·`/api` 내비게이션은 캐시 완전 제외
- 캐시 금지: `/api/*`(샵·관리자), `/photos/*`, `/admin*`, 외부 origin(지도 타일) — 숨김 샵·변동 전화 재노출 방지
- 갱신: `reg.waiting` 즉시 통지 + `updatefound`/`statechange` + `visibilitychange`·1시간 주기 `reg.update()` → `sw-update` 이벤트 → App.vue 토스트 "새 버전 — 새로고침"
- 오프라인: `navigator.onLine`+online/offline 이벤트 → "오프라인 상태, 최신 아닐 수 있음" 배너 (오인 방지)
- 테스트: sw.js 샌드박스 평가 8건(캐시 규칙·비OK 미저장·관리자 제외·버전 정리)

## 접근성·반응형·지원표 (Issue #15)

- 전역 `src/style.css` (main.ts import): `:focus-visible` 아웃라인, 360px 이하 동 버튼 폰트/패딩 축소+`min-width:44px` 유지
- 터치 타깃: 동 필터·위치·재시도·필터초기화·설치·닫기·상세 복귀 버튼 모두 `min-height/width ≥44px`
- ARIA: 동 필터 `aria-pressed`, 샵 목록 `aria-live=polite`+`aria-label`+선택 `aria-current`, 오류 배너 `role=alert`, 지도 실패 `role=status`, 데모 배너 `role=note`, 장식 아이콘·이모지 `aria-hidden`
- 키보드: 목록 항목은 링크만 포커스 대상(중첩 포커스 방지) — Enter=상세 이동(네이티브), Space=선택(마커 포커스)
- 대비: 본문 #1f2937, 보조 텍스트·주소·전화·힌트·notfound #767676 이상(WCAG AA 4.5:1), 느림 안내 #92400e
- 레이아웃: 홈·상세 `max-width:560px` 중앙 컬럼 — 데스크톱 과도 확장 방지
- 상세 상태: `role=status` 로딩, 404(비공개 포함) vs 네트워크 오류 분리(`role=alert`+재시도), 고정 전화 버튼 가림 방지 스페이서는 콘텐츠 최하단
- 설치 배너: 카카오톡·네이버·라인·인스타·페북 인앱 UA 감지 시 비표시
- 지원표: `docs/support-matrix.md` — 320~560px, iOS16+, Chrome110+, 삼성인터넷 최신, 인앱 제한, IE/구형 WebView 미지원. 실기기 설치·갱신 검증은 #19(HTTPS 배포) 후 기록
