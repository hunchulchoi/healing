import type { ShopListItem } from '../api';
import type { MapProvider } from './MapProvider';

declare global {
  interface Window { kakao?: any }
}

// 카카오 지도 Web SDK 어댑터. 키는 VITE_KAKAO_MAP_KEY — JS 키(도메인 제한) 사용, 비밀키 아님.
function esc(s: string): string {
  return s.replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]!);
}

export function photoMarkerContent(s: ShopListItem): string {
  const title = esc(s.name);
  return `<img class="photo-marker" src="/photos/${s.photo}" alt="${title}" title="${title}">`;
}

// 마커 클릭 시 표시되는 정보 카드 — 카드 클릭이 상세 진입(onInfoSelect)
export function infoCardContent(s: ShopListItem): string {
  return `<button type="button" class="info-card"><strong>${esc(s.name)}</strong>` +
    `<span>${esc(s.dong_name)}</span><span>📞 ${esc(s.phone)}</span>` +
    `<em>상세 보기 →</em></button>`;
}

export class KakaoMapProvider implements MapProvider {
  private map: any = null;
  private markers = new Map<number, any>();
  private markerEls = new Map<number, HTMLElement>();
  private shops = new Map<number, ShopListItem>();
  private infoOverlay: any = null;
  private infoPinned = false; // 마커 클릭으로 고정된 카드 — 같은 카드의 호버 미리보기만 차단
  private infoId: number | null = null;
  private selectCb: (id: number) => void = () => {};
  private infoCb: (id: number) => void = () => {};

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
    // mount 완료 전 호출 시 kakao.maps.LatLng 미존재(autoload=false 지연 로딩)
    if (!this.map) return;
    const kakao = window.kakao;
    this.markers.forEach((m) => m.setMap(null));
    this.markers.clear();
    this.markerEls.clear();
    this.shops.clear();
    this.hideInfo();
    for (const s of shops) {
      this.shops.set(s.id, s);
      if (s.lat == null || s.lng == null) continue;
      const position = new kakao.maps.LatLng(s.lat, s.lng);
      if (s.photo) {
        const el = document.createElement('div');
        el.innerHTML = photoMarkerContent(s);
        el.addEventListener('click', () => this.pick(s.id));
        el.addEventListener('mouseenter', () => this.previewInfo(s.id));
        el.addEventListener('mouseleave', () => this.hidePreview());
        const overlay = new kakao.maps.CustomOverlay({
          map: this.map, position, content: el,
          xAnchor: 0.5, yAnchor: 0.5, // 사진 중심이 좌표에 오도록
        });
        this.markers.set(s.id, overlay);
        this.markerEls.set(s.id, el);
        continue;
      }
      const marker = new kakao.maps.Marker({
        map: this.map,
        position,
        title: s.name,
      });
      kakao.maps.event.addListener(marker, 'click', () => this.pick(s.id));
      kakao.maps.event.addListener(marker, 'mouseover', () => this.previewInfo(s.id));
      kakao.maps.event.addListener(marker, 'mouseout', () => this.hidePreview());
      this.markers.set(s.id, marker);
    }
  }

  // 마커 클릭: 목록 선택(=스크롤 포커스) + 정보 카드 고정. 상세 진입은 카드 클릭.
  private pick(id: number): void {
    this.selectCb(id);
    this.showInfo(id);
    this.infoPinned = true;
  }

  // 목록·마커 호버 미리보기 — 같은 샵의 고정 카드만 유지, 다른 샵은 미리보기로 전환
  previewInfo(id: number): void {
    if (this.infoPinned && this.infoId === id) return;
    this.infoPinned = false;
    this.showInfo(id);
  }

  hidePreview(): void {
    if (!this.infoPinned) this.hideInfo();
  }

  private showInfo(id: number): void {
    const kakao = window.kakao;
    const s = this.shops.get(id);
    const marker = this.markers.get(id);
    if (!s || !marker || !this.map) return;
    this.hideInfo();
    const el = document.createElement('div');
    el.innerHTML = infoCardContent(s);
    el.addEventListener('click', () => this.infoCb(id));
    this.infoId = id;
    this.infoOverlay = new kakao.maps.CustomOverlay({
      map: this.map,
      position: marker.getPosition(),
      content: el,
      xAnchor: 0.5,
      yAnchor: 1.4, // 마커(44px) 위에 카드 하단이 오도록
      zIndex: 10,
    });
  }

  private hideInfo(): void {
    this.infoOverlay?.setMap(null);
    this.infoOverlay = null;
    this.infoPinned = false;
    this.infoId = null;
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
    // 선택된 사진 마커 강조 — 지도 위에서 잘 보이도록
    this.markerEls.forEach((el, id) => {
      el.querySelector('.photo-marker')?.classList.toggle('active', id === shopId);
    });
    this.map.panTo(marker.getPosition());
  }

  onMarkerSelect(cb: (id: number) => void): void {
    this.selectCb = cb;
  }

  onInfoSelect(cb: (id: number) => void): void {
    this.infoCb = cb;
  }

  destroy(): void {
    this.hideInfo();
    this.markers.clear();
    this.markerEls.clear();
    this.map = null;
  }

  private loadSdk(): Promise<void> {
    // autoload=false: kakao.maps 객체는 있어도 LatLng 등 생성자는 maps.load() 후에만 존재
    if (window.kakao?.maps?.LatLng) return Promise.resolve();
    return new Promise((resolve, reject) => {
      if (window.kakao?.maps?.load) {
        window.kakao.maps.load(() => resolve()); // 스크립트 로드됨, 라이브러리 초기화만 필요
        return;
      }
      const s = document.createElement('script');
      s.src = `https://dapi.kakao.com/v2/maps/sdk.js?appkey=${this.key}&autoload=false`;
      s.onload = () => window.kakao.maps.load(() => resolve());
      s.onerror = () => reject(new Error('kakao sdk load failed'));
      document.head.appendChild(s);
    });
  }
}
