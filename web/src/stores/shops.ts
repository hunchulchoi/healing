import { defineStore } from 'pinia';
import { fetchRegions, fetchShops, type Region, type ShopListItem } from '../api';

export const useShopsStore = defineStore('shops', {
  state: () => ({
    regions: [] as Region[],
    shops: [] as ShopListItem[],
    dongCode: undefined as string | undefined,
    query: '',
    selectedId: null as number | null,
    selectScroll: true as boolean,
    loading: false,
    slow: false,
    error: null as string | null,
    _reqSeq: 0,
  }),
  getters: {
    selected: (s) => s.shops.find((x) => x.id === s.selectedId) ?? null,
    dongs: (s) => s.regions.filter((r) => r.level === 'dong'),
    visibleShops: (s) => {
      const q = s.query.trim().toLowerCase();
      if (!q) return s.shops;
      return s.shops.filter((x) =>
        [x.name, x.dong_name, x.address, x.road_address]
          .some((f) => (f ?? '').toLowerCase().includes(q)));
    },
  },
  actions: {
    async loadRegions() {
      try {
        this.regions = await fetchRegions();
      } catch (e) {
        this.error = e instanceof Error ? e.message : 'load failed';
      }
    },
    async loadShops() {
      this.loading = true;
      this.error = null;
      const reqId = ++this._reqSeq; // 빠른 필터 변경 시 늦게 도착한 응답 무시
      const slowTimer = setTimeout(() => { this.slow = true; }, 3000); // 느린 네트워크 안내
      try {
        const shops = await fetchShops(this.dongCode);
        if (reqId !== this._reqSeq) return; // stale
        this.shops = shops;
        if (this.selectedId != null && !this.shops.some((x) => x.id === this.selectedId)) {
          this.selectedId = null;
        }
      } catch (e) {
        if (reqId === this._reqSeq) this.error = e instanceof Error ? e.message : 'load failed';
      } finally {
        clearTimeout(slowTimer);
        if (reqId === this._reqSeq) {
          this.loading = false;
          this.slow = false;
        }
      }
    },
    async setDong(code?: string) {
      this.dongCode = code || undefined;
      await this.loadShops();
    },
    select(id: number | null, scroll = true) {
      this.selectedId = id;
      this.selectScroll = scroll;
    },
  },
});
