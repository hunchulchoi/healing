import { describe, expect, it, vi, beforeEach } from 'vitest';
import { mount, flushPromises } from '@vue/test-utils';
import { createPinia, setActivePinia } from 'pinia';
import { createRouter, createMemoryHistory } from 'vue-router';
import ShopList from '../ShopList.vue';
import MapView from '../MapView.vue';
import DemoBanner from '../DemoBanner.vue';
import HomeView from '../../views/HomeView.vue';
import { useShopsStore } from '../../stores/shops';
import type { MapProvider } from '../../map/MapProvider';

vi.mock('../../api', () => ({
  fetchRegions: vi.fn(async () => [
    { id: 1, code: '41', name: '경기', level: 'sido' },
    { id: 2, code: '41281110', name: '마두동', level: 'dong', parent_id: 1 },
  ]),
  fetchShops: vi.fn(async () => []),
  fetchShop: vi.fn(async () => ({
    id: 1, name: '가상테라피A', intro: '소개', address: 'a', road_address: 'a',
    lat: null, lng: null, phone: '0507-1', dong_code: '1', dong_name: '마두동',
    photos: [], hours: [],
  })),
}));

function stubDesktop(matches: boolean) {
  vi.stubGlobal('matchMedia', vi.fn(() => ({
    matches,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  })));
}

function fakeProvider(overrides: Partial<MapProvider> = {}): MapProvider {
  return {
    mount: vi.fn(async () => {}),
    setMarkers: vi.fn(),
    fitBounds: vi.fn(),
    focus: vi.fn(),
    previewInfo: vi.fn(),
    hidePreview: vi.fn(),
    onMarkerSelect: vi.fn(),
    onInfoSelect: vi.fn(),
    destroy: vi.fn(),
    ...overrides,
  };
}

beforeEach(() => setActivePinia(createPinia()));

describe('empty result (SCR-U-03)', () => {
  it('shows empty notice + reset suggestion when filtered', async () => {
    const store = useShopsStore();
    store.dongCode = '41281110';
    store.shops = [];
    const w = mount(ShopList, { global: { stubs: { RouterLink: true } } });
    expect(w.text()).toContain('공개된 샵이 없습니다');
    expect(w.find('.reset-filter').exists()).toBe(true);
  });

  it('reset button clears dong filter', async () => {
    const store = useShopsStore();
    store.dongCode = '41281110';
    const spy = vi.spyOn(store, 'setDong').mockResolvedValue(undefined);
    const w = mount(ShopList, { global: { stubs: { RouterLink: true } } });
    await w.find('.reset-filter').trigger('click');
    expect(spy).toHaveBeenCalledWith(undefined);
  });
});

describe('slow / error network', () => {
  it('shows loading and slow-network notice', async () => {
    const store = useShopsStore();
    store.loading = true;
    store.slow = true;
    const w = mount(ShopList, { global: { stubs: { RouterLink: true } } });
    expect(w.text()).toContain('느립니다');
    expect(w.findAll('.skel-item').length).toBeGreaterThan(0);
  });

  it('shows error + retry in HomeView', async () => {
    const store = useShopsStore();
    const spy = vi.spyOn(store, 'loadShops').mockResolvedValue(undefined);
    store.error = 'network';
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/', component: HomeView }],
    });
    router.push('/');
    await router.isReady();
    const w = mount(HomeView, { global: { plugins: [router], stubs: { MapView: true } } });
    expect(w.text()).toContain('오류');
    await w.find('.retry').trigger('click');
    expect(spy).toHaveBeenCalled();
  });
});

