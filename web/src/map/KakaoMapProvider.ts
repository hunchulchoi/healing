import type { ShopListItem } from '../api';
import type { MapProvider } from './MapProvider';

declare global {
  interface Window { kakao?: any }
}

// 카카오 지도 Web SDK 어댑터. 키는 VITE_KAKAO_MAP_KEY — JS 키(도메인 제한) 사용, 비밀키 아님.
export function photoMarkerContent(s: ShopListItem): string {
  const title = s.name.replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]!);
  return `<img class="photo-marker" src="/photos/${s.photo}" alt="${title}" title="${title}">`;
}

export class KakaoMapProvider implements MapProvider {
  private map: any = null;
  private markers = new Map<number, any>();
  private selectCb: (id: number) => void = () => {};

  constructor(private key: string) {}

  async mount(el: HTMLElement): Promise<void> {
    await this.loadSdk();
    const kakao = window.kakao;
    this.map = new kakao.maps.Map(el, {
      center: new kakao.maps.LatLng(37.65, 126.77), // 기본 중심(일산) — Q-04 기본 지역 미확정
      level: 5,
    });
  }

  setMarkers(shops: ShopListItem[]): void {
    const kakao = window.kakao;
    this.markers.forEach((m) => m.setMap(null));
    this.markers.clear();
    for (const s of shops) {
      if (s.lat == null || s.lng == null) continue;
      const position = new kakao.maps.LatLng(s.lat, s.lng);
      if (s.photo) {
        const el = document.createElement('div');
        el.innerHTML = photoMarkerContent(s);
        el.addEventListener('click', () => this.selectCb(s.id));
        const overlay = new kakao.maps.CustomOverlay({ map: this.map, position, content: el });
        this.markers.set(s.id, overlay);
        continue;
      }
      const marker = new kakao.maps.Marker({
        map: this.map,
        position,
        title: s.name,
      });
      kakao.maps.event.addListener(marker, 'click', () => this.selectCb(s.id));
      this.markers.set(s.id, marker);
    }
  }

  fitBounds(shops: ShopListItem[]): void {
    if (!this.map) return;
    const kakao = window.kakao;
    const pts = shops.filter((s) => s.lat != null && s.lng != null);
    if (pts.length === 0) return;
    if (pts.length === 1) {
      this.map.setLevel(4);
      this.map.panTo(new kakao.maps.LatLng(pts[0].lat, pts[0].lng));
      return;
    }
    const bounds = new kakao.maps.LatLngBounds();
    pts.forEach((s) => bounds.extend(new kakao.maps.LatLng(s.lat, s.lng)));
    this.map.setBounds(bounds, 48, 48, 48, 48);
  }

  focus(shopId: number): void {
    const marker = this.markers.get(shopId);
    if (!marker || !this.map) return;
    this.map.panTo(marker.getPosition());
  }

  onMarkerSelect(cb: (id: number) => void): void {
    this.selectCb = cb;
  }

  destroy(): void {
    this.markers.clear();
    this.map = null;
  }

  private loadSdk(): Promise<void> {
    if (window.kakao?.maps) return Promise.resolve();
    return new Promise((resolve, reject) => {
      const s = document.createElement('script');
      s.src = `https://dapi.kakao.com/v2/maps/sdk.js?appkey=${this.key}&autoload=false`;
      s.onload = () => window.kakao.maps.load(() => resolve());
      s.onerror = () => reject(new Error('kakao sdk load failed'));
      document.head.appendChild(s);
    });
  }
}
