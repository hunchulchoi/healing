import { describe, expect, it } from 'vitest';
import { mount, flushPromises } from '@vue/test-utils';
import { createPinia, setActivePinia } from 'pinia';
import { createRouter, createMemoryHistory } from 'vue-router';
import ShopList from '../ShopList.vue';
import { useShopsStore } from '../../stores/shops';

describe('real RouterLink click', () => {
  it('does not navigate on plain click', async () => {
    setActivePinia(createPinia());
    const store = useShopsStore();
    store.shops = [{ id: 7, name: 'a', lat: null, lng: null, address: 'a', phone: '1', dong_code: '1', dong_name: 'd' }];
    const router = createRouter({ history: createMemoryHistory(), routes: [
      { path: '/', component: { template: '<div/>' } },
      { path: '/shops/:id', component: { template: '<div/>' } },
    ]});
    router.push('/'); await router.isReady();
    const w = mount(ShopList, { global: { plugins: [router] } });
    await w.find('.shop-link').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/');
  });
});