describe('map failure retry (SCR-U-05)', () => {
  it('shows clearly labelled fake shop details when the map SDK is unavailable', () => {
    const w = mount(MapView, {
      props: { provider: null },
      global: { plugins: [createPinia()] },
    });
    expect(w.find('.demo-map').text()).toContain('마음정원 웰니스');
    expect(w.find('.demo-map').text()).toContain('0507-0000-0001');
    expect(w.find('.demo-map').text()).toContain('가상 데모 지도');
  });

  it('mounts when provider is injected asynchronously', async () => {
    const provider = fakeProvider();
    const w = mount(MapView, {
      props: { provider: null },
      global: { plugins: [createPinia()] },
    });
    await flushPromises();
    expect(provider.mount).not.toHaveBeenCalled();
    await w.setProps({ provider });
    await flushPromises();
    expect(provider.mount).toHaveBeenCalledTimes(1);
  });

  it('fallback shows retry and remounts provider', async () => {
    const provider = fakeProvider({ mount: vi.fn(async () => { throw new Error('sdk'); }) });
    const w = mount(MapView, {
      props: { provider },
      global: { plugins: [createPinia()] },
    });
    await flushPromises();
    expect(w.text()).toContain('지도를 불러오지 못했습니다');
    expect(w.find('.map-retry').exists()).toBe(true);
    // 재시도 시 mount 재호출
    (provider.mount as any).mockResolvedValueOnce(undefined);
    await w.find('.map-retry').trigger('click');
    await flushPromises();
    expect(provider.mount).toHaveBeenCalledTimes(2);
  });
});

describe('error suppresses empty state', () => {
  it('does not show empty notice when store.error set', async () => {
    const store = useShopsStore();
    store.error = 'network';
    store.shops = [];
    const w = mount(ShopList, { global: { stubs: { RouterLink: true } } });
    expect(w.text()).not.toContain('공개된 샵이 없습니다');
  });
});

describe('geo permission denial (SCR-U-04)', () => {
  it('shows guidance banner when geolocation fails', async () => {
    const geo = {
      getCurrentPosition: vi.fn((_ok: any, err: any) => err(new Error('denied'))),
    };
    vi.stubGlobal('navigator', { ...navigator, geolocation: geo });
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/', component: HomeView }],
    });
    router.push('/');
    await router.isReady();
    const w = mount(HomeView, { global: { plugins: [router], stubs: { MapView: true } } });
    await flushPromises();
    await w.find('.locate').trigger('click');
    await flushPromises();
    expect(w.text()).toContain('위치 권한이 거부되었습니다');
    w.unmount();
    vi.unstubAllGlobals();
  });
});

