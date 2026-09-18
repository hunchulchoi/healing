import { afterEach, describe, expect, it, vi } from 'vitest';
import { mount, flushPromises } from '@vue/test-utils';
import { createPinia, setActivePinia } from 'pinia';
import { createRouter, createMemoryHistory } from 'vue-router';
import ShopDetailView from '../ShopDetailView.vue';
import type { ShopDetail } from '../../api';

const baseShop: ShopDetail = {
  id: 1, name: '가상테라피A', intro: '가상 소개 문구',
  address: '경기도 고양시 일산동구 가상로 100, 2층',
  road_address: '경기도 고양시 일산동구 가상로 100',
  lat: 37.65, lng: 126.77, phone: '02-1234-5678', dong_code: '41281110',
  dong_name: '마두동',
  photos: [
    { storage_key: 'seed/p1.jpg', alt_text: '내부', is_primary: true },
    { storage_key: 'seed/p2.jpg', alt_text: '외부', is_primary: false },
  ],
  hours: [
    { dayOfWeek: 0, openTime: '12:00', closeTime: '22:00', isClosed: false, note: null },
    { dayOfWeek: 1, openTime: '11:00', closeTime: '23:00', isClosed: false, note: null },
    { dayOfWeek: 3, openTime: null, closeTime: null, isClosed: true, note: '정기휴무' },
  ],
};

vi.mock('../../api', () => ({
  fetchShop: vi.fn(async () => baseShop),
}));

function createTestRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: { template: '<div />' } },
      { path: '/map', component: { template: '<div />' } },
      { path: '/shops/:id', component: ShopDetailView },
    ],
  });
}

afterEach(async () => {
  const { fetchShop } = await import('../../api');
  vi.mocked(fetchShop).mockReset();
  vi.mocked(fetchShop).mockResolvedValue(baseShop);
});

async function render(routeId = '1') {
  setActivePinia(createPinia());
  const router = createTestRouter();
  router.push('/shops/' + routeId);
  await router.isReady();
  const w = mount(ShopDetailView, { global: { plugins: [router] } });
  await flushPromises();
  return { w, router };
}

describe('ShopDetailView', () => {
  it('renders required fields', async () => {
    const { w } = await render();
    expect(w.text()).toContain('가상테라피A');
    expect(w.text()).toContain('가상로 100');
    expect(w.text()).toContain('마두동');
    expect(w.text()).toContain('가상 소개 문구');
    expect(w.text()).toContain('정기휴무');
    expect(w.text()).toContain('11:00 ~ 23:00');
    expect(w.findAll('.photo').length).toBe(2);
    expect(w.find('a.call').attributes('href')).toBe('tel:02-1234-5678');
    expect(w.find('.back').attributes('href')).toBe('/map');
    expect(w.find('.back-top').exists()).toBe(true);
    expect(w.find('.back-top').attributes('href')).toBe('/map');
    const ext = w.find('.ext-map');
    expect(ext.exists()).toBe(true);
    expect(ext.attributes('href')).toContain('https://map.kakao.com/link/map/');
    expect(ext.attributes('href')).toContain('37.65');
    expect(ext.attributes('href')).toContain('126.77');
  });

  it('renders the kakao map link as a distinct secondary button', async () => {
    const { w } = await render();
    const ext = w.find('.ext-map');
    expect(ext.classes()).toContain('ext-map-btn');
    expect(ext.text()).toContain('카카오맵 열기');
    expect(ext.classes()).not.toContain('call');
  });

  it('shows phone icon in the call CTA', async () => {
    const { w } = await render();
    expect(w.find('a.call').text()).toContain('📞');
  });

  it('renders a tel: call CTA even for demo test numbers', async () => {
    const { fetchShop } = await import('../../api');
    vi.mocked(fetchShop).mockResolvedValueOnce({ ...baseShop, phone: '0507-0000-0001' });
    const { w } = await render();
    expect(w.find('a.call').attributes('href')).toBe('tel:0507-0000-0001');
  });

  it('shows not-found for hidden shop and provides back button', async () => {
    const { fetchShop } = await import('../../api');
    vi.mocked(fetchShop).mockRejectedValueOnce(new Error('404'));
    const { w } = await render('999');
    expect(w.text()).toContain('찾을 수 없는 페이지');
    expect(w.find('.back-btn').attributes('href')).toBe('/map');
  });

  it('handles shop without photos or intro', async () => {
    const { fetchShop } = await import('../../api');
    vi.mocked(fetchShop).mockResolvedValueOnce({ ...baseShop, photos: [], intro: undefined });
    const { w } = await render();
    expect(w.text()).toContain('등록된 사진이 없습니다');
  });

  it('preserves line breaks and wraps a long introduction', async () => {
    const longIntro = `첫 줄\n${'긴소개'.repeat(200)}`;
    const { fetchShop } = await import('../../api');
    vi.mocked(fetchShop).mockResolvedValueOnce({ ...baseShop, intro: longIntro });
    const { w } = await render();
    expect(w.find('.intro p').text()).toBe(longIntro);
  });

  it('formats time strings without seconds (e.g. HH:mm:ss -> HH:mm)', async () => {
    const { fetchShop } = await import('../../api');
    vi.mocked(fetchShop).mockResolvedValueOnce({
      ...baseShop,
      hours: [
        { dayOfWeek: 1, openTime: '09:30:00', closeTime: '21:45:00', isClosed: false, note: null },
      ],
    });
    const { w } = await render();
    expect(w.text()).toContain('09:30 ~ 21:45');
    expect(w.text()).not.toContain('09:30:00');
  });

  it('shows loading then content', async () => {
    const { fetchShop } = await import('../../api');
    let resolveIt: (v: any) => void;
    vi.mocked(fetchShop).mockReturnValueOnce(new Promise((r) => { resolveIt = r; }));
    const { w } = await render();
    expect(w.text()).toContain('불러오는 중');
    resolveIt!(baseShop);
    await flushPromises();
    expect(w.text()).toContain('가상테라피A');
  });

  it('network error shows retry (not 404 page)', async () => {
    const { fetchShop } = await import('../../api');
    vi.mocked(fetchShop).mockRejectedValueOnce(new Error('fetch failed'));
    const { w } = await render();
    expect(w.text()).toContain('오류가 발생했습니다');
    expect(w.text()).not.toContain('찾을 수 없는 페이지');
    // 재시도 성공 시 내용 표시
    await w.find('.retry-btn').trigger('click');
    await flushPromises();
    expect(w.text()).toContain('가상테라피A');
  });

  it('reacts to route param changes', async () => {
    const { fetchShop } = await import('../../api');
    const { w, router } = await render('1');
    expect(w.text()).toContain('가상테라피A');

    vi.mocked(fetchShop).mockResolvedValueOnce({
      ...baseShop,
      id: 2,
      name: '가상스웨디시B',
    });
    await router.push('/shops/2');
    await flushPromises();
    expect(w.text()).toContain('가상스웨디시B');
  });
});
