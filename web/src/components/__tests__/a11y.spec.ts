import { describe, expect, it, beforeEach } from 'vitest';
import { mount } from '@vue/test-utils';
import { createPinia, setActivePinia } from 'pinia';
import DongFilter from '../DongFilter.vue';
import ShopList from '../ShopList.vue';
import { useShopsStore } from '../../stores/shops';
import { vi } from 'vitest';

vi.mock('../../api', () => ({
  fetchRegions: vi.fn(async () => []),
  fetchShops: vi.fn(async () => []),
}));

beforeEach(() => setActivePinia(createPinia()));

describe('접근성 (Issue #15)', () => {
  it('동 필터 버튼에 aria-pressed', async () => {
    const store = useShopsStore();
    store.regions = [{ id: 2, code: '41281110', name: '마두동', level: 'dong', parent_id: 1 }];
    const w = mount(DongFilter);
    const buttons = w.findAll('button');
    expect(buttons[0].attributes('aria-pressed')).toBe('true');
    expect(buttons[1].attributes('aria-pressed')).toBe('false');
  });

  it('목록에 aria-live와 선택 항목 aria-current', () => {
    const store = useShopsStore();
    store.shops = [
      { id: 1, name: 'A', lat: null, lng: null, address: 'a', phone: 'p', dong_code: 'x', dong_name: 'd' },
      { id: 2, name: 'B', lat: null, lng: null, address: 'a', phone: 'p', dong_code: 'x', dong_name: 'd' },
    ];
    store.selectedId = 2;
    const w = mount(ShopList, { global: { stubs: { RouterLink: { template: '<a><slot/></a>' } } } });
    expect(w.find('.shop-list').attributes('aria-live')).toBe('polite');
    const items = w.findAll('.shop-item');
    expect(items[0].attributes('aria-current')).toBeUndefined();
    expect(items[1].attributes('aria-current')).toBe('true');
  });

  it('목록 항목 키보드 Space로 선택 가능 (Enter는 상세 이동)', async () => {
    const store = useShopsStore();
    store.shops = [
      { id: 1, name: 'A', lat: null, lng: null, address: 'a', phone: 'p', dong_code: 'x', dong_name: 'd' },
    ];
    const w = mount(ShopList, { global: { stubs: { RouterLink: { template: '<a><slot/></a>' } } } });
    // li가 아닌 링크만 포커스 대상 — 중첩 포커스 방지
    expect(w.find('.shop-item').attributes('tabindex')).toBeUndefined();
    await w.find('.shop-link').trigger('keydown.space');
    expect(store.selectedId).toBe(1);
  });
});
