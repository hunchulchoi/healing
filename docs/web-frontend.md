# 웹 프런트엔드 구현 (Issue #10)

기준: `docs/screen-design.md` SCR-U-01~02, `docs/requirements.md` REQ-U-01·02·03·06·11·13

## 스택

- `web/` — Vue 3 + TypeScript + Vite + Pinia + Vue Router + Vitest
- 지도: `MapProvider` 인터페이스 → `KakaoMapProvider` (VITE_KAKAO_MAP_KEY, JS 키·도메인 제한)

## 구조

- `stores/shops.ts` — regions/shops/dongCode/selectedId/loading/error. `setDong` 재조회 + 선택 해제, `select` 공유 상태
- `components/MapView.vue` — provider 마운트, shops 변경→setMarkers, selectedId→focus, marker click→store.select, SDK 실패 시 목록 fallback(SCR-U-05)
- `components/ShopList.vue` — 항목 클릭→select(마커 포커스), 링크→상세, 빈 결과 문구
- `components/DongFilter.vue` — 전체/동 버튼, 선택 시 지도·목록 동시 갱신
- `views/HomeView.vue` — 홈. 위치 버튼 ⊕: 기기 위치로 지도 중심 이동만(서버 전송 없음, EX-09). 키 없으면 provider=null → 목록만
- `views/ShopDetailView.vue` — 이름·주소·전화 링크·목록 복귀. 비공개/미존재 → "찾을 수 없는 페이지"

## 동기화 규칙 (완료 기준 대응)

- 마커↔목록: 단일 `selectedId` — 양방향 동기화
- 필터 변경 → 지도 마커+목록 동시 갱신 (동일 `/api/shops?dong=` 응답)
- 목록에서 벗어난 선택 자동 해제
- GPS 권한 없이 동 필터·지도 탐색 동작

## 테스트

`vitest` 7개: 스토어(필터·선택·선택해제·로드), 컴포넌트(목록클릭→포커스, 마커클릭→목록강조, 마커 갱신).

빌드: `vite build` 통과.
