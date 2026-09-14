import { defineStore } from 'pinia';
import { fetchRegions, fetchShops, type Region, type ShopListItem } from '../api';

export const useShopsStore = defineStore('shops', {
  state: () => ({
    regions: [] as Region[],
    shops: [] as ShopListItem[],
    dongCode: undefined as string | undefined,
    selectedId: null as number | null,
    loading: false,
    error: null as string | null,
  }),
  getters: {
    selected: (s) => s.shops.find((x) => x.id === s.selectedId) ?? null,
    dongs: (s) => s.regions.filter((r) => r.level === 'dong'),
  },
  actions: {
    async loadRegions() {
      this.regions = await fetchRegions();
    },
    async loadShops() {
      this.loading = true;
      this.error = null;
      try {
        this.shops = await fetchShops(this.dongCode);
        if (this.selectedId != null && !this.shops.some((x) => x.id === this.selectedId)) {
          this.selectedId = null;
        }
      } catch (e) {
        this.error = e instanceof Error ? e.message : 'load failed';
      } finally {
        this.loading = false;
      }
    },
    async setDong(code?: string) {
      this.dongCode = code || undefined;
      await this.loadShops();
    },
    select(id: number | null) {
      this.selectedId = id;
    },
  },
});
