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

function fakeProvider(): MapProvider & { calls: string[]; emitSelect: (id: number) => void } {
  const calls: string[] = [];
  let onSelect: (id: number) => void = () => {};
  return {
    calls,
    emitSelect: (id) => onSelect(id),
    async mount() { calls.push('mount'); },
    setMarkers(shops) { calls.push('setMarkers:' + shops.length); },
    fitBounds(shops) { calls.push('fitBounds:' + shops.length); },
    focus(id) { calls.push('focus:' + id); },
    onMarkerSelect(cb) { onSelect = cb; },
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

  it('emits the selected shop so the discovery page can open its detail', async () => {
    setActivePinia(createPinia());
    const store = useShopsStore();
    await store.loadShops();
    const provider = fakeProvider();
    const map = mount(MapView, { props: { provider } });
    await flushPromises();

    provider.emitSelect(1);
    await map.vm.$nextTick();

    expect(map.emitted('select')).toEqual([[1]]);
    expect(store.selectedId).toBe(1);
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
