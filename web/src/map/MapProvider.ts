import type { ShopListItem } from '../api';

// 지도 SDK 추상화 — 카카오 구현은 KakaoMapProvider, 테스트는 fake 주입.
// 지도 키 없을 때는 provider를 만들지 않고 목록만 표시(SCR-U-05).
export interface MapProvider {
  mount(el: HTMLElement): Promise<void>;
  setMarkers(shops: ShopListItem[]): void;
  fitBounds(shops: ShopListItem[]): void;
  focus(shopId: number): void;
  // 호버 미리보기 정보 카드 — 마커 클릭으로 고정된 카드가 있으면 무시
  previewInfo(shopId: number): void;
  hidePreview(): void;
  onMarkerSelect(cb: (shopId: number) => void): void;
  onInfoSelect(cb: (shopId: number) => void): void;
  destroy(): void;
}
