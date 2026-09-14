import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createPinia, setActivePinia } from 'pinia';
import { useShopsStore } from '../shops';

vi.mock('../../api', () => ({
  fetchRegions: vi.fn(async () => [
    { id: 1, code: '41281110', name: '마두동', level: 'dong' },
    { id: 2, code: '41461530', name: '금촌동', level: 'dong' },
  ]),
  fetchShops: vi.fn(async (dong?: string) =>
    dong === '41281110'
      ? [{ id: 10, name: '가상테라피A', lat: 37.65, lng: 126.77, dong_code: '41281110' }]
      : [
          { id: 10, name: '가상테라피A', lat: 37.65, lng: 126.77, dong_code: '41281110' },
          { id: 11, name: '가상스웨디시B', lat: 37.76, lng: 126.77, dong_code: '41461530' },
        ]),
}));

import { fetchShops } from '../../api';

describe('shops store', () => {
  beforeEach(() => setActivePinia(createPinia()));

  it('loads all shops without filter', async () => {
    const s = useShopsStore();
    await s.loadShops();
    expect(s.shops).toHaveLength(2);
    expect(fetchShops).toHaveBeenCalledWith(undefined);
  });

  it('dong filter reloads and narrows list', async () => {
    const s = useShopsStore();
    await s.loadShops();
    await s.setDong('41281110');
    expect(s.shops).toHaveLength(1);
    expect(s.shops[0].dong_code).toBe('41281110');
  });

  it('select marks shop for map/list sync', async () => {
    const s = useShopsStore();
    await s.loadShops();
    s.select(11);
    expect(s.selectedId).toBe(11);
    expect(s.selected?.name).toBe('가상스웨디시B');
  });

  it('changing dong clears selection if selected shop leaves result', async () => {
    const s = useShopsStore();
    await s.loadShops();
    s.select(11); // 금촌동 샵
    await s.setDong('41281110');
    expect(s.selectedId).toBeNull();
  });
});
