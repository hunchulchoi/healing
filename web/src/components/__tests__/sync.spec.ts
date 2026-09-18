import { describe, expect, it, vi } from 'vitest';
import { mount, flushPromises } from '@vue/test-utils';
import { createPinia, setActivePinia } from 'pinia';
import { createRouter, createMemoryHistory } from 'vue-router';

import ShopList from '../ShopList.vue';
import MapView from '../MapView.vue';
import { useShopsStore } from '../../stores/shops';
import type { MapProvider } from '../../map/MapProvider';

vi.mock('../../api', () => ({
  fetchRegions: vi.fn(async () => []),
  fetchShops: vi.fn(async () => [
    { id: 1, name: '가상테라피A', lat: 37.65, lng: 126.77, address: 'a', phone: '0507-1' },
    { id: 2, name: '가상스웨디시B', lat: 37.76, lng: 126.78, address: 'b', phone: '0507-2' },
  ]),
}));

const router = createRouter({
  history: createMemoryHistory(),
  routes: [{ path: '/shops/:id', component: { template: '<div/>' } }],
});

function fakeProvider(): MapProvider & { calls: string[]; emitSelect: (id: number) => void; emitInfo: (id: number) => void } {
  const calls: string[] = [];
  let onSelect: (id: number) => void = () => {};
  let onInfo: (id: number) => void = () => {};
  return {
    calls,
    emitSelect: (id) => onSelect(id),
    emitInfo: (id) => onInfo(id),
    async mount() { calls.push('mount'); },
    setMarkers(shops) { calls.push('setMarkers:' + shops.length); },
    fitBounds(shops) { calls.push('fitBounds:' + shops.length); },
    focus(id) { calls.push('focus:' + id); },
    previewInfo(id) { calls.push('previewInfo:' + id); },
    hidePreview() { calls.push('hidePreview'); },
    onMarkerSelect(cb) { onSelect = cb; },
    onInfoSelect(cb) { onInfo = cb; },
    destroy() { calls.push('destroy'); },
  };
}

describe('map-list sync', () => {
  it('list click selects shop and focuses marker', async () => {
    setActivePinia(createPinia());
    const store = useShopsStore();
    await store.loadShops();
    const provider = fakeProvider();

    mount(MapView, { props: { provider } });
    const list = mount(ShopList, { global: { plugins: [router] } });
    await list.vm.$nextTick();

    await list.findAll('.shop-item')[1].trigger('click');
    expect(store.selectedId).toBe(2);
    expect(provider.calls).toContain('focus:2');
    expect(list.findAll('.shop-item')[1].classes()).toContain('selected');
  });

  it('marker click selects shop in list', async () => {
    setActivePinia(createPinia());
    const store = useShopsStore();
    await store.loadShops();
    const provider = fakeProvider();
    mount(MapView, { props: { provider } });
    const list = mount(ShopList, { global: { plugins: [router] } });
    await list.vm.$nextTick();

    provider.emitSelect(1);
    await list.vm.$nextTick();
    expect(store.selectedId).toBe(1);
    expect(list.findAll('.shop-item')[0].classes()).toContain('selected');
  });

  it('marker click selects in list without opening detail; info click opens detail', async () => {
    setActivePinia(createPinia());
    const store = useShopsStore();
    await store.loadShops();
    const provider = fakeProvider();
    const map = mount(MapView, { props: { provider } });
    await flushPromises();

    provider.emitSelect(1);
    await map.vm.$nextTick();
    expect(store.selectedId).toBe(1);
    expect(map.emitted('select')).toBeUndefined(); // 정보 버블 클릭 전엔 상세 미이동

    provider.emitInfo(1);
    await map.vm.$nextTick();
    expect(map.emitted('select')).toEqual([[1]]);
  });

  it('scrolls the selected list item into view on marker select', async () => {
    setActivePinia(createPinia());
    const store = useShopsStore();
    await store.loadShops();
    const provider = fakeProvider();
    mount(MapView, { props: { provider } });
    const list = mount(ShopList, { global: { plugins: [router] } });
    await flushPromises(); // provider.mount 완료 → onMarkerSelect 등록
    const spy = vi.fn();
    Element.prototype.scrollIntoView = spy;
    provider.emitSelect(2);
    await flushPromises();
    expect(spy).toHaveBeenCalled();
  });

  it('list hover focuses the map marker without scrolling the list', async () => {
    setActivePinia(createPinia());
    const store = useShopsStore();
    await store.loadShops();
    const provider = fakeProvider();
    mount(MapView, { props: { provider } });
    const list = mount(ShopList, { global: { plugins: [router] } });
    await flushPromises();
    const scrollSpy = vi.fn();
    Element.prototype.scrollIntoView = scrollSpy;

    await list.findAll('.shop-item')[1].trigger('mouseenter');
    await flushPromises();
    expect(provider.calls).toContain('focus:2'); // 마커로 지도 포커스
    expect(provider.calls).toContain('previewInfo:2'); // 호버 → 정보 레이어 미리보기
    expect(store.selectedId).toBe(2);
    expect(scrollSpy).not.toHaveBeenCalled(); // 호버 선택은 목록 스크롤 이동 안 함
  });

  it('hides the info preview when hover ends and does not preview on click select', async () => {
    setActivePinia(createPinia());
    const store = useShopsStore();
    await store.loadShops();
    const provider = fakeProvider();
    mount(MapView, { props: { provider } });
    const list = mount(ShopList, { global: { plugins: [router] } });
    await flushPromises();

    const item = list.findAll('.shop-item')[0];
    await item.trigger('mouseenter');
    await flushPromises();
    expect(provider.calls).toContain('previewInfo:1');
    await item.trigger('mouseleave');
    await flushPromises();
    expect(provider.calls).toContain('hidePreview');

    provider.calls.length = 0;
    await item.trigger('click'); // 클릭 선택은 미리보기 아님(상세로 진행)
    await flushPromises();
    expect(provider.calls).not.toContain('previewInfo:1');
  });

  it('narrows map markers by search query', async () => {
    setActivePinia(createPinia());
    const store = useShopsStore();
    const provider = fakeProvider();
    mount(MapView, { props: { provider } });
    await store.loadShops();
    await new Promise(r => setTimeout(r));
    provider.calls.length = 0;

    store.query = '테라피';
    await new Promise(r => setTimeout(r));
    expect(provider.calls).toContain('setMarkers:1');
    expect(provider.calls).toContain('fitBounds:1');
  });

  it('markers refresh when shops change', async () => {
    setActivePinia(createPinia());
    const store = useShopsStore();
    const provider = fakeProvider();
    mount(MapView, { props: { provider } });
    await store.loadShops();
    await new Promise(r => setTimeout(r));
    expect(provider.calls).toContain('setMarkers:2');
  });

  it('refits map bounds when the dong filter changes the shop set', async () => {
    setActivePinia(createPinia());
    const store = useShopsStore();
    const provider = fakeProvider();
    mount(MapView, { props: { provider } });
    await store.loadShops();
    await new Promise(r => setTimeout(r));
    provider.calls.length = 0;

    await store.setDong('41281110');
    await new Promise(r => setTimeout(r));
    expect(provider.calls).toContain('setMarkers:2');
    expect(provider.calls).toContain('fitBounds:2');
  });
});