describe('demo banner + filter restore', () => {
  it('keeps brand nav and map above the shop list on the single-page layout', () => {
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: HomeView }] });
    const w = mount(HomeView, {
      global: { plugins: [router], stubs: { MapView: true, DongFilter: true, InstallHint: true, ShopList: true } },
    });

    expect(w.find('.discovery-intro').exists()).toBe(false); // 히어로 카피 제거 — 로고 nav만 남김
    expect(w.find('.topnav .brand').text()).toContain('힐링맵');
    expect(w.find('.map-area').exists()).toBe(true);
    expect(w.find('.shop-results').exists()).toBe(true);
    expect(w.find('.map-area').element.compareDocumentPosition(w.find('.shop-results').element) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    w.unmount();
  });

  it('demo banner states virtual data', () => {
    const w = mount(DemoBanner);
    expect(w.text()).toContain('가상 데모');
  });

  it('restores dong filter from /dong/:code path', async () => {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/', component: HomeView },
        { path: '/map', component: HomeView },
        { path: '/dong/:code', component: HomeView },
      ],
    });
    router.push('/dong/41281110');
    await router.isReady();
    const w = mount(HomeView, { global: { plugins: [router], stubs: { MapView: true } } });
    await flushPromises();
    const store = useShopsStore();
    expect(store.dongCode).toBe('41281110');
    w.unmount();
  });

  it('navigates to /dong/:code when a dong chip is selected', async () => {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/', component: HomeView },
        { path: '/map', component: HomeView },
        { path: '/dong/:code', component: HomeView },
      ],
    });
    router.push('/map');
    await router.isReady();
    const w = mount(HomeView, { global: { plugins: [router], stubs: { MapView: true } } });
    await flushPromises();
    const store = useShopsStore();
    await store.setDong('41461700');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/dong/41461700');
    w.unmount();
  });

  it('search input narrows the list by name/dong', async () => {
    setActivePinia(createPinia());
    const { fetchShops } = await import('../../api');
    vi.mocked(fetchShops).mockResolvedValueOnce([
      { id: 1, name: '가상테라피A', lat: null, lng: null, address: 'a', phone: '0507-1', dong_code: '1', dong_name: '마두동' },
      { id: 2, name: '가상스웨디시B', lat: null, lng: null, address: 'b', phone: '0507-2', dong_code: '2', dong_name: '금촌동' },
    ]);
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: HomeView }] });
    router.push('/');
    await router.isReady();
    const w = mount(HomeView, { global: { plugins: [router], stubs: { MapView: true, DongFilter: true, InstallHint: true } } });
    const input = w.find('.shop-search');
    expect(input.exists()).toBe(true);
    await input.setValue('테라피');
    await flushPromises();
    expect(w.findAll('.shop-item').length).toBe(1);
    expect(w.text()).toContain('가상테라피A');
    expect(w.text()).not.toContain('가상스웨디시B');
    w.unmount();
  });

  it('uses neutral "샵 목록" heading instead of recommendation copy', async () => {
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: HomeView }] });
    router.push('/');
    await router.isReady();
    const w = mount(HomeView, { global: { plugins: [router], stubs: { MapView: true, DongFilter: true, InstallHint: true, ShopList: true } } });
    expect(w.find('.results-heading').text()).toContain('샵 목록');
    expect(w.find('.results-heading').text()).not.toContain('추천');
    w.unmount();
  });

  it('shows the same brand nav on / and /map', async () => {
    const routes = [
      { path: '/', component: HomeView },
      { path: '/map', component: HomeView },
    ];
    for (const path of ['/', '/map']) {
      const router = createRouter({ history: createMemoryHistory(), routes });
      router.push(path);
      await router.isReady();
      const w = mount(HomeView, { global: { plugins: [router], stubs: { MapView: true, DongFilter: true, InstallHint: true, ShopList: true } } });
      const nav = w.find('.topnav');
      expect(nav.exists()).toBe(true);
      expect(nav.text()).toContain('힐링맵');
      expect(w.find('.discovery-intro').exists()).toBe(false);
      w.unmount();
    }
  });

  it('shows the current result count for the selected map/list dataset', () => {
    const store = useShopsStore();
    store.shops = [
      { id: 1, name: '가상A', lat: null, lng: null, address: 'a', phone: '0507-1', dong_code: '1', dong_name: '동' },
      { id: 2, name: '가상B', lat: null, lng: null, address: 'b', phone: '0507-2', dong_code: '1', dong_name: '동' },
    ];
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: HomeView }] });
    const w = mount(HomeView, { global: { plugins: [router], stubs: { MapView: true, DongFilter: true, InstallHint: true, ShopList: true } } });
    expect(w.find('.result-count').text()).toContain('2개');
    w.unmount();
  });

  it('renders photo thumbnail in list when shop has photo key', () => {
    const store = useShopsStore();
    store.shops = [
      { id: 1, name: '가상A', lat: null, lng: null, address: 'a', phone: '0507-1', dong_code: '1', dong_name: '동', photo: 'seed/shop-01.jpg' },
    ];
    const w = mount(ShopList, { global: { stubs: { RouterLink: { template: '<a><slot /></a>' } } } });
    const img = w.find('img.thumb');
    expect(img.exists()).toBe(true);
    expect(img.attributes('src')).toBe('/photos/seed/shop-01.jpg');
    w.unmount();
  });

  it('omits thumbnail when photo is null', () => {
    const store = useShopsStore();
    store.shops = [
      { id: 1, name: '가상A', lat: null, lng: null, address: 'a', phone: '0507-1', dong_code: '1', dong_name: '동', photo: null },
    ];
    const w = mount(ShopList, { global: { stubs: { RouterLink: true } } });
    expect(w.find('img.thumb').exists()).toBe(false);
    w.unmount();
  });

  it('shows a phone icon on the list phone row', () => {
    const store = useShopsStore();
    store.shops = [
      { id: 1, name: '가상A', lat: null, lng: null, address: 'a', phone: '0507-1', dong_code: '1', dong_name: '동' },
    ];
    const w = mount(ShopList, { global: { stubs: { RouterLink: { template: '<a><slot /></a>' } } } });
    expect(w.find('.phone').text()).toContain('📞');
    w.unmount();
  });

  it('attaches search and dong filter to the top nav', async () => {
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: HomeView }] });
    router.push('/');
    await router.isReady();
    const w = mount(HomeView, { global: { plugins: [router], stubs: { MapView: true, DongFilter: true, InstallHint: true, ShopList: true } } });
    expect(w.text()).not.toContain('어느 동');
    const nav = w.find('.topnav');
    expect(nav.exists()).toBe(true);
    expect(nav.find('.shop-search').exists()).toBe(true);
    expect(nav.find('dong-filter-stub').exists()).toBe(true);
    expect(nav.find('.zone-toggle').exists()).toBe(true);
    expect(w.find('.map-col .map-panel').exists()).toBe(true);
    w.unmount();
  });

  it('groups map column and list under a workspace for side-by-side layout', async () => {
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: HomeView }] });
    router.push('/');
    await router.isReady();
    const w = mount(HomeView, { global: { plugins: [router], stubs: { MapView: true, DongFilter: true, InstallHint: true, ShopList: true } } });
    const ws = w.find('.workspace');
    expect(ws.exists()).toBe(true);
    expect(ws.find('.map-col').exists()).toBe(true);
    expect(ws.find('.shop-results').exists()).toBe(true);
    w.unmount();
  });

  it('search input in the nav filters the shared dataset', async () => {
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: HomeView }] });
    router.push('/');
    await router.isReady();
    const w = mount(HomeView, { global: { plugins: [router], stubs: { MapView: true, DongFilter: true, InstallHint: true, ShopList: true } } });
    await w.find('.topnav .shop-search').setValue('테라피');
    expect(useShopsStore().query).toBe('테라피');
    w.unmount();
  });

  it('opens shop detail in a left off-canvas on desktop instead of navigating', async () => {
    stubDesktop(true);
    const { fetchShops } = await import('../../api');
    vi.mocked(fetchShops).mockResolvedValue([
      { id: 7, name: '가상A', lat: null, lng: null, address: 'a', phone: '0507-1', dong_code: '1', dong_name: '동' },
    ]);
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/', component: HomeView }, { path: '/shops/:id', component: { template: '<div />' } }],
    });
    router.push('/');
    await router.isReady();
    const w = mount(HomeView, {
      global: {
        plugins: [router],
        stubs: { MapView: true, DongFilter: true, InstallHint: true, RouterLink: { template: '<a><slot /></a>' } },
      },
    });
    await flushPromises();
    await w.find('.shop-item').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/');
    const panel = w.find('.detail-panel');
    expect(panel.exists()).toBe(true);
    expect(panel.text()).toContain('가상테라피A');
    await w.find('.panel-close').trigger('click');
    await flushPromises();
    expect(w.find('.detail-panel').exists()).toBe(false);
    w.unmount();
    vi.unstubAllGlobals();
  });

  it('opens shop detail in the off-canvas on mobile too (no page navigation)', async () => {
    stubDesktop(false);
    const { fetchShops } = await import('../../api');
    vi.mocked(fetchShops).mockResolvedValue([
      { id: 7, name: '가상A', lat: null, lng: null, address: 'a', phone: '0507-1', dong_code: '1', dong_name: '동' },
    ]);
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/', component: HomeView }, { path: '/shops/:id', component: { template: '<div />' } }],
    });
    router.push('/');
    await router.isReady();
    const w = mount(HomeView, {
      global: {
        plugins: [router],
        stubs: { MapView: true, DongFilter: true, InstallHint: true, RouterLink: { template: '<a><slot /></a>' } },
      },
    });
    await flushPromises();
    await w.find('.shop-item').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/');
    expect(w.find('.detail-panel').exists()).toBe(true);
    w.unmount();
    vi.unstubAllGlobals();
  });

  it('dong filter collapses via nav toggle while the map stays visible', async () => {
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: HomeView }] });
    router.push('/');
    await router.isReady();
    const w = mount(HomeView, { global: { plugins: [router], stubs: { MapView: true, DongFilter: true, InstallHint: true, ShopList: true } } });
    const toggle = w.find('.zone-toggle');
    expect(toggle.exists()).toBe(true);
    expect(toggle.text()).toContain('▲');
    expect(w.find('.map-panel').isVisible()).toBe(true);
    await toggle.trigger('click');
    await flushPromises();
    expect(w.find('dong-filter-stub').attributes('style')).toContain('display: none');
    expect(w.find('.map-panel').isVisible()).toBe(true); // 지도는 유지
    expect(w.find('.shop-search').isVisible()).toBe(true);
    expect(w.find('.zone-toggle').text()).toContain('▼');
    await w.find('.zone-toggle').trigger('click');
    await flushPromises();
    expect(w.find('dong-filter-stub').attributes('style') ?? '').not.toContain('display: none');
    w.unmount();
  });
});
